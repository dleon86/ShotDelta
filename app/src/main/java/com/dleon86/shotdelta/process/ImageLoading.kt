package com.dleon86.shotdelta.process

import androidx.exifinterface.media.ExifInterface
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import java.io.File

/**
 * Reads a JPEG as an upright BGR image. Cameras often save pixels in sensor orientation and add
 * an EXIF "rotate me" flag instead of rotating; OpenCV's imread ignores that flag, so apply it here.
 */
fun loadUpright(file: File): Mat {
    val mat = Imgcodecs.imread(file.absolutePath, Imgcodecs.IMREAD_COLOR or Imgcodecs.IMREAD_IGNORE_ORIENTATION)
    require(!mat.empty()) { "Couldn't read image ${file.name}" }
    val orientation = ExifInterface(file.absolutePath)
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    val rotate = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> Core.ROTATE_90_CLOCKWISE
        ExifInterface.ORIENTATION_ROTATE_180 -> Core.ROTATE_180
        ExifInterface.ORIENTATION_ROTATE_270 -> Core.ROTATE_90_COUNTERCLOCKWISE
        else -> return mat
    }
    return Mat().also { Core.rotate(mat, it, rotate); mat.release() }
}
