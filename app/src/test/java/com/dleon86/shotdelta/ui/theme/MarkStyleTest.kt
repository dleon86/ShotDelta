package com.dleon86.shotdelta.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Checks group colors the way a color-blind shooter would see them, by simulating each kind of color
 * blindness (Machado et al. 2009, full severity) and measuring how far apart each pair ends up.
 */
class MarkStyleTest {
    private val protan = listOf(0.152286, 1.052583, -0.204868, 0.114503, 0.786281, 0.099216, -0.003882, -0.048116, 1.051998)
    private val deutan = listOf(0.367322, 0.860646, -0.227968, 0.280085, 0.672501, 0.047413, -0.011820, 0.042940, 0.968881)
    private val tritan = listOf(1.255528, -0.076749, -0.178779, -0.078411, 0.930809, 0.147602, 0.004733, 0.691367, 0.303900)

    private fun linear(c: Float): Double = if (c <= 0.04045f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    /** CIE Lab of [c] as seen through [m], a matrix applied in linear RGB. */
    private fun seen(c: Color, m: List<Double>): List<Double> {
        val (r, g, b) = listOf(linear(c.red), linear(c.green), linear(c.blue))
        val sr = (m[0] * r + m[1] * g + m[2] * b).coerceIn(0.0, 1.0)
        val sg = (m[3] * r + m[4] * g + m[5] * b).coerceIn(0.0, 1.0)
        val sb = (m[6] * r + m[7] * g + m[8] * b).coerceIn(0.0, 1.0)
        fun f(t: Double) = if (t > 0.008856) t.pow(1.0 / 3) else 7.787 * t + 16.0 / 116
        val x = f((0.4124 * sr + 0.3576 * sg + 0.1805 * sb) / 0.95047)
        val y = f(0.2126 * sr + 0.7152 * sg + 0.0722 * sb)
        val z = f((0.0193 * sr + 0.1192 * sg + 0.9505 * sb) / 1.08883)
        return listOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
    }

    private fun closestPair(colors: List<Color>, m: List<Double>): Double {
        var min = Double.MAX_VALUE
        for (i in colors.indices) for (j in i + 1 until colors.size) {
            val a = seen(colors[i], m); val b = seen(colors[j], m)
            min = minOf(min, sqrt(a.zip(b).sumOf { (p, q) -> (p - q) * (p - q) }))
        }
        return min
    }

    private val kinds = mapOf("protan" to protan, "deutan" to deutan, "tritan" to tritan)

    @Test fun colorblindColorsStayApartForEveryKindOfColorBlindness() {
        val distances = kinds.mapValues { (_, m) -> closestPair(ColorblindMarks.groupColors, m) }
        println("Closest color-blind palette pair: $distances")
        assertTrue("$distances", distances.values.all { it >= MIN_DISTANCE })
    }

    @Test fun standardColorsWouldNotHaveBeenEnough() {
        val distances = kinds.mapValues { (_, m) -> closestPair(StandardMarks.groupColors, m) }
        println("Closest standard palette pair: $distances")
        assertTrue("$distances", distances.values.any { it < MIN_DISTANCE })
    }

    private companion object {
        const val MIN_DISTANCE = 15.0 // Lab distance; 15+ is plainly different side by side
    }
}
