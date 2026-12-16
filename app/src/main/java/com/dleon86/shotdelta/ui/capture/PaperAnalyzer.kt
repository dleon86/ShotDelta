package com.dleon86.shotdelta.ui.capture

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.vision.Quad
import com.dleon86.shotdelta.vision.TargetVision
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/** One analyzed camera frame: where the sheet is, in upright frame pixels (or null if not found). */
data class FrameResult(val corners: List<Vec2>?, val width: Int, val height: Int, val timeMs: Long)

/**
 * Looks for the target sheet in live camera frames. CameraX delivers frames in sensor orientation plus a
 * rotation to apply; we rotate first so corner positions match what the user sees on screen.
 * Requires the analysis use case to output RGBA_8888.
 *
 * This runs many times a second, so its buffers are reused and native Mats are released promptly
 * rather than left for the garbage collector.
 */
class PaperAnalyzer(private val vision: TargetVision, private val onResult: (FrameResult) -> Unit) : ImageAnalysis.Analyzer {
    private var bytes = ByteArray(0)
    private var padded = Mat()
    private val bgr = Mat()
    private val rotated = Mat()
    private var lastSeen: Quad? = null

    override fun analyze(image: ImageProxy) {
        image.use {
            val plane = it.planes[0]
            val rowPixels = plane.rowStride / plane.pixelStride
            // The buffer may have padding at the end of each row, so wrap it at the padded width and crop.
            if (padded.rows() != it.height || padded.cols() != rowPixels) {
                padded.release()
                padded = Mat(it.height, rowPixels, CvType.CV_8UC4)
            }
            val size = plane.buffer.remaining()
            if (bytes.size != size) bytes = ByteArray(size)
            plane.buffer.get(bytes)
            padded.put(0, 0, bytes)
            val rgba = padded.colRange(0, it.width)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            rgba.release()

            val upright = when (it.imageInfo.rotationDegrees) {
                90 -> rotated.also { m -> Core.rotate(bgr, m, Core.ROTATE_90_CLOCKWISE) }
                180 -> rotated.also { m -> Core.rotate(bgr, m, Core.ROTATE_180) }
                270 -> rotated.also { m -> Core.rotate(bgr, m, Core.ROTATE_90_COUNTERCLOCKWISE) }
                else -> bgr
            }
            val quad = vision.findSheet(upright, hint = lastSeen)
            lastSeen = quad
            onResult(FrameResult(quad?.corners(), upright.width(), upright.height(), System.currentTimeMillis()))
        }
    }
}
