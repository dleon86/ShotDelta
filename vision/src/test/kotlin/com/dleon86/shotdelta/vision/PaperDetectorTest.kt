package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Rect

class PaperDetectorTest {
    @Test fun findsPaperInAllSamplePhotos() {
        TestImages.all().forEach { (name, bgr) ->
            val q = PaperDetector.detect(bgr)
            q?.let { TestImages.writeDebug("paper_$name", TestImages.drawQuad(bgr, it)) }
            assertNotNull("no paper in $name", q)
            assertTrue("too small in $name", q!!.areaPx() / (bgr.width() * bgr.height()) > 0.3)
        }
    }

    @Test fun firstAndLastPhotoCornersMatchHandMeasured() {
        // Hand-measured from the originals (3072x4080); tolerance 150 px because the bottom edge curls.
        assertQuadNear(
            Quad(Vec2(618.0, 453.0), Vec2(2544.0, 424.0), Vec2(2499.0, 3091.0), Vec2(632.0, 3040.0)),
            PaperDetector.detect(TestImages.bgr(0)), 150.0,
        )
        assertQuadNear(
            Quad(Vec2(231.0, 384.0), Vec2(2556.0, 353.0), Vec2(2479.0, 3468.0), Vec2(265.0, 3468.0)),
            PaperDetector.detect(TestImages.bgr(5)), 150.0,
        )
    }

    @Test fun plainWoodHasNoPaper() {
        // The strip of backstop below the target in photo 0.
        val wood = TestImages.bgr(0).submat(Rect(0, 3250, 3072, 830))
        assertNull(PaperDetector.detect(wood))
    }
}
