package com.nathan.blursweep.data

/**
 * Burst & rapid-sequence detection. Groups photos in the same folder where each frame is taken
 * within MAX_GAP_MS of the previous one (holding the shutter, or rapid multi-shots).
 * Pure time-based so it works for any camera app and needs no filename conventions.
 */
object Bursts {
  const val MAX_GAP_MS = 1800L
  const val MIN_SIZE = 3

  fun group(photos: List<Photo>, minSize: Int = MIN_SIZE): List<List<Photo>> {
    val sorted = photos.filter { it.taken > 0 }.sortedWith(compareBy({ it.dir }, { it.taken }, { it.id }))
    val out = ArrayList<List<Photo>>()
    var cur = ArrayList<Photo>()
    fun flush() { if (cur.size >= minSize) out += cur; cur = ArrayList() }
    for (p in sorted) {
      val last = cur.lastOrNull()
      if (last != null && (p.dir != last.dir || p.taken - last.taken > MAX_GAP_MS)) flush()
      cur += p
    }
    flush()
    return out.sortedByDescending { it.first().taken }
  }

  /** Sharpest usable frame; low-detail frames count as sharp (can't be judged), blank ones never win. */
  fun best(frames: List<Photo>): Long? =
    frames.filter { it.blank == 0 }.maxByOrNull { if (it.low) 99f else it.sharpness }?.id
}

data class Burst(val frames: List<Photo>, val bestId: Long?)
