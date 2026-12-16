package com.dleon86.shotdelta.vision

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * How yellow-green each pixel is: the color of a Shoot-N-C's border and its halos. Around 0 for black
 * and gray, negative for red. Depending on light the border runs from mint to nearly pure yellow, so
 * this mixes Lab's green and yellow directions instead of testing for one green.
 */
internal fun yellowGreen(bgr: Mat): Mat = MatPool().use { pool ->
    val lab = pool.mat()
    Imgproc.GaussianBlur(bgr, lab, Size(5.0, 5.0), 0.0)
    Imgproc.cvtColor(lab, lab, Imgproc.COLOR_BGR2Lab)
    val channels = mutableListOf<Mat>()
    Core.split(lab, channels)
    channels.forEach { pool.keep(it) }
    // 8-bit Lab stores a (green to red) and b (blue to yellow) with 128 as neutral:
    // 0.5 * (b - 128) - (a - 128) = 0.5 * b - a + 64.
    Mat().also { Core.addWeighted(channels[2], 0.5, channels[1], -1.0, 64.0, it, CvType.CV_32F) }
}

/** How light each pixel is (Lab lightness, 0-255), lightly smoothed. */
internal fun lightness(bgr: Mat): Mat = MatPool().use { pool ->
    val lab = pool.mat(); val channel = pool.mat()
    Imgproc.GaussianBlur(bgr, lab, Size(5.0, 5.0), 0.0)
    Imgproc.cvtColor(lab, lab, Imgproc.COLOR_BGR2Lab)
    Core.extractChannel(lab, channel, 0)
    Mat().also { channel.convertTo(it, CvType.CV_32F) }
}
