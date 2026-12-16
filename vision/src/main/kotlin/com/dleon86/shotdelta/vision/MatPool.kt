package com.dleon86.shotdelta.vision

import org.opencv.core.Mat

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
