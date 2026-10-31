package com.dleon86.shotdelta.domain

import kotlin.math.abs

/**
 * A vertical stadium: a rectangle whose top and bottom ends are semicircles of radius width/2.
 * Matches the rounded ring shapes printed on silhouette targets like the BC-27.
 */
data class Stadium(val center: Vec2, val widthMm: Double, val heightMm: Double) {
    fun contains(p: Vec2): Boolean {
        val r = widthMm / 2
        val halfStraight = maxOf(0.0, heightMm / 2 - r)
        val dx = p.x - center.x
        // Distance from the point to the stadium's vertical center segment.
        val dy = maxOf(0.0, abs(p.y - center.y) - halfStraight)
        return dx * dx + dy * dy <= r * r
    }
}

data class ScoringZone(val label: String, val score: Int, val shape: Stadium)

/**
 * A printed target, described as data. Coordinates are mm from the paper's top-left corner,
 * +x right, +y down. [zones] are ordered innermost first.
 */
data class TargetGeometry(
    val id: String,
    val name: String,
    val widthMm: Double,
    val heightMm: Double,
    val aimPoint: Vec2,
    val zones: List<ScoringZone>,
) {
    fun score(p: Vec2): ScoringZone? = zones.firstOrNull { it.shape.contains(p) }
}

object Targets {
    private val bc27Center = Vec2(153.0, 295.5)

    // Ring sizes measured (to about ±1 mm) from the straightened first photo in shots/001,
    // assuming the sheet is exactly 12 × 18 in. Each ring's outer edge is a vertical stadium.
    val BC27_12x18 = TargetGeometry(
        id = "bc27-12x18",
        name = "BC-27 silhouette (12×18 in)",
        widthMm = 304.8,
        heightMm = 457.2,
        aimPoint = bc27Center,
        zones = listOf(
            ScoringZone("X", 10, Stadium(bc27Center, 28.5, 42.0)),
            ScoringZone("10", 10, Stadium(bc27Center, 50.0, 79.0)),
            ScoringZone("9", 9, Stadium(bc27Center, 103.5, 160.0)),
            ScoringZone("8", 8, Stadium(bc27Center, 156.0, 240.0)),
            ScoringZone("7", 7, Stadium(bc27Center, 208.0, 317.0)),
        ),
    )

    val all = listOf(BC27_12x18)

    fun byId(id: String): TargetGeometry = all.first { it.id == id }
}
