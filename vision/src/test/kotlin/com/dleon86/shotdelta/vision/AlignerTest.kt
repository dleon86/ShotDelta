package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc

class AlignerTest {
    @Test fun alignmentReducesDifference() {
        val rects = Pipeline.rectifiedSamples()
        for (i in 1 until rects.size) {
            val prev = rects[i - 1]
            val cur = rects[i]
            val aligned = Aligner.align(prev, cur)
            val before = meanAbsDiff(prev, cur)
            val after = meanAbsDiff(prev, aligned)
            assertTrue("pair ${i - 1}->$i: $before -> $after", after < before * 0.7)
        }
    }

    @Test fun writesAlignedChainForInspection() {
        Pipeline.alignedChain.forEachIndexed { i, m -> TestImages.writeDebug("aligned_$i.png", m) }
    }

    /** Mean gray difference over the silhouette body and rings, where holes and print matter. */
    private fun meanAbsDiff(a: Mat, b: Mat): Double {
        val roi = Rect(160, 600, 900, 1150) // ~40-265 mm across, 150-438 mm down
        val ga = Mat(); val gb = Mat(); val d = Mat()
        Imgproc.cvtColor(a.submat(roi), ga, Imgproc.COLOR_BGR2GRAY)
        Imgproc.cvtColor(b.submat(roi), gb, Imgproc.COLOR_BGR2GRAY)
        Core.absdiff(ga, gb, d)
        return Core.mean(d).`val`[0]
    }
}

/** Straightened sample photos, computed once for all pipeline tests. */
object Pipeline {
    private val cached: List<Mat> by lazy {
        TestImages.files.indices.map { i ->
            val bgr = TestImages.bgr(i)
            Rectifier.rectify(bgr, PaperDetector.detect(bgr)!!, Targets.BC27_12x18)
        }
    }

    fun rectifiedSamples(): List<Mat> = cached

    /** Each photo aligned onto the previous aligned one, so all share photo 0's frame. */
    val alignedChain: List<Mat> by lazy {
        val out = mutableListOf(cached[0])
        for (i in 1 until cached.size) out += Aligner.align(out.last(), cached[i])
        out
    }
}
