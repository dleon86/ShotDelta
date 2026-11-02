package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs

/**
 * Finds the target sheet in a photo. The BC-27 is printed in blues on paper, and the backstop is
 * brown wood, so "noticeably bluer than red" separates them well. The largest bluish blob's convex
 * hull is the sheet (the hull also swallows the orange center and any holes).
 *
 * How blue the pale paper looks depends on the light, so no single cutoff works. In warm light the
 * paper falls below a strict cutoff and only the dark silhouette is left, whose outline runs across
 * the head; a loose cutoff can take in gray wood. So several cutoffs are tried, strictest first, and
 * a looser one wins only if its outline is shaped like the sheet and clearly bigger.
 */
object PaperDetector {
    private const val WORK_LONG_SIDE = 800.0
    private const val MIN_AREA_FRACTION = 0.15
    // Blue minus red. Measured: paper and print ~80-250 depending on the light, weathered gray wood
    // up to ~30, brown wood below 0. Strictest first.
    private val BLUE_MARGINS = listOf(80.0, 65.0, 50.0, 40.0)
    private const val SHEET_ASPECT = 1.5
    private const val MAX_ANGLE_ERROR_DEG = 7.0
    private const val MAX_ASPECT_ERROR = 0.12
    // A looser cutoff has to add real area. Measured: recovering paper the strict cutoff lost adds
    // 3-10%, while wood slivers add at most 2.4%, and they would shift corners between photos.
    private const val MIN_AREA_GAIN = 1.03

    /** [bgr] is a color image at any resolution. Corners come back in that image's pixels. */
    fun detect(bgr: Mat): Quad? {
        // Shrink big photos for speed; never enlarge small camera frames.
        val scale = minOf(1.0, WORK_LONG_SIDE / maxOf(bgr.width(), bgr.height()))
        val small = Mat()
        var blueness: Mat? = null
        // Called for every live camera frame, so release native buffers right away.
        try {
            Imgproc.resize(bgr, small, Size(bgr.width() * scale, bgr.height() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
            blueness = blueMinusRed(small)
            val minArea = MIN_AREA_FRACTION * small.width() * small.height()

            val quads = BLUE_MARGINS.mapNotNull { outline(blueness, it, minArea) }
            var best: Quad? = null
            for (q in quads.filter { it.isSheetShaped() }) {
                if (best == null || q.areaPx() > best.areaPx() * MIN_AREA_GAIN) best = q
            }
            // Nothing looks like a sheet (e.g. held at a steep angle): the strictest outline is the
            // safest guess, and the capture screen coaches from its shape.
            return (best ?: quads.firstOrNull())?.scaled(1.0 / scale)
        } finally {
            small.release()
            blueness?.release()
        }
    }

    /** The outline of the largest blob bluer than [margin], or null if there's no big enough blob. */
    private fun outline(blueness: Mat, margin: Double, minArea: Double): Quad? {
        val mask = Mat()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        try {
            Imgproc.threshold(blueness, mask, margin, 255.0, Imgproc.THRESH_BINARY)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
            kernel.release()

            Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val largest = contours.maxByOrNull { Imgproc.contourArea(it) } ?: return null
            if (Imgproc.contourArea(largest) < minArea) return null

            val hullIdx = MatOfInt()
            Imgproc.convexHull(largest, hullIdx)
            val pts = largest.toArray()
            val hull = hullIdx.toArray().map { Vec2(pts[it].x, pts[it].y) }
            hullIdx.release()
            return Quad.fromOutline(hull).takeIf { it.areaPx() >= minArea }
        } finally {
            mask.release()
            hierarchy.release()
            contours.forEach { it.release() }
        }
    }

    private fun Quad.isSheetShaped(): Boolean {
        val width = ((tr - tl).length() + (br - bl).length()) / 2
        val height = ((bl - tl).length() + (br - tr).length()) / 2
        return cornerAnglesDeg().all { abs(it - 90.0) <= MAX_ANGLE_ERROR_DEG } &&
            abs(height / width / SHEET_ASPECT - 1.0) <= MAX_ASPECT_ERROR
    }

    /** Blue minus red for each pixel; saturates at 0 where red >= blue (wood, shadows). */
    private fun blueMinusRed(bgr: Mat): Mat {
        val channels = mutableListOf<Mat>()
        Core.split(bgr, channels)
        val diff = Mat()
        Core.subtract(channels[0], channels[2], diff)
        channels.forEach { it.release() }
        return diff
    }
}
