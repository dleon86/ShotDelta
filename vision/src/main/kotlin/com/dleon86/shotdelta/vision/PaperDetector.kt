package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Finds the target sheet in a photo. The BC-27 is printed in blues on paper, and the backstop is
 * brown wood, so "noticeably bluer than red" separates them well. The largest bluish blob's convex
 * hull is the sheet (the hull also swallows the orange center and any holes).
 */
object PaperDetector {
    private const val WORK_LONG_SIDE = 800.0
    private const val MIN_AREA_FRACTION = 0.15
    // Measured on shots/001: paper and print score ~170-250 (blue minus red), weathered gray wood
    // up to ~30, brown wood below 0. 80 sits well clear of both.
    private const val BLUE_MARGIN = 80.0

    /** [bgr] is a color image at any resolution. Corners come back in that image's pixels. */
    fun detect(bgr: Mat): Quad? {
        // Shrink big photos for speed; never enlarge small camera frames.
        val scale = minOf(1.0, WORK_LONG_SIDE / maxOf(bgr.width(), bgr.height()))
        val small = Mat()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        var mask: Mat? = null
        // Called for every live camera frame, so release native buffers right away.
        try {
            Imgproc.resize(bgr, small, Size(bgr.width() * scale, bgr.height() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)

            mask = bluishMask(small)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
            kernel.release()

            Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val largest = contours.maxByOrNull { Imgproc.contourArea(it) } ?: return null
            if (Imgproc.contourArea(largest) < MIN_AREA_FRACTION * small.width() * small.height()) return null

            val hullIdx = MatOfInt()
            Imgproc.convexHull(largest, hullIdx)
            val pts = largest.toArray()
            val hull = hullIdx.toArray().map { Vec2(pts[it].x, pts[it].y) }
            hullIdx.release()
            val quad = Quad.fromOutline(hull)
            if (quad.areaPx() < MIN_AREA_FRACTION * small.width() * small.height()) return null
            return quad.scaled(1.0 / scale)
        } finally {
            small.release()
            hierarchy.release()
            mask?.release()
            contours.forEach { it.release() }
        }
    }

    /** 255 where blue exceeds red by a margin (paper and print), 0 elsewhere (wood, shadows). */
    private fun bluishMask(bgr: Mat): Mat {
        val channels = mutableListOf<Mat>()
        Core.split(bgr, channels)
        val diff = Mat()
        Core.subtract(channels[0], channels[2], diff) // saturates at 0 where red >= blue
        val mask = Mat()
        Imgproc.threshold(diff, mask, BLUE_MARGIN, 255.0, Imgproc.THRESH_BINARY)
        channels.forEach { it.release() }
        diff.release()
        return mask
    }
}
