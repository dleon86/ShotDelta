package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/**
 * Finds new hits on a Shoot-N-C: places that were black in the previous photo and are yellow-green
 * in the current one. Both must be straightened and lined up with each other.
 *
 * A hit looks one of two ways, and they're measured differently:
 *  - a ring of color around a clean, dark hole: the hit is the hole.
 *  - a splatter of flakes around a light gray pellet mark: the hit is the gray middle. The dark gaps
 *    between flakes aren't holes.
 */
object HaloDetector {
    private const val HALO_COLOR = 24.0
    /** Slightly less color already counts as an old halo, so its faint rim isn't reported as new. */
    private const val OLD_HALO_COLOR = 17.0
    private const val OLD_HALO_MARGIN_MM = 1.25
    private const val GAP_MM = 3.0
    private const val SPECK_MM = 2.5
    // Measured: whole halos 50-290 mm2, and 25 for one mostly hidden by an older halo.
    private const val MIN_AREA_MM2 = 15.0
    private const val MAX_AREA_MM2 = 900.0
    private const val MAX_LENGTH_TO_WIDTH = 3.0
    /** Smaller patches count only if a pellet hole shows; a blurrier photo can fatten an old halo this much. */
    private const val SURE_AREA_MM2 = 40.0
    /** A pellet hole is a dark spot narrower than this, and this much less yellow-green than its halo. */
    private const val HOLE_MAX_WIDTH_MM = 7.0
    private const val HOLE_CONTRAST = 10.0
    /** The hole can sit outside the new patch when an older halo covers part of the new one. */
    private const val HOLE_SEARCH_MM = 3.0
    private const val HALO_RIM_MM = 1.5
    /** Measured: splatters 40-70 mm2, halos around a clean hole 100 and up (or under 30 if mostly hidden). */
    private const val SPLATTER_MAX_AREA_MM2 = 85.0
    /** In a patch that small, a real hole brightened less than this share of what its halo did. */
    private const val HOLE_BRIGHTENING = 0.4
    private const val GRAY_SMOOTHING_MM = 1.5
    /** The black circle's printed edge never lines up perfectly, so a strip along it is ignored. */
    private const val EDGE_MARGIN_MM = 4.8

    fun detectNew(previous: Mat, current: Mat): List<HoleCandidate> = MatPool().use { pool ->
        val before = pool.keep(yellowGreen(previous))
        val after = pool.keep(yellowGreen(current))

        val old = pool.keep(above(before, OLD_HALO_COLOR))
        Imgproc.dilate(old, old, pool.keep(ellipse(2 * OLD_HALO_MARGIN_MM)))
        val fresh = pool.keep(above(after, HALO_COLOR))
        fresh.setTo(Scalar(0.0), old)
        Core.bitwise_and(fresh, pool.keep(searchArea(fresh.size())), fresh)
        // Close first, to fill the pellet hole and gaps between flakes; then drop specks and slivers.
        Imgproc.morphologyEx(fresh, fresh, Imgproc.MORPH_CLOSE, pool.keep(ellipse(GAP_MM)))
        Imgproc.morphologyEx(fresh, fresh, Imgproc.MORPH_OPEN, pool.keep(ellipse(SPECK_MM)))

        val holes = pool.mat()
        Core.subtract(pool.keep(darkSpots(after)), pool.keep(darkSpots(before)), holes)
        val brighter = pool.mat()
        Core.subtract(pool.keep(lightness(current)), pool.keep(lightness(previous)), brighter)

        val labels = pool.mat(); val stats = pool.mat(); val centers = pool.mat()
        val count = Imgproc.connectedComponentsWithStats(fresh, labels, stats, centers)
        (1 until count).mapNotNull { i ->
            val area = stats.get(i, Imgproc.CC_STAT_AREA)[0] / (PX_PER_MM * PX_PER_MM)
            val w = stats.get(i, Imgproc.CC_STAT_WIDTH)[0]; val h = stats.get(i, Imgproc.CC_STAT_HEIGHT)[0]
            if (area !in MIN_AREA_MM2..MAX_AREA_MM2 || maxOf(w, h) / minOf(w, h) > MAX_LENGTH_TO_WIDTH) return@mapNotNull null
            val box = Rect(stats.get(i, Imgproc.CC_STAT_LEFT)[0].toInt(), stats.get(i, Imgproc.CC_STAT_TOP)[0].toInt(), w.toInt(), h.toInt())
            val patch = pool.mat()
            Core.compare(pool.keep(labels.submat(box)), Scalar(i.toDouble()), patch, Core.CMP_EQ)
            val strength = Core.mean(pool.keep(after.submat(box)), patch).`val`[0]
            val hit = HitArea(pool, i, box, labels, old, holes, brighter, after)
            if (area < SURE_AREA_MM2 && !hit.showsDarkSpot()) return@mapNotNull null
            val small = area < SPLATTER_MAX_AREA_MM2
            val center = hit.hole(mustBeDark = small, mostlyHidden = area < SURE_AREA_MM2)
                ?: (if (small) hit.grayMiddle() else null)
                ?: Vec2(centers.get(i, 0)[0], centers.get(i, 1)[0])
            HoleCandidate(Rectifier.pxToMm(center), strength * area)
        }.sortedByDescending { it.score }
    }

    /** Looks for the pellet's mark in and around new halo number [label], whose bounding box is [box]. */
    private class HitArea(pool: MatPool, label: Int, box: Rect, labels: Mat, old: Mat, holes: Mat, brighter: Mat, color: Mat) {
        private val reach = (HOLE_MAX_WIDTH_MM * PX_PER_MM).roundToInt()
        private val left = maxOf(0, box.x - reach)
        private val top = maxOf(0, box.y - reach)
        private val around = Rect(
            left, top, minOf(holes.width(), box.x + box.width + reach) - left, minOf(holes.height(), box.y + box.height + reach) - top,
        )
        // Views into the full images, plus masks for the halo itself, well inside it, and just around it.
        private val holes = pool.keep(holes.submat(around))
        private val old = pool.keep(old.submat(around))
        private val brighter = pool.keep(brighter.submat(around))
        private val color = pool.keep(color.submat(around))
        private val halo = pool.mat()
        private val inside = pool.mat()
        private val beside = pool.mat()
        private val haloBrightening: Double

        init {
            Core.compare(pool.keep(labels.submat(around)), Scalar(label.toDouble()), halo, Core.CMP_EQ)
            Imgproc.morphologyEx(halo, inside, Imgproc.MORPH_CLOSE, pool.keep(ellipse(HOLE_MAX_WIDTH_MM)))
            Imgproc.erode(inside, inside, pool.keep(ellipse(2 * HALO_RIM_MM)))
            Imgproc.dilate(halo, beside, pool.keep(ellipse(2 * HOLE_SEARCH_MM)))
            haloBrightening = Core.mean(this.brighter, halo).`val`[0]
        }

        fun showsDarkSpot() = maxOf(Core.minMaxLoc(holes, inside).maxVal, Core.minMaxLoc(holes, beside).maxVal) >= HOLE_CONTRAST

        /**
         * The middle of a hole, or null. [mustBeDark] rules out the gaps between a splatter's flakes.
         * If an older halo hides most of this one ([mostlyHidden]), the hole can be in that.
         */
        fun hole(mustBeDark: Boolean, mostlyHidden: Boolean): Vec2? = MatPool().use { pool ->
            val dark = pool.mat(); val smooth = pool.mat()
            Imgproc.GaussianBlur(brighter, smooth, Size(), 0.75 * PX_PER_MM)
            Core.compare(smooth, Scalar(HOLE_BRIGHTENING * haloBrightening), dark, Core.CMP_LT)
            fun darkestIn(area: Mat): Vec2? {
                val mask = pool.mat()
                if (mustBeDark) Core.bitwise_and(area, dark, mask) else area.copyTo(mask)
                return peak(holes, mask)?.takeIf { it.second >= HOLE_CONTRAST }?.first
            }
            darkestIn(inside) ?: if (!mostlyHidden) null else {
                val hidden = pool.mat()
                Core.bitwise_and(beside, old, hidden)
                darkestIn(hidden)
            }
        }

        /** Where the halo is bright but has the least color: the pellet's gray smear. */
        fun grayMiddle(): Vec2? = MatPool().use { pool ->
            val haloColor = Core.mean(color, halo).`val`[0]
            if (haloBrightening <= 0 || haloColor <= 0) return null
            val gray = pool.mat()
            Core.addWeighted(brighter, 1 / haloBrightening, color, -1 / haloColor, 0.0, gray)
            // One glint or one very yellow flake shouldn't decide it.
            Core.min(gray, Scalar(1.0), gray)
            Core.max(gray, Scalar(-0.5), gray)
            Imgproc.GaussianBlur(gray, gray, Size(), GRAY_SMOOTHING_MM * PX_PER_MM)
            peak(gray, inside)?.first
        }

        private fun peak(values: Mat, mask: Mat): Pair<Vec2, Double>? {
            if (Core.countNonZero(mask) == 0) return null
            val best = Core.minMaxLoc(values, mask)
            return Vec2(left + best.maxLoc.x, top + best.maxLoc.y) to best.maxVal
        }
    }

    /**
     * How much each pixel belongs to a small dark spot with halo color around it ("black hat": fill in
     * narrow dark places, then see what the filling changed). Smoothed, so the peak is the spot's middle.
     */
    private fun darkSpots(color: Mat): Mat = Mat().also {
        val kernel = ellipse(HOLE_MAX_WIDTH_MM)
        Imgproc.morphologyEx(color, it, Imgproc.MORPH_BLACKHAT, kernel)
        Imgproc.GaussianBlur(it, it, Size(), PX_PER_MM)
        kernel.release()
    }

    /** Inside the black circle, clear of its edge and of the maker's name at the top and bottom. */
    private fun searchArea(size: Size): Mat {
        val target = Targets.SHOOT_N_C_12
        val area = Mat.zeros(size, CvType.CV_8U)
        val c = Rectifier.mmToPx(target.aimPoint)
        val radius = target.zones.last().shape.widthMm / 2 - EDGE_MARGIN_MM
        Imgproc.circle(area, Point(c.x, c.y), (radius * PX_PER_MM).roundToInt(), Scalar(255.0), -1)
        for ((top, bottom) in listOf(0.0 to 19.0, 286.0 to target.heightMm)) {
            val a = Rectifier.mmToPx(Vec2(target.aimPoint.x - 27, top))
            val b = Rectifier.mmToPx(Vec2(target.aimPoint.x + 27, bottom))
            Imgproc.rectangle(area, Point(a.x, a.y), Point(b.x, b.y), Scalar(0.0), -1)
        }
        return area
    }
}
