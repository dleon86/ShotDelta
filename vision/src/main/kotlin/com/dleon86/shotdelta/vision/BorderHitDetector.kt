package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/**
 * Finds new hits outside a Shoot-N-C's black circle, where there's no halo to look for:
 *  - on a cover dot, the pellet knocks the dark face off and leaves a pale patch
 *  - on the yellow-green border, it leaves a small dark hole
 *
 * Each spot is compared with the brightest border around it in the same photo, so plain shade
 * cancels out. Glare on the dots doesn't, so nothing is reported when the light or lens changed.
 */
object BorderHitDetector {
    private const val CIRCLE_MARGIN_MM = 3.0
    private const val SHEET_MARGIN_MM = 4.0
    /** Wider than a cover dot (19 mm), so there's always some border within reach. */
    private const val SURROUND_MM = 27.0
    /** A photo lined up slightly off must not turn the edge of a dot into a hit. */
    private const val SLACK_MM = 2.5

    // Brightness as a share of the border's. Dots measure 0.1-0.55, and one with its face gone 0.88.
    private const val DOT = 0.6
    private const val BARE_DOT = 0.82
    private const val BORDER = 0.85
    private const val HOLE = 0.55
    private val BARE_DOT_AREA_MM2 = 12.0..330.0 // a whole dot is about 285
    private val HOLE_AREA_MM2 = 6.0..70.0

    /** The light counts as steady if at most a quarter of the area changed by more than this. */
    private const val STEADY = 0.06

    fun detectNew(previous: Mat, current: Mat): List<HoleCandidate> = MatPool().use { pool ->
        val before = pool.keep(comparedWithBorder(previous))
        val after = pool.keep(comparedWithBorder(current))
        val area = pool.keep(searchArea(before.size()))
        if (!steadyLight(before, after, area)) return emptyList()

        val brightest = pool.mat(); val darkest = pool.mat()
        Imgproc.dilate(before, brightest, pool.keep(ellipse(SLACK_MM)))
        Imgproc.erode(before, darkest, pool.keep(ellipse(SLACK_MM)))
        fun changed(wasDark: Boolean): Mat {
            val was = pool.mat(); val now = pool.mat()
            Core.compare(if (wasDark) brightest else darkest, Scalar(if (wasDark) DOT else BORDER), was, if (wasDark) Core.CMP_LT else Core.CMP_GT)
            Core.compare(after, Scalar(if (wasDark) BARE_DOT else HOLE), now, if (wasDark) Core.CMP_GT else Core.CMP_LT)
            Core.bitwise_and(was, now, now)
            Core.bitwise_and(now, area, now)
            return now
        }
        val light = pool.keep(lightness(current))
        patches(changed(wasDark = true), speckMm = 4.0, BARE_DOT_AREA_MM2, light) +
            patches(changed(wasDark = false), speckMm = 2.0, HOLE_AREA_MM2, light)
    }

    /** Roundish patches in [mask]. Each hit is put at the patch's darkest spot: the pellet's dent or hole. */
    private fun patches(mask: Mat, speckMm: Double, sizes: ClosedRange<Double>, light: Mat): List<HoleCandidate> = MatPool().use { pool ->
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, pool.keep(ellipse(3.0)))
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, pool.keep(ellipse(speckMm)))
        val smooth = pool.mat()
        Imgproc.GaussianBlur(light, smooth, Size(), PX_PER_MM)
        val labels = pool.mat(); val stats = pool.mat(); val centers = pool.mat()
        val count = Imgproc.connectedComponentsWithStats(mask, labels, stats, centers)
        (1 until count).mapNotNull { i ->
            val size = stats.get(i, Imgproc.CC_STAT_AREA)[0] / (PX_PER_MM * PX_PER_MM)
            val w = stats.get(i, Imgproc.CC_STAT_WIDTH)[0]; val h = stats.get(i, Imgproc.CC_STAT_HEIGHT)[0]
            if (size !in sizes || maxOf(w, h) / minOf(w, h) > 2.0) return@mapNotNull null
            val patch = pool.mat(); val middle = pool.mat()
            Core.compare(labels, Scalar(i.toDouble()), patch, Core.CMP_EQ)
            // Away from the rim, which is darker too. A patch too small for that is used whole.
            Imgproc.erode(patch, middle, pool.keep(ellipse(5.0)))
            val dent = Core.minMaxLoc(smooth, if (Core.countNonZero(middle) > 0) middle else patch).minLoc
            HoleCandidate(Rectifier.pxToMm(Vec2(dent.x, dent.y)), size)
        }
    }

    private fun steadyLight(before: Mat, after: Mat, area: Mat): Boolean = MatPool().use { pool ->
        val change = pool.mat()
        Core.absdiff(before, after, change)
        val changed = pool.keep(above(change, STEADY))
        Core.bitwise_and(changed, area, changed)
        Core.countNonZero(changed) <= 0.25 * Core.countNonZero(area)
    }

    /** Each pixel's lightness as a share of the brightest border near it. */
    private fun comparedWithBorder(bgr: Mat): Mat = MatPool().use { pool ->
        val light = pool.keep(lightness(bgr))
        val border = pool.keep(light.clone())
        fillCircle(border, marginMm = 1.75) // the black circle says nothing about how bright the border is
        Imgproc.morphologyEx(border, border, Imgproc.MORPH_CLOSE, pool.keep(ellipse(SURROUND_MM)))
        Imgproc.GaussianBlur(border, border, Size(), 2 * PX_PER_MM)
        Core.max(border, Scalar(25.0), border)
        Mat().also { Core.divide(light, border, it) }
    }

    private fun searchArea(size: Size): Mat {
        val area = Mat.zeros(size, CvType.CV_8U)
        val edge = SHEET_MARGIN_MM * PX_PER_MM
        Imgproc.rectangle(area, Point(edge, edge), Point(size.width - edge, size.height - edge), Scalar(255.0), -1)
        fillCircle(area, CIRCLE_MARGIN_MM)
        return area
    }

    private fun fillCircle(image: Mat, marginMm: Double) {
        val target = Targets.SHOOT_N_C_12
        val c = Rectifier.mmToPx(target.aimPoint)
        val radius = (target.zones.last().shape.widthMm / 2 + marginMm) * PX_PER_MM
        Imgproc.circle(image, Point(c.x, c.y), radius.roundToInt(), Scalar(0.0), -1)
    }
}
