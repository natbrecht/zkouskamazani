package com.nathan.blursweep

import android.app.Application
import android.content.IntentSender
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nathan.blursweep.analysis.Tuner
import com.nathan.blursweep.data.Burst
import com.nathan.blursweep.data.Bursts
import com.nathan.blursweep.data.MediaScanner
import com.nathan.blursweep.data.Photo
import com.nathan.blursweep.data.PhotoDb
import com.nathan.blursweep.data.Settings
import com.nathan.blursweep.data.Stats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ReviewMode { Blurry, Bursts }

data class UiState(
  val scanning: Boolean = false,
  val done: Int = 0,
  val total: Int = 0,
  val photosPerSec: Int = 0,
  val scannedOnce: Boolean = false,
  val tau: Float = Tuner.DEFAULT_TAU,
  val autoTune: Boolean = true,
  val cameraOnly: Boolean = true,
  val stats: Stats = Stats(0, 0, 0, 0),
  val reviewing: Boolean = false,
  val mode: ReviewMode = ReviewMode.Blurry,
  val reviewTau: Float = 0f,
  /** Burst groups (every frame shown, so you see the context) and standalone photos. */
  val bursts: List<Burst> = emptyList(),
  val singles: List<Photo> = emptyList(),
  val selected: Set<Long> = emptySet(),
  val defaultSelected: Set<Long> = emptySet(),
  val busy: Boolean = false,
  val message: String? = null,
) {
  /** Viewer order: burst frames in shot order, then standalone photos. */
  val reviewPhotos: List<Photo> get() = bursts.flatMap { it.frames } + singles
}

class MainViewModel(app: Application) : ViewModel() {
  private val db = PhotoDb(app)
  private val settings = Settings(app)
  private val scanner = MediaScanner(app.contentResolver, db)
  private val resolver = app.contentResolver

  private val _state = MutableStateFlow(UiState(tau = settings.tau, autoTune = settings.autoTune, cameraOnly = settings.cameraOnly))
  val state: StateFlow<UiState> = _state.asStateFlow()

  private val trashChannel = Channel<IntentSender>(Channel.BUFFERED)
  val trashEvents = trashChannel.receiveAsFlow()

  private var scanJob: Job? = null
  private var trashQueue = ArrayDeque<List<Photo>>()
  private var currentChunk: List<Photo> = emptyList()
  private var trashedCount = 0

  init { viewModelScope.launch { refreshStats() } }

  private suspend fun refreshStats() {
    val s0 = _state.value
    val s = withContext(Dispatchers.IO) { db.stats(s0.tau, BAND, s0.cameraOnly) }
    _state.update { it.copy(stats = s) }
  }

  fun scan() {
    if (scanJob?.isActive == true) return
    _state.update { it.copy(scanning = true, done = 0, total = 0, photosPerSec = 0) }
    scanJob = viewModelScope.launch {
      try {
        scanner.scan(_state.value.cameraOnly) { p ->
          _state.update { it.copy(done = p.done, total = p.total, photosPerSec = p.photosPerSec) }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        _state.update { it.copy(message = "Scan failed: ${e.message}") }
      }
      _state.update { it.copy(scanning = false, scannedOnce = true) }
      refreshStats()
    }
  }

  fun setTau(v: Float) {
    settings.tau = v
    _state.update { it.copy(tau = settings.tau) }
    viewModelScope.launch { refreshStats() }
  }

  fun setAutoTune(v: Boolean) { settings.autoTune = v; _state.update { it.copy(autoTune = v) } }

  fun setCameraOnly(v: Boolean) {
    settings.cameraOnly = v
    _state.update { it.copy(cameraOnly = v) }
    viewModelScope.launch {
      refreshStats()
      if (!v) scan()
    }
  }

  fun resetKept() = viewModelScope.launch {
    withContext(Dispatchers.IO) { db.clearKeeps() }
    refreshStats()
    _state.update { it.copy(message = "Photos you kept will be reviewed again") }
  }

  fun consumeMessage() = _state.update { it.copy(message = null) }

  // ---- Review ----

  private class Built(val bursts: List<Burst>, val singles: List<Photo>, val selected: Set<Long>)

  /**
   * Blurry mode: blank/blurry photos, plus every burst containing one, shown with ALL its frames
   * for context. Bursts mode: every burst, preselecting everything except the sharpest frame.
   * In a burst the sharpest frame is never preselected, so a whole burst can't vanish by accident.
   */
  private fun build(tau: Float, mode: ReviewMode, cameraOnly: Boolean): Built {
    val all = db.allPhotos(cameraOnly)
    fun candidate(p: Photo) = p.keep == 0 && (p.blank > 0 || p.sharpness < tau + BAND)
    fun flagged(p: Photo) = p.keep == 0 && (p.blank > 0 || p.sharpness < tau)

    val minBurstSize = if (mode == ReviewMode.Blurry) 2 else Bursts.MIN_SIZE
    val groups = Bursts.group(all, minBurstSize).map { Burst(it, Bursts.best(it)) }
    val shown = if (mode == ReviewMode.Blurry) groups.filter { g -> g.frames.any(::candidate) } else groups.filter { g -> g.frames.any { it.keep == 0 } }
    val inBurst = shown.flatMapTo(HashSet()) { g -> g.frames.map { it.id } }
    val singles = if (mode == ReviewMode.Blurry) {
      all.filter { candidate(it) && it.id !in inBurst }.sortedBy { if (it.blank > 0) -1f else it.sharpness }
    } else emptyList()

    val sel = HashSet<Long>()
    singles.filter(::flagged).forEach { sel += it.id }
    shown.forEach { g ->
      g.frames.forEach { p -> if (p.keep == 0 && p.id != g.bestId && (mode == ReviewMode.Bursts || flagged(p))) sel += p.id }
    }
    return Built(shown, singles, sel)
  }

  fun openReview(mode: ReviewMode = ReviewMode.Blurry) = viewModelScope.launch {
    val s0 = _state.value
    val b = withContext(Dispatchers.IO) { build(s0.tau, mode, s0.cameraOnly) }
    _state.update { it.copy(reviewing = true, mode = mode, reviewTau = s0.tau, bursts = b.bursts, singles = b.singles, selected = b.selected, defaultSelected = b.selected) }
  }

  fun closeReview() {
    _state.update { it.copy(reviewing = false, bursts = emptyList(), singles = emptyList(), selected = emptySet(), defaultSelected = emptySet()) }
    viewModelScope.launch { refreshStats() }
  }

  fun toggle(id: Long) = _state.update { it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id) }

  fun setSelected(id: Long, on: Boolean) = _state.update { it.copy(selected = if (on) it.selected + id else it.selected - id) }

  fun selectSuggested() = _state.update { it.copy(selected = it.defaultSelected) }

  fun selectNone() = _state.update { it.copy(selected = emptySet()) }

  /** Burst shortcut: trash every unreviewed frame except the sharpest one. */
  fun keepBestOnly(b: Burst) = _state.update { s ->
    val ids = b.frames.map { it.id }.toSet()
    s.copy(selected = s.selected - ids + b.frames.filter { it.keep == 0 && it.id != b.bestId }.map { it.id })
  }

  /** "Move to trash" (recoverable for 30 days). One system dialog per 300 photos. */
  fun trashSelected() {
    val s = _state.value
    val chosen = s.reviewPhotos.filter { it.id in s.selected }
    if (chosen.isEmpty()) return
    trashQueue = ArrayDeque(chosen.chunked(CHUNK))
    trashedCount = 0
    _state.update { it.copy(busy = true) }
    nextChunk()
  }

  private fun nextChunk() {
    val chunk = trashQueue.removeFirstOrNull()
    if (chunk == null) { finishReview(); return }
    currentChunk = chunk
    val sender = MediaStore.createTrashRequest(resolver, chunk.map { it.uri }, true).intentSender
    trashChannel.trySend(sender)
  }

  /** Only genuinely blur-judged photos teach the tuner; blank frames and burst clean-up say nothing about blur. */
  private fun isBlurSample(p: Photo, tau: Float) = p.blank == 0 && p.sharpness < tau + BAND

  fun onTrashResult(ok: Boolean) {
    if (!ok) {
      trashQueue.clear()
      if (trashedCount > 0) finishReview(learnKeeps = false) else _state.update { it.copy(busy = false) }
      return
    }
    viewModelScope.launch {
      val tau = _state.value.reviewTau
      withContext(Dispatchers.IO) {
        db.remove(currentChunk.map { it.id })
        db.addLabels(currentChunk.filter { isBlurSample(it, tau) }.map { Tuner.Label(it.sharpness, true) })
      }
      trashedCount += currentChunk.size
      nextChunk()
    }
  }

  /** Close the loop: reviewed-but-not-trashed photos are hidden next time; blur ones also teach the tuner. */
  private fun finishReview(learnKeeps: Boolean = true) {
    viewModelScope.launch {
      val s = _state.value
      val singleIds = s.singles.mapTo(HashSet()) { it.id }
      val unselected = s.reviewPhotos.filter { it.id !in s.selected && it.keep == 0 }
      val toKeep = if (learnKeeps) unselected.filter { it.id in singleIds || s.mode == ReviewMode.Bursts || isBlurSample(it, s.reviewTau) } else emptyList()
      val keepLabels = toKeep.filter { it.id in singleIds && isBlurSample(it, s.reviewTau) }
      var msg = "Moved $trashedCount to trash"
      withContext(Dispatchers.IO) {
        if (toKeep.isNotEmpty()) db.markKeep(toKeep.map { it.id })
        if (keepLabels.isNotEmpty()) db.addLabels(keepLabels.map { Tuner.Label(it.sharpness, false) })
        if (settings.autoTune) {
          val old = settings.tau
          val new = Tuner.retune(old, db.recentLabels())
          if (kotlin.math.abs(new - old) > 0.005f) {
            settings.tau = new
            msg += if (new < old) " · sensitivity lowered" else " · sensitivity raised"
          }
        }
      }
      _state.update { it.copy(reviewing = false, bursts = emptyList(), singles = emptyList(), selected = emptySet(), defaultSelected = emptySet(), busy = false, tau = settings.tau, message = msg) }
      refreshStats()
    }
  }

  /** Review screen's "keep all": mark everything shown as fine and learn from it. */
  fun keepAll() {
    _state.update { it.copy(selected = emptySet()) }
    trashedCount = 0
    finishReview()
  }

  companion object {
    const val BAND = 0.3f
    const val CHUNK = 300
  }
}
