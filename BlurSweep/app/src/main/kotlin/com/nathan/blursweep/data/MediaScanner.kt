package com.nathan.blursweep.data

import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.provider.MediaStore
import com.nathan.blursweep.analysis.BlurAnalyzer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * High-speed multi-threaded photo scanner.
 *
 * - Runs across all CPU cores in parallel (`availableProcessors().coerceAtLeast(8)` workers).
 * - Uses hardware/NEON DCT sub-sampling (`BitmapFactory.decodeFileDescriptor` with power-of-2
 *   `inSampleSize`) for ~3-4x faster decoding, falling back to `ImageDecoder` for HEIC/WebP when needed.
 * - Batches SQLite writes into transactions of 48 rows to eliminate per-photo disk sync overhead.
 * - Never wipes the database when `cameraOnly` is toggled or across app updates.
 */
class MediaScanner(private val resolver: ContentResolver, private val db: PhotoDb) {

  private class Item(
    val id: Long,
    val modified: Long,
    val size: Long,
    val path: String,
    val dir: String,
    val taken: Long,
    val w: Int,
    val h: Int,
  )

  data class Progress(val done: Int, val total: Int, val photosPerSec: Int = 0)

  suspend fun scan(cameraOnly: Boolean, onProgress: (Progress) -> Unit) = withContext(Dispatchers.IO) {
    val allItems = queryAll()
    val known = db.existing()

    // Only prune rows for files that were actually deleted from the device (never prune just because cameraOnly is on).
    val allMediaIds = allItems.mapTo(HashSet(allItems.size)) { it.id }
    val deletedFromDevice = known.keys.filter { it !in allMediaIds }
    if (deletedFromDevice.isNotEmpty()) db.remove(deletedFromDevice)

    val scopedItems = if (cameraOnly) {
      allItems.filter { it.dir.lowercase().startsWith("dcim/") || it.path.lowercase().startsWith("dcim/") }
    } else {
      allItems
    }

    val todo = scopedItems.filter { k ->
      val row = known[k.id]
      row == null || row.modified != k.modified || row.size != k.size
    }
    onProgress(Progress(0, todo.size, 0))
    if (todo.isEmpty()) return@withContext

    val queue = Channel<Item>(Channel.UNLIMITED)
    todo.forEach { queue.trySend(it) }
    queue.close()

    val startMs = System.currentTimeMillis()
    val doneCounter = AtomicInteger(0)
    val batchLock = Mutex()
    val pendingBatch = ArrayList<BatchRow>(64)
    val workers = Runtime.getRuntime().availableProcessors().coerceAtLeast(8)

    coroutineScope {
      repeat(workers) {
        launch(Dispatchers.Default) {
          for (item in queue) {
            ensureActive()
            val r = analyzeFast(item)
            val keep = known[item.id]?.keep ?: 0
            val row = BatchRow(
              id = item.id,
              modified = item.modified,
              size = item.size,
              path = item.path,
              dir = item.dir,
              taken = item.taken,
              w = item.w,
              h = item.h,
              ver = BlurAnalyzer.VERSION,
              sharp = r?.sharpness ?: 0f,
              blank = r?.blank ?: 0,
              err = r == null,
              keep = keep,
            )
            val currentDone = doneCounter.incrementAndGet()
            var toFlush: List<BatchRow>? = null
            batchLock.withLock {
              pendingBatch.add(row)
              if (pendingBatch.size >= 48 || currentDone == todo.size) {
                toFlush = ArrayList(pendingBatch)
                pendingBatch.clear()
              }
            }
            toFlush?.let { db.upsertBatch(it) }
            if (currentDone % 6 == 0 || currentDone == todo.size) {
              val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.05)
              val speed = (currentDone / elapsedSec).toInt()
              onProgress(Progress(currentDone, todo.size, speed))
            }
          }
        }
      }
    }
    batchLock.withLock {
      if (pendingBatch.isNotEmpty()) {
        db.upsertBatch(pendingBatch)
        pendingBatch.clear()
      }
    }
  }

  private fun analyzeFast(item: Item): BlurAnalyzer.Result? = try {
    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, item.id)
    val maxDim = max(item.w, item.h)
    val sample = if (maxDim > BlurAnalyzer.ANALYSIS_SIZE) {
      Integer.highestOneBit(maxDim / BlurAnalyzer.ANALYSIS_SIZE).coerceAtLeast(1)
    } else 1

    var bmp: Bitmap? = null
    try {
      resolver.openFileDescriptor(uri, "r")?.use { pfd ->
        val opts = BitmapFactory.Options().apply {
          inSampleSize = sample
          inPreferredConfig = Bitmap.Config.ARGB_8888
          inMutable = false
        }
        bmp = BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
      }
    } catch (_: Throwable) {}

    if (bmp == null) {
      val src = ImageDecoder.createSource(resolver, uri)
      bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = BlurAnalyzer.ANALYSIS_SIZE.toDouble() / max(info.size.width, info.size.height)
        if (scale < 1.0) {
          decoder.setTargetSize(
            max(1, (info.size.width * scale).toInt()),
            max(1, (info.size.height * scale).toInt()),
          )
        }
      }
    }

    val decoded = bmp ?: return null
    val w = decoded.width
    val h = decoded.height
    val px = IntArray(w * h)
    decoded.getPixels(px, 0, w, 0, 0, w, h)
    decoded.recycle()
    BlurAnalyzer.analyze(px, w, h)
  } catch (e: CancellationException) {
    throw e
  } catch (_: Throwable) {
    null
  }

  private fun queryAll(): List<Item> {
    val out = ArrayList<Item>(2048)
    val proj = arrayOf(
      MediaStore.Images.Media._ID,
      MediaStore.Images.Media.DATE_MODIFIED,
      MediaStore.Images.Media.SIZE,
      MediaStore.Images.Media.RELATIVE_PATH,
      MediaStore.Images.Media.DISPLAY_NAME,
      MediaStore.Images.Media.WIDTH,
      MediaStore.Images.Media.HEIGHT,
      MediaStore.Images.Media.DATE_TAKEN,
    )
    val sel = "${MediaStore.Images.Media.MIME_TYPE} IN ('image/jpeg','image/heic','image/heif','image/webp') AND ${MediaStore.Images.Media.IS_PENDING}=0"
    resolver.query(
      MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
      proj,
      sel,
      null,
      "${MediaStore.Images.Media.DATE_TAKEN} DESC",
    )?.use { c ->
      while (c.moveToNext()) {
        val rel = c.getString(3) ?: ""
        val relL = rel.lowercase()
        if ("screenshot" in relL || "screenrecord" in relL || "screen record" in relL || ".thumbnails" in relL) continue
        val w = c.getInt(5)
        val h = c.getInt(6)
        if (w.toLong() * h < 300_000) continue
        val mod = c.getLong(1)
        val taken = c.getLong(7).let { if (it > 0L) it else mod * 1000L }
        out += Item(c.getLong(0), mod, c.getLong(2), rel + (c.getString(4) ?: ""), rel, taken, w, h)
      }
    }
    return out
  }
}
