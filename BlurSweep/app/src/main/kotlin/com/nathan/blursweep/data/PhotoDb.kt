package com.nathan.blursweep.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.MediaStore
import com.nathan.blursweep.analysis.Tuner

data class Photo(
  val id: Long,
  val sharpness: Float,
  val path: String,
  val width: Int,
  val height: Int,
  val taken: Long,
  val dir: String,
  /** 0 = normal, 1 = blank dark, 2 = blank white. */
  val blank: Int,
  val low: Boolean = false,
  /** User already reviewed it and chose to keep it. */
  val keep: Int,
) {
  val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
}

data class IndexedRow(val modified: Long, val size: Long, val version: Int, val keep: Int)

data class BatchRow(
  val id: Long,
  val modified: Long,
  val size: Long,
  val path: String,
  val dir: String,
  val taken: Long,
  val w: Int,
  val h: Int,
  val ver: Int,
  val sharp: Float,
  val blank: Int,
  val err: Boolean,
  val keep: Int,
)

data class Stats(
  val indexed: Int,
  val flagged: Int,
  val borderline: Int,
  val kept: Int,
  val blank: Int = 0,
  val burstGroups: Int = 0,
  val burstFrames: Int = 0,
)

/**
 * The on-device index. One row per photo holds the raw metrics (NOT a verdict), so changing the
 * sensitivity or camera-only toggle re-classifies the whole library instantly without rescanning
 * or wiping the index.
 */
class PhotoDb(context: Context) : SQLiteOpenHelper(context, "blursweep.db", null, 3) {
  init { setWriteAheadLoggingEnabled(true) }

  private fun createPhotos(db: SQLiteDatabase) {
    db.execSQL(
      """CREATE TABLE IF NOT EXISTS photos(
        id INTEGER PRIMARY KEY, modified INTEGER, size INTEGER, path TEXT, w INTEGER, h INTEGER,
        ver INTEGER, sharp REAL, low INTEGER DEFAULT 0, err INTEGER DEFAULT 0, keep INTEGER DEFAULT 0,
        taken INTEGER DEFAULT 0, dir TEXT DEFAULT '', blank INTEGER DEFAULT 0)""",
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS photos_sharp ON photos(sharp)")
  }

  private fun ensureSchema(db: SQLiteDatabase) {
    createPhotos(db)
    runCatching { db.execSQL("CREATE TABLE IF NOT EXISTS labels(n INTEGER PRIMARY KEY AUTOINCREMENT, sharp REAL, blurry INTEGER)") }
    runCatching { db.execSQL("ALTER TABLE photos ADD COLUMN taken INTEGER DEFAULT 0") }
    runCatching { db.execSQL("ALTER TABLE photos ADD COLUMN dir TEXT DEFAULT ''") }
    runCatching { db.execSQL("ALTER TABLE photos ADD COLUMN blank INTEGER DEFAULT 0") }
    runCatching { db.execSQL("ALTER TABLE photos ADD COLUMN low INTEGER DEFAULT 0") }
    runCatching { db.execSQL("ALTER TABLE photos ADD COLUMN err INTEGER DEFAULT 0") }
    runCatching { db.execSQL("ALTER TABLE photos ADD COLUMN keep INTEGER DEFAULT 0") }
    runCatching { db.execSQL("UPDATE photos SET low=0 WHERE low=1") }
  }

  override fun onCreate(db: SQLiteDatabase) {
    ensureSchema(db)
  }

  override fun onOpen(db: SQLiteDatabase) {
    super.onOpen(db)
    ensureSchema(db)
  }

  override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    ensureSchema(db)
  }

  /** Preserves existing indexed rows across schema upgrades instead of dropping the table. */
  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    ensureSchema(db)
  }

  fun existing(): HashMap<Long, IndexedRow> {
    val map = HashMap<Long, IndexedRow>(4096)
    readableDatabase.rawQuery("SELECT id, modified, size, ver, keep FROM photos", null).use { c ->
      while (c.moveToNext()) {
        map[c.getLong(0)] = IndexedRow(c.getLong(1), c.getLong(2), c.getInt(3), c.getInt(4))
      }
    }
    return map
  }

  fun upsertBatch(rows: List<BatchRow>) {
    if (rows.isEmpty()) return
    val db = writableDatabase
    db.beginTransaction()
    try {
      val v = ContentValues()
      for (r in rows) {
        v.clear()
        v.put("id", r.id)
        v.put("modified", r.modified)
        v.put("size", r.size)
        v.put("path", r.path)
        v.put("dir", r.dir)
        v.put("taken", r.taken)
        v.put("w", r.w)
        v.put("h", r.h)
        v.put("ver", r.ver)
        v.put("sharp", r.sharp)
        v.put("blank", r.blank)
        v.put("low", 0)
        v.put("err", if (r.err) 1 else 0)
        v.put("keep", r.keep)
        db.insertWithOnConflict("photos", null, v, SQLiteDatabase.CONFLICT_REPLACE)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun remove(ids: Collection<Long>) = inChunks(ids) { "DELETE FROM photos WHERE id IN ($it)" }

  fun markKeep(ids: Collection<Long>) = inChunks(ids) { "UPDATE photos SET keep=1 WHERE id IN ($it)" }

  private fun inChunks(ids: Collection<Long>, sql: (String) -> String) {
    if (ids.isEmpty()) return
    val db = writableDatabase
    db.beginTransaction()
    try {
      ids.chunked(500).forEach { db.execSQL(sql(it.joinToString(","))) }
      db.setTransactionSuccessful()
    } finally { db.endTransaction() }
  }

  /** Forget "keep" decisions so everything can be re-reviewed. */
  fun clearKeeps() = writableDatabase.execSQL("UPDATE photos SET keep=0")

  fun addLabels(labels: List<Tuner.Label>) {
    if (labels.isEmpty()) return
    val db = writableDatabase
    db.beginTransaction()
    try {
      labels.forEach { db.execSQL("INSERT INTO labels(sharp, blurry) VALUES(?, ?)", arrayOf<Any>(it.score, if (it.blurry) 1 else 0)) }
      db.setTransactionSuccessful()
    } finally { db.endTransaction() }
  }

  fun recentLabels(limit: Int = 400): List<Tuner.Label> {
    val out = ArrayList<Tuner.Label>()
    readableDatabase.rawQuery("SELECT sharp, blurry FROM labels ORDER BY n DESC LIMIT $limit", null).use { c ->
      while (c.moveToNext()) out += Tuner.Label(c.getFloat(0), c.getInt(1) == 1)
    }
    return out
  }

  /** Every successfully analysed photo matching the scope; classification and burst grouping happen in memory. */
  fun allPhotos(cameraOnly: Boolean = false): List<Photo> {
    val out = ArrayList<Photo>()
    readableDatabase.rawQuery("SELECT id, sharp, path, w, h, taken, dir, blank, keep FROM photos WHERE err=0", null).use { c ->
      while (c.moveToNext()) {
        val path = c.getString(2) ?: ""
        val dir = c.getString(6) ?: ""
        if (cameraOnly && !path.lowercase().startsWith("dcim/") && !dir.lowercase().startsWith("dcim/")) continue
        out += Photo(
          id = c.getLong(0),
          sharpness = c.getFloat(1),
          path = path,
          width = c.getInt(3),
          height = c.getInt(4),
          taken = c.getLong(5),
          dir = dir,
          blank = c.getInt(7),
          low = false,
          keep = c.getInt(8),
        )
      }
    }
    return out
  }

  fun stats(tau: Float, band: Float, cameraOnly: Boolean): Stats {
    val photos = allPhotos(cameraOnly)
    var flagged = 0
    var borderline = 0
    var kept = 0
    var blank = 0
    for (p in photos) {
      if (p.keep != 0) {
        kept++
      } else {
        if (p.blank > 0) blank++
        if (p.blank > 0 || p.sharpness < tau) flagged++
        else if (p.sharpness < tau + band) borderline++
      }
    }
    val bursts = Bursts.group(photos).filter { g -> g.any { it.keep == 0 } }
    return Stats(
      indexed = photos.size,
      flagged = flagged,
      borderline = borderline,
      kept = kept,
      blank = blank,
      burstGroups = bursts.size,
      burstFrames = bursts.sumOf { it.size },
    )
  }
}

class Settings(context: Context) {
  private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
  var tau: Float
    get() = p.getFloat("tau", Tuner.DEFAULT_TAU)
    set(v) = p.edit().putFloat("tau", v.coerceIn(Tuner.MIN_TAU, Tuner.MAX_TAU)).apply()
  var autoTune: Boolean
    get() = p.getBoolean("auto", true)
    set(v) = p.edit().putBoolean("auto", v).apply()
  var cameraOnly: Boolean
    get() = p.getBoolean("cameraOnly", true)
    set(v) = p.edit().putBoolean("cameraOnly", v).apply()
}
