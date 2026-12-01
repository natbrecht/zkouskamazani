package com.nathan.blursweep.analysis

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * Fast pure-Kotlin blur analyzer.
 *
 * Uses ONLY the 4x4 tile grid (scoring the photo by its 2nd-sharpest tile) so portrait/bokeh
 * photos with a sharp subject and blurred background are judged by the subject, without any
 * other skip/exemption filters. Blank dark, blank white, and out-of-focus photos naturally
 * score near 0 and get flagged for deletion.
 */
object BlurAnalyzer {
  const val VERSION = 2
  const val ANALYSIS_SIZE = 448
  private const val GRID = 4

  class Result(
    /** log10(1 + Laplacian variance of the 2nd-sharpest tile in the 4x4 grid). */
    val sharpness: Float,
    /** Always false now that no photos are exempted/skipped by low-detail filters. */
    val lowDetail: Boolean = false,
    /** 0 = normal, 1 = blank dark, 2 = blank white. */
    val blank: Int = 0,
  )

  fun toScore(variance: Double): Float = log10(1.0 + variance).toFloat()

  fun analyze(argb: IntArray, w: Int, h: Int): Result {
    if (w < GRID * 4 || h < GRID * 4) return Result(0f, false)

    val n = w * h
    val luma = IntArray(n)
    var sumAll = 0L
    for (i in 0 until n) {
      val p = argb[i]
      val r = (p shr 16) and 0xFF
      val g = (p shr 8) and 0xFF
      val b = p and 0xFF
      val y = (77 * r + 150 * g + 29 * b) shr 8
      luma[i] = y
      sumAll += y
    }

    val scores = DoubleArray(GRID * GRID)
    var count = 0
    for (ty in 0 until GRID) {
      val y0 = max(1, ty * h / GRID)
      val y1 = min(h - 1, (ty + 1) * h / GRID)
      for (tx in 0 until GRID) {
        val x0 = max(1, tx * w / GRID)
        val x1 = min(w - 1, (tx + 1) * w / GRID)
        var sumLap = 0L
        var sumLap2 = 0L
        var nLap = 0
        for (y in y0 until y1) {
          val row = y * w
          for (x in x0 until x1) {
            val idx = row + x
            val lap = luma[idx - w] + luma[idx + w] + luma[idx - 1] + luma[idx + 1] - (luma[idx] shl 2)
            sumLap += lap
            sumLap2 += lap * lap
            nLap++
          }
        }
        if (nLap > 0) {
          val mean = sumLap.toDouble() / nLap
          val variance = max(0.0, sumLap2.toDouble() / nLap - mean * mean)
          scores[count++] = variance
        }
      }
    }

    if (count == 0) return Result(0f, false)
    scores.sort(0, count)
    // Ascending sort: 2nd largest element is at index (count - 2).coerceAtLeast(0)
    val secondBestVar = scores[(count - 2).coerceAtLeast(0)]
    val score = toScore(secondBestVar)

    val meanLuma = sumAll.toDouble() / n
    val blank = when {
      score < 1.2f && meanLuma < 28.0 -> 1
      score < 1.2f && meanLuma > 228.0 -> 2
      else -> 0
    }
    return Result(score, false, blank)
  }
}
