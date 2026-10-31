package com.dleon86.shotdelta.ui.capture

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.vision.PaperDetector
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/** One analyzed camera frame: where the sheet is, in upright frame pixels (or null if not found). */
data class FrameResult(val corners: List<Vec2>?, val width: Int, val height: Int, val timeMs: Long)

/**
 * Runs paper detection on live camera frames. CameraX delivers frames in sensor orientation plus a
 * rotation to apply; we rotate first so corner positions match what the user sees on screen.
 * Requires the analysis use case to output RGBA_8888.
 */
class PaperAnalyzer(private val onResult: (FrameResult) -> Unit) : ImageAnalysis.Analyzer {
    override fun analyze(image: ImageProxy) {
        image.use {
            val plane = it.planes[0]
            val rowPixels = plane.rowStride / plane.pixelStride
            // The buffer may have padding at the end of each row, so wrap it at the padded width and crop.
            val padded = Mat(it.height, rowPixels, CvType.CV_8UC4)
            val bytes = ByteArray(plane.buffer.remaining())
            plane.buffer.get(bytes)
            padded.put(0, 0, bytes)
            val rgba = padded.colRange(0, it.width)

            val bgr = Mat()
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            val upright = when (it.imageInfo.rotationDegrees) {
                90 -> Mat().also { m -> Core.rotate(bgr, m, Core.ROTATE_90_CLOCKWISE) }
                180 -> Mat().also { m -> Core.rotate(bgr, m, Core.ROTATE_180) }
                270 -> Mat().also { m -> Core.rotate(bgr, m, Core.ROTATE_90_COUNTERCLOCKWISE) }
                else -> bgr
            }
            val quad = PaperDetector.detect(upright)
            onResult(FrameResult(quad?.corners(), upright.width(), upright.height(), System.currentTimeMillis()))
        }
    }
}
