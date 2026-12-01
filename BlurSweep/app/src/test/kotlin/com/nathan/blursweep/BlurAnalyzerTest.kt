package com.nathan.blursweep

import com.nathan.blursweep.analysis.BlurAnalyzer
import com.nathan.blursweep.analysis.Tuner
import com.nathan.blursweep.data.Bursts
import com.nathan.blursweep.data.Photo
import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.ConvolveOp
import java.awt.image.Kernel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurAnalyzerTest {
  private fun syntheticSamples(): List<BufferedImage> {
    val size = BlurAnalyzer.ANALYSIS_SIZE
    return (0 until 6).map { seed ->
      val img = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
      val g = img.createGraphics()
      g.color = Color(220 - seed * 12, 215 - seed * 10, 205 - seed * 8)
      g.fillRect(0, 0, size, size)
      val step = 12 + seed * 3
      for (y in 0 until size step step) {
        for (x in 0 until size step step) {
          val checker = ((x / step) + (y / step)) % 2 == 0
          g.color = if (checker) Color(25 + seed * 8, 30, 35) else Color(235, 230, 220)
          g.fillRect(x, y, step / 2 + 1, step / 2 + 1)
        }
      }
      g.color = Color(15, 15, 15)
      for (i in 0 until size step (18 + seed * 2)) {
        g.drawLine(i, 0, size - 1, size - 1 - i)
        g.drawLine(0, i, size - 1 - i, size - 1)
      }
      g.dispose()
      img
    }
  }

  private fun blur(img: BufferedImage, r: Int): BufferedImage {
    val n = 2 * r + 1
    val k = Kernel(n, n, FloatArray(n * n) { 1f / (n * n) })
    return ConvolveOp(k, ConvolveOp.EDGE_NO_OP, null).filter(img, null)
  }

  private fun score(img: BufferedImage): BlurAnalyzer.Result {
    val px = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
    return BlurAnalyzer.analyze(px, img.width, img.height)
  }

  @Test
  fun calibration() {
    val images = syntheticSamples()
    val sharp = ArrayList<Float>(); val b2 = ArrayList<Float>(); val b5 = ArrayList<Float>()
    for (img in images) {
      val s = score(img)
      sharp += s.sharpness
      b2 += score(blur(img, 2)).sharpness
      b5 += score(blur(img, 5)).sharpness
    }
    fun stat(n: String, l: List<Float>) =
      println("%-10s n=%d min=%.2f p10=%.2f med=%.2f max=%.2f".format(n, l.size, l.min(), l.sorted()[l.size / 10], l.sorted()[l.size / 2], l.max()))
    stat("sharp", sharp); stat("blur r2", b2); stat("blur r5", b5)
    val tau = Tuner.DEFAULT_TAU
    println("default tau=$tau flagged: sharp=${sharp.count { it < tau }} r2=${b2.count { it < tau }} r5=${b5.count { it < tau }}")
    assertTrue(b5.average() < sharp.average() - 0.8)
    assertTrue(b2.average() < sharp.average() - 0.3)
  }

  @Test
  fun blankDarkAndBlankWhiteAreFlagged() {
    val w = 448; val h = 448
    val darkPx = IntArray(w * h) { i ->
      val v = 5 + (i % 4)
      (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val darkRes = BlurAnalyzer.analyze(darkPx, w, h)
    assertEquals(1, darkRes.blank)
    assertTrue(darkRes.sharpness < 1.0f)

    val whitePx = IntArray(w * h) { i ->
      val v = 248 + (i % 4)
      (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val whiteRes = BlurAnalyzer.analyze(whitePx, w, h)
    assertEquals(2, whiteRes.blank)
    assertTrue(whiteRes.sharpness < 1.0f)

    // A white page with crisp dark text/grid in the center must NOT be marked blank white
    val docPx = whitePx.clone()
    for (y in 100 until 340) {
      for (x in 100 until 340) {
        if (y % 14 < 3 || x % 24 == 0) docPx[y * w + x] = 0xFF101010.toInt()
      }
    }
    val docRes = BlurAnalyzer.analyze(docPx, w, h)
    assertEquals(0, docRes.blank)
    assertFalse(docRes.lowDetail)
    assertTrue(docRes.sharpness > 2.2f)
  }

  @Test
  fun burstGroupingFindsSequencesAndSharpestFrame() {
    fun p(id: Long, taken: Long, sharp: Float, dir: String = "DCIM/Camera/", blank: Int = 0) =
      Photo(id, sharp, "${dir}IMG_$id.jpg", 4000, 3000, taken, dir, blank, false, 0)

    val photos = listOf(
      p(1, 1000L, 1.4f),
      p(2, 1600L, 2.6f), // sharpest in burst 1
      p(3, 2100L, 1.8f),
      p(4, 50_000L, 2.5f), // standalone
    )
    val groups = Bursts.group(photos, minSize = 3)
    assertEquals(1, groups.size)
    assertEquals(listOf(1L, 2L, 3L), groups[0].map { it.id })
    assertEquals(2L, Bursts.best(groups[0]))
  }

  @Test
  fun portraitWithBokehIsNotBlurry() {
    val img = syntheticSamples().first()
    val fullBlur = blur(img, 7)
    val out = BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_RGB)
    val g = out.graphics
    g.drawImage(fullBlur, 0, 0, null)
    val cx = img.width / 4; val cy = img.height / 4; val cw = img.width / 2; val ch = img.height / 2
    g.drawImage(img.getSubimage(cx, cy, cw, ch), cx, cy, null)
    val r = score(out); val sharpScore = score(img); val allBlur = score(fullBlur)
    println("bokeh=${r.sharpness} sharp=${sharpScore.sharpness} fullBlur=${allBlur.sharpness}")
    assertTrue(r.sharpness > allBlur.sharpness + 0.5)
  }

  @Test
  fun tunerMovesAwayFromFalsePositives() {
    val labels = (0..10).map { Tuner.Label(1.6f + it * 0.03f, blurry = false) } +
      (0..5).map { Tuner.Label(0.9f + it * 0.05f, blurry = true) }
    val t = Tuner.retune(2.25f, labels)
    assertTrue("tau $t should drop", t < 2.25f)
    assertEquals(2.25f, Tuner.retune(2.25f, emptyList()), 0f)
  }
}
