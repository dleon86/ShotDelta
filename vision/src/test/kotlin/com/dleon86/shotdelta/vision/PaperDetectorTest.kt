package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgcodecs.Imgcodecs
import java.io.File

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

    /**
     * The owner's live camera frame, with blue lowered a little to put the pale paper margin where the
     * camera's analysis frames had it. With one fixed cutoff the outline fell back to the dark
     * silhouette and its corners landed on the head.
     */
    @Test fun warmLightKeepsTheWholeSheetNotJustTheSilhouette() {
        val frame = Imgcodecs.imread(File(System.getProperty("shots002Dir")!!, "live_frame_warm_light.png").absolutePath)
        val channels = mutableListOf<Mat>()
        Core.split(frame, channels)
        Core.subtract(channels[0], Scalar(15.0), channels[0])
        Core.merge(channels, frame)
        assertQuadNear(
            // Hand-measured paper corners in this 472x628 frame.
            Quad(Vec2(70.0, 60.0), Vec2(397.0, 55.0), Vec2(395.0, 522.0), Vec2(90.0, 525.0)),
            PaperDetector.detect(frame), 20.0,
        )
    }

    /** Sheet-shaped but too small is the subtle failure: it trims the top strip off the photo. */
    @Test fun warmLightPhotoKeepsTheTopStripOfTheSheet() {
        val photo = Imgcodecs.imread(File(System.getProperty("shots002Dir")!!, "photo_9_small.jpg").absolutePath)
        val q = requireNotNull(PaperDetector.detect(photo))
        // In this 1000 px tall photo the paper's top edge is at about y = 125; the old outline was at 150+.
        assertTrue("top edge at ${q.tl.y}, ${q.tr.y}", maxOf(q.tl.y, q.tr.y) < 140.0)
    }

    @Test fun plainWoodHasNoPaper() {
        // The strip of backstop below the target in photo 0.
        val wood = TestImages.bgr(0).submat(Rect(0, 3250, 3072, 830))
        assertNull(PaperDetector.detect(wood))
    }
}
