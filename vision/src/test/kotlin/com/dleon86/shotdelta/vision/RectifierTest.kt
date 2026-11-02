package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Mat

class RectifierTest {
    private val bc27 = Targets.BC27_12x18

    private fun rectified(i: Int): Mat {
        val bgr = TestImages.bgr(i)
        return Rectifier.rectify(bgr, PaperDetector.detect(bgr)!!, bc27)
    }

    @Test fun rectifiedSizeMatchesTarget() {
        val out = rectified(0)
        assertEquals(1219, out.width())
        assertEquals(1829, out.height())
    }

    @Test fun mmAndPxRoundTrip() {
        val p = Vec2(100.0, 250.0)
        val back = Rectifier.pxToMm(Rectifier.mmToPx(p))
        assertEquals(p.x, back.x, 1e-9)
        assertEquals(p.y, back.y, 1e-9)
    }

    @Test fun orangeTenRingIsWhereGeometrySaysInEveryPhoto() {
        // The aim point itself sits on the white "X" lettering, so sample the orange band between
        // the X ring and the 10 ring, 30 mm above and below the center.
        TestImages.files.indices.forEach { i ->
            val r = rectified(i)
            TestImages.writeDebug("rect_$i.jpg", r)
            for (dy in listOf(-30.0, 30.0)) {
                val p = bc27.aimPoint + Vec2(0.0, dy)
                assertTrue("not orange at $p in photo $i", isOrangeish(r, Rectifier.mmToPx(p)))
            }
        }
    }

    @Test fun aimPointScoresX() {
        assertEquals("X", bc27.score(bc27.aimPoint)?.label)
    }

    /** True if the 9x9 patch around [px] is mostly orange: red above blue (the paper is strongly the reverse). */
    private fun isOrangeish(bgr: Mat, px: Vec2): Boolean {
        var orange = 0
        for (dy in -4..4) for (dx in -4..4) {
            val v = bgr.get((px.y + dy * 3).toInt(), (px.x + dx * 3).toInt())
            if (v[2] - v[0] > 20) orange++
        }
        return orange > 81 / 2
    }
}
