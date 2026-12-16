package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import org.opencv.core.Mat
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Measures blur on a straightened Shoot-N-C, in mm on the paper, from the edge of the black circle:
 * how far it takes to go from dark to light. A shaken phone smears one direction more than the
 * others, so the edge is measured all the way around and the worst direction counts.
 */
object EdgeBlur {
    /** Measured: 5.0 for a photo shaken by tapping the shutter; 2.8 or less for 15 usable ones, at every scope zoom. */
    const val TOO_BLURRY_MM = 3.8

    private const val REACH_MM = 8.5
    private const val STEP_MM = 0.25
    private const val MIN_CONTRAST = 40.0
    private const val SECTORS = 4

    /** Null if too little of the edge is clear enough to tell. */
    fun measureMm(straightened: Mat): Double? = MatPool().use { pool ->
        val light = pool.keep(lightness(straightened))
        val target = Targets.SHOOT_N_C_12
        val radius = target.zones.last().shape.widthMm / 2
        val widths = List(SECTORS) { mutableListOf<Double>() }
        for (degrees in 0 until 360 step 3) {
            val angle = Math.toRadians(degrees.toDouble())
            val profile = (0..(2 * REACH_MM / STEP_MM).toInt()).map { i ->
                val r = radius - REACH_MM + i * STEP_MM
                val x = ((target.aimPoint.x + r * cos(angle)) * PX_PER_MM).roundToInt().coerceIn(0, light.width() - 1)
                val y = ((target.aimPoint.y + r * sin(angle)) * PX_PER_MM).roundToInt().coerceIn(0, light.height() - 1)
                light.get(y, x)[0]
            }
            // Opposite sides of the circle smear the same way, so directions repeat every 180 degrees.
            val sector = ((degrees + 90 / SECTORS) % 180) * SECTORS / 180
            edgeWidth(profile)?.let { widths[sector] += it }
        }
        widths.filter { it.size >= 5 }.maxOfOrNull { it.sorted()[it.size / 2] }
    }

    /** The distance from the last clearly dark point to the first clearly light one. */
    private fun edgeWidth(profile: List<Double>): Double? {
        val dark = profile.take(12).average()
        val light = profile.takeLast(12).average()
        if (light - dark < MIN_CONTRAST) return null
        val firstLight = profile.indexOfFirst { it > dark + 0.8 * (light - dark) }
        val lastDark = profile.take(maxOf(firstLight, 0)).indexOfLast { it < dark + 0.2 * (light - dark) }
        return if (lastDark < 0) null else (firstLight - lastDark) * STEP_MM
    }
}
