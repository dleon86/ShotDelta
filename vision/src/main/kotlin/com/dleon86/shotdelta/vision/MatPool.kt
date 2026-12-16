package com.dleon86.shotdelta.vision

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/**
 * Keeps track of temporary images so they're all freed together. OpenCV images live in native
 * memory, which Kotlin's garbage collector can't see filling up.
 */
internal class MatPool : AutoCloseable {
    private val mats = mutableListOf<Mat>()

    fun mat(): Mat = keep(Mat())
    fun <T : Mat> keep(m: T): T = m.also { mats += it }
    override fun close() = mats.forEach { it.release() }
}

/** A round brush [mm] across on a straightened image, for growing, shrinking and filling shapes. */
internal fun ellipse(mm: Double): Mat {
    val px = (mm * PX_PER_MM).roundToInt() or 1 // odd, so it has a middle pixel
    return Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(px.toDouble(), px.toDouble()))
}

/** A mask of the pixels above [cutoff]. */
internal fun above(image: Mat, cutoff: Double): Mat = Mat().also {
    Imgproc.threshold(image, it, cutoff, 255.0, Imgproc.THRESH_BINARY)
    it.convertTo(it, CvType.CV_8U)
}
