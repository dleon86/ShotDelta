package com.dleon86.shotdelta.ui.capture

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.dleon86.shotdelta.domain.CameraLens
import com.dleon86.shotdelta.domain.PhysicalLens
import com.dleon86.shotdelta.domain.lensMenu
import java.io.File
import kotlin.math.abs

/**
 * The rear lenses the user can pick from, or an empty list if this phone doesn't offer them separately.
 *
 * Android shows apps one "logical" rear camera and swaps the real lenses behind it as it sees fit.
 * Up against an eyepiece that looks random. The logical camera also lists its physical lenses, and
 * asking for one of those by id is what stops the swapping.
 */
fun backLenses(context: Context): List<CameraLens> = try {
    val manager = context.getSystemService(CameraManager::class.java)
    val back = manager.cameraIdList.map { manager.getCameraCharacteristics(it) }
        .firstOrNull { it.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
    val mainFocal = back?.focalMm()
    if (mainFocal == null) emptyList() else {
        val lenses = back.physicalCameraIds.mapNotNull { id ->
            val c = manager.getCameraCharacteristics(id)
            val focal = c.focalMm()
            val sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            if (focal == null || sensor == null) null else PhysicalLens(id, focal, sensor.width.toDouble())
        }
        lensMenu(lenses, mainFocal)
    }
} catch (e: Exception) {
    // Some phones throw while listing cameras. The normal camera still works without a menu.
    Log.w("ShotDelta", "Couldn't list the rear lenses", e)
    emptyList()
}

private fun CameraCharacteristics.focalMm(): Double? =
    get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()?.toDouble()

/** The photo sizes this one lens supports, which can differ from the main lens's. */
fun photoSizes(context: Context, lens: CameraLens): Set<Size> =
    context.getSystemService(CameraManager::class.java).getCameraCharacteristics(lens.id)
        .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        ?.getOutputSizes(ImageFormat.JPEG)?.toSet().orEmpty()

/** True if the photo says it was taken with a different lens. A photo that doesn't say gets the benefit of the doubt. */
fun takenWithAnotherLens(photo: File, lens: CameraLens): Boolean {
    val focal = try {
        ExifInterface(photo).getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
    } catch (e: Exception) {
        0.0
    }
    return focal > 0 && abs(focal - lens.focalMm) > 0.1
}
