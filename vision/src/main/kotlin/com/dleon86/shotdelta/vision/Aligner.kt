package com.dleon86.shotdelta.vision

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Lines up two straightened photos of the same sheet. Corner-based straightening gets close,
 * but the paper curls and the corners are only found to a few pixels, so:
 *  1. a global homography (ECC) fixes overall shift, scale and tilt, then
 *  2. a grid of local shifts (phase correlation per tile) fixes ripples, like the bottom edge curling.
 */
object Aligner {
    private const val ECC_SCALE = 0.25
    private const val TILES_X = 6
    private const val TILES_Y = 9
    private const val MAX_LOCAL_SHIFT_MM = 3.0

    /** Returns [moving] warped so that it lines up with [reference]. Both must be the same size. */
    fun align(reference: Mat, moving: Mat): Mat {
        val globallyAligned = alignGlobal(reference, moving)
        return alignLocal(reference, globallyAligned).also { globallyAligned.release() }
    }

    private fun gray(bgr: Mat): Mat = Mat().also { Imgproc.cvtColor(bgr, it, Imgproc.COLOR_BGR2GRAY) }

    private fun alignGlobal(reference: Mat, moving: Mat): Mat {
        val small = Size(reference.width() * ECC_SCALE, reference.height() * ECC_SCALE)
        val refSmall = Mat(); val movSmall = Mat()
        Imgproc.resize(gray(reference), refSmall, small, 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.resize(gray(moving), movSmall, small, 0.0, 0.0, Imgproc.INTER_AREA)

        val warp = Mat.eye(3, 3, CvType.CV_32F)
        try {
            Video.findTransformECC(
                refSmall, movSmall, warp, Video.MOTION_HOMOGRAPHY,
                TermCriteria(TermCriteria.COUNT + TermCriteria.EPS, 100, 1e-5), Mat(), 5,
            )
        } catch (e: Exception) {
            // ECC didn't converge; corner straightening alone is still a usable starting point.
            return moving.clone()
        }

        // The homography was found at reduced scale: H_full = S * H_small * S^-1.
        val s = Mat.eye(3, 3, CvType.CV_32F).apply { put(0, 0, 1 / ECC_SCALE); put(1, 1, 1 / ECC_SCALE) }
        val sInv = Mat.eye(3, 3, CvType.CV_32F).apply { put(0, 0, ECC_SCALE); put(1, 1, ECC_SCALE) }
        val full = Mat()
        Core.gemm(s, warp, 1.0, Mat(), 0.0, full)
        Core.gemm(full, sInv, 1.0, Mat(), 0.0, full)

        val out = Mat()
        // ECC's warp maps reference coordinates into the moving image, hence WARP_INVERSE_MAP.
        Imgproc.warpPerspective(
            moving, out, full, reference.size(),
            Imgproc.INTER_LINEAR + Imgproc.WARP_INVERSE_MAP, Core.BORDER_REPLICATE,
        )
        return out
    }

    private fun alignLocal(reference: Mat, moving: Mat): Mat {
        val refGray = Mat(); val movGray = Mat()
        gray(reference).convertTo(refGray, CvType.CV_32F)
        gray(moving).convertTo(movGray, CvType.CV_32F)

        val tileW = reference.width() / TILES_X
        val tileH = reference.height() / TILES_Y
        val window = Mat()
        Imgproc.createHanningWindow(window, Size(tileW.toDouble(), tileH.toDouble()), CvType.CV_32F)
        val maxShiftPx = MAX_LOCAL_SHIFT_MM * PX_PER_MM

        val dxGrid = Mat(TILES_Y, TILES_X, CvType.CV_32F)
        val dyGrid = Mat(TILES_Y, TILES_X, CvType.CV_32F)
        for (ty in 0 until TILES_Y) for (tx in 0 until TILES_X) {
            val r = Rect(tx * tileW, ty * tileH, tileW, tileH)
            // phaseCorrelate reports how far the moving tile's content sits from the reference tile's.
            val shift = Imgproc.phaseCorrelate(refGray.submat(r), movGray.submat(r), window)
            val ok = hypot(shift.x, shift.y) <= maxShiftPx && abs(shift.x) + abs(shift.y) > 0.0
            dxGrid.put(ty, tx, if (ok) shift.x else 0.0)
            dyGrid.put(ty, tx, if (ok) shift.y else 0.0)
        }

        // Smoothly interpolate the per-tile shifts into a full-size displacement field.
        val dx = Mat(); val dy = Mat()
        Imgproc.resize(dxGrid, dx, reference.size(), 0.0, 0.0, Imgproc.INTER_CUBIC)
        Imgproc.resize(dyGrid, dy, reference.size(), 0.0, 0.0, Imgproc.INTER_CUBIC)

        val mapX = Mat(reference.size(), CvType.CV_32F)
        val mapY = Mat(reference.size(), CvType.CV_32F)
        val rowX = FloatArray(reference.width())
        val dxRow = FloatArray(reference.width())
        val dyRow = FloatArray(reference.width())
        for (y in 0 until reference.height()) {
            dx.get(y, 0, dxRow); dy.get(y, 0, dyRow)
            for (x in rowX.indices) rowX[x] = x + dxRow[x]
            mapX.put(y, 0, rowX)
            for (x in rowX.indices) rowX[x] = y + dyRow[x]
            mapY.put(y, 0, rowX)
        }
        val out = Mat()
        Imgproc.remap(moving, out, mapX, mapY, Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
        // Full-size float buffers (~9 MB each); free them now rather than waiting for the GC.
        listOf(refGray, movGray, window, dx, dy, mapX, mapY, dxGrid, dyGrid).forEach { it.release() }
        return out
    }
}
