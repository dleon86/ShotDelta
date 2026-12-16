package com.dleon86.shotdelta.vision

import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.features2d.BFMatcher
import org.opencv.features2d.SIFT
import org.opencv.imgproc.Imgproc
import org.opencv.video.DISOpticalFlow
import kotlin.math.hypot

/**
 * Lines up two straightened photos of a Shoot-N-C by matching small details (print, old halos,
 * creases) instead of overall brightness, which shifts a lot between lenses and scope zooms.
 *  1. Matched details give one overall correction (homography).
 *  2. Optical flow then follows ripples in the sheet, smoothed and limited so it can bend the paper
 *     but not move a single halo.
 */
object FeatureAligner {
    private const val MAX_FEATURES = 4000
    private const val MAX_SHIFT_MM = 20.0
    private const val MIN_MATCHES = 25
    private const val MAX_RIPPLE_MM = 4.0
    private const val RIPPLE_SMOOTHING_MM = 6.0

    /** Returns [moving] lined up with [reference], or null if too little detail matches to trust it. */
    fun align(reference: Mat, moving: Mat): Mat? = MatPool().use { pool ->
        val refGray = pool.keep(evenGray(reference))
        val correction = pool.keep(overallCorrection(refGray, pool.keep(evenGray(moving))) ?: return null)
        val overall = pool.mat()
        Imgproc.warpPerspective(moving, overall, correction, reference.size(), Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
        followRipples(refGray, pool.keep(evenGray(overall)), overall)
    }

    /** Gray with local contrast evened out, so shade and glare matter less. */
    private fun evenGray(bgr: Mat): Mat {
        val gray = Mat()
        Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)
        Imgproc.createCLAHE(3.0, Size(8.0, 8.0)).apply(gray, gray)
        return gray
    }

    private fun overallCorrection(reference: Mat, moving: Mat): Mat? = MatPool().use { pool ->
        val sift = SIFT.create(MAX_FEATURES)
        val refPoints = pool.keep(MatOfKeyPoint()); val refDetail = pool.mat()
        val movPoints = pool.keep(MatOfKeyPoint()); val movDetail = pool.mat()
        sift.detectAndCompute(reference, pool.mat(), refPoints, refDetail)
        sift.detectAndCompute(moving, pool.mat(), movPoints, movDetail)
        if (refDetail.rows() < MIN_MATCHES || movDetail.rows() < MIN_MATCHES) return null

        val pairs = mutableListOf<MatOfDMatch>()
        BFMatcher.create().knnMatch(movDetail, refDetail, pairs, 2)
        val from = movPoints.toArray(); val to = refPoints.toArray()
        val maxShift = MAX_SHIFT_MM * PX_PER_MM
        val matched = pairs.mapNotNull { pair ->
            val m = pool.keep(pair).toArray()
            // Keep a match only if it's clearly better than the runner-up: the dots and halos repeat.
            if (m.size < 2 || m[0].distance > 0.75 * m[1].distance) return@mapNotNull null
            val a = from[m[0].queryIdx].pt; val b = to[m[0].trainIdx].pt
            // Both photos are already straightened, so real matches are close together.
            (a to b).takeIf { hypot(a.x - b.x, a.y - b.y) < maxShift }
        }
        if (matched.size < MIN_MATCHES) return null
        val agree = pool.mat()
        val correction = Calib3d.findHomography(
            pool.keep(MatOfPoint2f(*matched.map { it.first }.toTypedArray())),
            pool.keep(MatOfPoint2f(*matched.map { it.second }.toTypedArray())),
            Calib3d.RANSAC, 8.0, agree,
        )
        correction.takeIf { !it.empty() && Core.countNonZero(agree) >= MIN_MATCHES }
    }

    private fun followRipples(refGray: Mat, movGray: Mat, moving: Mat): Mat = MatPool().use { pool ->
        val flow = pool.mat()
        DISOpticalFlow.create(DISOpticalFlow.PRESET_FAST).calc(refGray, movGray, flow)
        val parts = mutableListOf<Mat>()
        Core.split(flow, parts)
        val limit = MAX_RIPPLE_MM * PX_PER_MM
        val maps = parts.mapIndexed { axis, shift ->
            pool.keep(shift)
            Core.min(shift, Scalar(limit), shift)
            Core.max(shift, Scalar(-limit), shift)
            Imgproc.medianBlur(shift, shift, 5)
            Imgproc.GaussianBlur(shift, shift, Size(), RIPPLE_SMOOTHING_MM * PX_PER_MM)
            // remap wants absolute positions, so add each pixel's own coordinate to its shift.
            val position = pool.keep(pixelPositions(moving.size(), axis))
            Core.add(position, shift, position)
            position
        }
        Mat().also { Imgproc.remap(moving, it, maps[0], maps[1], Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE) }
    }

    /** An image where each pixel holds its own x ([axis] 0) or y ([axis] 1). */
    private fun pixelPositions(size: Size, axis: Int): Mat {
        val w = size.width.toInt(); val h = size.height.toInt()
        val out = Mat(h, w, CvType.CV_32F)
        val row = FloatArray(w) { it.toFloat() }
        for (y in 0 until h) {
            if (axis == 1) row.fill(y.toFloat())
            out.put(y, 0, row)
        }
        return out
    }
}
