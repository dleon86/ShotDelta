package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A likely new hole: its center on the target (mm) and how strongly it stands out. */
data class HoleCandidate(val centerMm: Vec2, val score: Double)

/**
 * Finds holes that appear in [current] but not in [previous]. Both must be straightened and
 * aligned to each other. Comparing against the previous photo is what lets an already-shot sheet
 * work: old holes are in both images and cancel out.
 */
object HoleDetector {
    private const val DIFF_THRESHOLD = 25.0
    private const val EDGE_MARGIN_MM = 8.0

    fun detectNew(previous: Mat, current: Mat, expected: Int, caliberMm: Double): List<HoleCandidate> {
        val diff = colorDifference(previous, current)
        // Photos taken minutes or hours apart differ in overall light. Subtracting a heavily blurred
        // copy removes that broad change and leaves small, sharp changes like new holes.
        val background = Mat()
        Imgproc.GaussianBlur(diff, background, Size(0.0, 0.0), 15.0 * PX_PER_MM)
        Core.subtract(diff, background, diff)
        Imgproc.GaussianBlur(diff, diff, Size(5.0, 5.0), 0.0)

        val mask = Mat()
        Imgproc.threshold(diff, mask, DIFF_THRESHOLD, 255.0, Imgproc.THRESH_BINARY)
        mask.convertTo(mask, CvType.CV_8U)
        // An opening about half a pellet wide erases thin slivers left by tiny misalignments
        // along printed ring lines and letters, while a real hole survives.
        val k = (caliberMm / 2 * PX_PER_MM).roundToInt().coerceAtLeast(3)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(k.toDouble(), k.toDouble()))
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)

        val labels = Mat(); val stats = Mat(); val centroids = Mat()
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, centroids)

        val rPx = caliberMm / 2 * PX_PER_MM
        val minArea = PI * (0.5 * rPx) * (0.5 * rPx)
        val maxArea = PI * (3.0 * rPx) * (3.0 * rPx)
        val margin = EDGE_MARGIN_MM * PX_PER_MM

        val candidates = mutableListOf<HoleCandidate>()
        for (i in 1 until n) { // label 0 is the background
            val area = stats.get(i, Imgproc.CC_STAT_AREA)[0]
            if (area < minArea || area > maxArea) continue
            val cx = centroids.get(i, 0)[0]
            val cy = centroids.get(i, 1)[0]
            if (cx < margin || cy < margin || cx > current.width() - margin || cy > current.height() - margin) continue

            val box = Rect(
                stats.get(i, Imgproc.CC_STAT_LEFT)[0].toInt(), stats.get(i, Imgproc.CC_STAT_TOP)[0].toInt(),
                stats.get(i, Imgproc.CC_STAT_WIDTH)[0].toInt(), stats.get(i, Imgproc.CC_STAT_HEIGHT)[0].toInt(),
            )
            val componentMask = Mat()
            Core.compare(labels.submat(box), org.opencv.core.Scalar(i.toDouble()), componentMask, Core.CMP_EQ)
            val meanDiff = Core.mean(diff.submat(box), componentMask).`val`[0]
            candidates += HoleCandidate(Rectifier.pxToMm(Vec2(cx, cy)), meanDiff * sqrt(area))
        }
        // Keep only as many as shots fired: extras are almost always lighting or alignment noise,
        // and a missed hole is one tap to add in review.
        return candidates.sortedByDescending { it.score }.take(expected)
    }

    /** Per-pixel color distance in Lab space, which tracks perceived difference better than RGB. */
    private fun colorDifference(a: Mat, b: Mat): Mat {
        val la = Mat(); val lb = Mat()
        Imgproc.cvtColor(a, la, Imgproc.COLOR_BGR2Lab)
        Imgproc.cvtColor(b, lb, Imgproc.COLOR_BGR2Lab)
        la.convertTo(la, CvType.CV_32F)
        lb.convertTo(lb, CvType.CV_32F)
        val d = Mat()
        Core.subtract(la, lb, d)
        Core.multiply(d, d, d)
        val channels = mutableListOf<Mat>()
        Core.split(d, channels)
        val sum = Mat()
        Core.add(channels[0], channels[1], sum)
        Core.add(sum, channels[2], sum)
        Core.sqrt(sum, sum)
        return sum
    }
}
