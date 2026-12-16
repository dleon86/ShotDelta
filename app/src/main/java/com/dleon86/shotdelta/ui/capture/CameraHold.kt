package com.dleon86.shotdelta.ui.capture

import android.content.Context
import android.hardware.camera2.CaptureRequest
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.MeteringPoint
import androidx.core.content.ContextCompat

/**
 * Focuses and sets exposure for [point], then keeps that focus. CameraX normally goes back to
 * automatic after 5 seconds; disableAutoCancel stops that. [onDone] runs once focusing has finished,
 * whether or not it succeeded.
 */
fun Camera.focusAt(point: MeteringPoint, context: Context, onDone: () -> Unit = {}) {
    val action = FocusMeteringAction.Builder(point).disableAutoCancel().build()
    cameraControl.startFocusAndMetering(action).addListener(onDone, ContextCompat.getMainExecutor(context))
}

/** Freezes exposure and white balance where they are now. CameraX has no call for this, so it goes through Camera2. */
@OptIn(ExperimentalCamera2Interop::class)
fun Camera.holdExposure() {
    Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(
        CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
            .build(),
    )
}

/** Hands focus, exposure and white balance back to the camera. */
@OptIn(ExperimentalCamera2Interop::class)
fun Camera.releaseHold() {
    Camera2CameraControl.from(cameraControl).clearCaptureRequestOptions()
    cameraControl.cancelFocusAndMetering()
}
