package com.dleon86.shotdelta.ui.capture

import android.content.Context
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.ExtendableBuilder
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import com.dleon86.shotdelta.domain.CameraLens

/**
 * The three camera streams (on-screen preview, live analysis, saved photos), all fixed to [lens], or
 * on the normal automatic camera when it's null.
 *
 * The lens has to be set on every stream. CameraSelector also has a setPhysicalCameraId, but
 * CameraX 1.6.2 only reads it when two cameras run at once; for one camera it's silently ignored.
 * A stream's lens can't change later, so picking another lens means making a new set.
 */
class LensUseCases(context: Context, val lens: CameraLens?) {
    private val sizes = fourByThree(lens?.let { photoSizes(context, it) }.orEmpty())

    val preview: Preview = Preview.Builder()
        .setResolutionSelector(sizes)
        .onLens()
        .build()

    val analysis: ImageAnalysis = ImageAnalysis.Builder()
        .setResolutionSelector(sizes)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .onLens()
        .build()

    val imageCapture: ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setResolutionSelector(sizes)
        .onLens()
        .build()

    @OptIn(ExperimentalCamera2Interop::class)
    private fun <U, B : ExtendableBuilder<U>> B.onLens(): B = apply {
        if (lens != null) Camera2Interop.Extender(this).setPhysicalCameraId(lens.id)
    }
}

/**
 * Prefers 4:3 sizes, the sensor's own shape. [supported] limits the choice to what the lens offers:
 * CameraX picks from the main lens's list, and when another lens lacks that size, Android quietly
 * swaps in a different one (a small square, on the Pixel 10 Pro XL).
 */
private fun fourByThree(supported: Set<Size>) = ResolutionSelector.Builder()
    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
    .setResolutionFilter { sizes, _ -> sizes.filter { it in supported }.ifEmpty { sizes } }
    .build()
