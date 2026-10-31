package com.dleon86.shotdelta.domain

import java.util.Locale
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The app stores every length in millimeters and every distance in meters.
 * [UnitSystem] only changes how values are shown and typed in.
 */
enum class UnitSystem { IMPERIAL, METRIC }

/** A point or offset on a target, in millimeters unless stated otherwise. */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(f: Double) = Vec2(x * f, y * f)
    fun length(): Double = hypot(x, y)
}

const val MM_PER_INCH = 25.4
const val METERS_PER_YARD = 0.9144

fun formatLength(mm: Double, system: UnitSystem): String = when (system) {
    UnitSystem.IMPERIAL -> String.format(Locale.US, "%.2f in", mm / MM_PER_INCH)
    UnitSystem.METRIC -> String.format(Locale.US, "%.1f mm", mm)
}

fun formatDistance(meters: Double, system: UnitSystem): String = when (system) {
    UnitSystem.IMPERIAL -> "${(meters / METERS_PER_YARD).roundToInt()} yd"
    UnitSystem.METRIC -> String.format(Locale.US, "%.1f m", meters)
}

/** The distance as a number in the chosen unit, for pre-filling a text field. */
fun distanceInUnit(meters: Double, system: UnitSystem): Double = when (system) {
    UnitSystem.IMPERIAL -> meters / METERS_PER_YARD
    UnitSystem.METRIC -> meters
}

/** The distance as text for an editable field: "19" or "17.4", never "19.0". */
fun distanceFieldText(meters: Double, system: UnitSystem): String {
    val tenths = (distanceInUnit(meters, system) * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/** Parses a distance typed in yards (imperial) or meters (metric). Returns meters, or null if invalid. */
fun parseDistance(text: String, system: UnitSystem): Double? {
    val value = text.trim().toDoubleOrNull() ?: return null
    if (value <= 0.0) return null
    return when (system) {
        UnitSystem.IMPERIAL -> value * METERS_PER_YARD
        UnitSystem.METRIC -> value
    }
}

/** Angle subtended by [sizeMm] at [distanceM], in minutes of angle. */
fun moa(sizeMm: Double, distanceM: Double): Double = Math.toDegrees(atan(sizeMm / 1000.0 / distanceM)) * 60.0

/** Angle subtended by [sizeMm] at [distanceM], in milliradians. */
fun mil(sizeMm: Double, distanceM: Double): Double = atan(sizeMm / 1000.0 / distanceM) * 1000.0
