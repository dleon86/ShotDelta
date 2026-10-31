package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.TargetGeometry
import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/** Resolution of every straightened target image. A .177 pellet hole (4.5 mm) is about 18 px across. */
const val PX_PER_MM = 4.0

/**
 * Straightens a photo: maps the sheet's four corners onto a flat image of the target at
 * [PX_PER_MM], so pixel positions convert directly to millimeters on the paper.
 */
object Rectifier {
    fun rectify(bgr: Mat, quad: Quad, target: TargetGeometry): Mat {
        val w = (target.widthMm * PX_PER_MM).roundToInt()
        val h = (target.heightMm * PX_PER_MM).roundToInt()
        val src = MatOfPoint2f(*quad.corners().map { Point(it.x, it.y) }.toTypedArray())
        val dst = MatOfPoint2f(
            Point(0.0, 0.0), Point(w - 1.0, 0.0), Point(w - 1.0, h - 1.0), Point(0.0, h - 1.0),
        )
        val transform = Imgproc.getPerspectiveTransform(src, dst)
        val out = Mat()
        Imgproc.warpPerspective(bgr, out, transform, Size(w.toDouble(), h.toDouble()), Imgproc.INTER_LINEAR)
        return out
    }

    fun mmToPx(p: Vec2): Vec2 = p * PX_PER_MM
    fun pxToMm(p: Vec2): Vec2 = p * (1.0 / PX_PER_MM)
}
