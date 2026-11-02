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
    private const val SIGNAL_THRESHOLD = 10.0
    /** How much darkening counts next to the color shift. Tuned on shots/001 and shots/002. */
    private const val DARKENING_WEIGHT = 0.5
    private const val BACKGROUND_SIGMA_MM = 15.0
    // Nothing near the paper's edge counts. The pins and the BC-27's hanging hole (14 mm down) live
    // there and change between photos with the light. A stray real shot out there is one tap to add,
    // while a false one also pushes a real hole out of the shots-fired limit.
    private const val EDGE_MARGIN_MM = 20.0

    fun detectNew(previous: Mat, current: Mat, expected: Int, caliberMm: Double): List<HoleCandidate> {
        val diff = holeSignal(previous, current)
        Imgproc.GaussianBlur(diff, diff, Size(5.0, 5.0), 0.0)

        val mask = Mat()
        Imgproc.threshold(diff, mask, SIGNAL_THRESHOLD, 255.0, Imgproc.THRESH_BINARY)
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

    /**
     * How much each pixel looks like it became a hole. A hole shows the backstop through the paper,
     * so the spot gets darker (Lab L falls) and the blue paper turns brown (Lab b moves from blue
     * toward yellow). Only those directions count: a spot getting lighter or bluer isn't a new hole.
     * The color shift carries most of the weight because it barely changes with daylight, while
     * brightness does.
     */
    private fun holeSignal(previous: Mat, current: Mat): Mat {
        val before = labChannels(previous)
        val after = labChannels(current)
        val darkening = Mat().also { Core.subtract(before[0], after[0], it) }
        val browning = Mat().also { Core.subtract(after[2], before[2], it) }
        val signal = Mat.zeros(previous.size(), CvType.CV_32F)
        for ((change, weight) in listOf(darkening to DARKENING_WEIGHT, browning to 1.0)) {
            // Photos taken minutes apart differ in overall light. Subtracting a heavily blurred copy
            // removes that broad change and leaves small, sharp changes like new holes.
            val background = Mat()
            Imgproc.GaussianBlur(change, background, Size(0.0, 0.0), BACKGROUND_SIGMA_MM * PX_PER_MM)
            Core.subtract(change, background, change)
            Imgproc.threshold(change, change, 0.0, 0.0, Imgproc.THRESH_TOZERO)
            Core.scaleAdd(change, weight, signal, signal)
            background.release(); change.release()
        }
        (before + after).forEach { it.release() }
        return signal
    }

    /** The image's L, a and b channels as floats. */
    private fun labChannels(bgr: Mat): List<Mat> {
        val lab = Mat()
        Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
        lab.convertTo(lab, CvType.CV_32F)
        val channels = mutableListOf<Mat>()
        Core.split(lab, channels)
        lab.release()
        return channels
    }
}
