package com.nathan.blursweep.analysis

import kotlin.math.abs

/**
 * Learns the blur threshold from the user's own decisions.
 *
 * Every confirmed review produces labels: (sharpness score, was-it-blurry). We search for the
 * threshold with the lowest weighted error (wrongly flagging a good photo costs more than
 * missing a blurry one) with a pull toward the current value so a handful of labels can't
 * swing it wildly, then move only part of the way there.
 */
object Tuner {
  const val MIN_TAU = 0.8f
  const val MAX_TAU = 3.6f
  /** Start deliberately sensitive: flag a lot at first, the review step is the safety net. */
  const val DEFAULT_TAU = 2.1f
  const val MIN_LABELS = 6

  class Label(val score: Float, val blurry: Boolean)

  fun retune(current: Float, labels: List<Label>): Float {
    if (labels.size < MIN_LABELS) return current
    var best = current
    var bestCost = Double.MAX_VALUE
    var t = MIN_TAU
    while (t <= MAX_TAU + 1e-6) {
      var cost = 0.0
      for (l in labels) {
        val flagged = l.score < t
        if (l.blurry && !flagged) cost += 1.0
        if (!l.blurry && flagged) cost += 1.5
      }
      val d = (t - current).toDouble()
      cost += 12.0 * d * d
      if (cost < bestCost - 1e-9 || (abs(cost - bestCost) <= 1e-9 && abs(t - current) < abs(best - current))) {
        bestCost = cost; best = t
      }
      t += 0.01f
    }
    return (current + 0.5f * (best - current)).coerceIn(MIN_TAU, MAX_TAU)
  }
}
