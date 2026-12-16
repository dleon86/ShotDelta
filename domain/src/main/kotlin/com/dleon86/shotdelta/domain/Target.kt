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

/** What a sheet looks like, which decides how the camera finds it and what a hit looks like on it. */
enum class TargetLook {
    /** Blue print on pale paper. Hits are small dark holes. */
    BLUE_SILHOUETTE,

    /** Black with a yellow-green border. Hits flake the black off and leave a bright halo. */
    SHOOT_N_C,
}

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
    val look: TargetLook = TargetLook.BLUE_SILHOUETTE,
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

    private val shootNcCenter = Vec2(152.4, 152.4)

    // Measured from four photos of a new, flat sheet (2026-12-15), which agree to about 2 mm. The
    // sheet prints "9" outside the outer ring and "10" between the rings.
    val SHOOT_N_C_12 = TargetGeometry(
        id = "shootnc-12",
        name = "Shoot-N-C bull's-eye (12 in)",
        widthMm = 304.8,
        heightMm = 304.8,
        aimPoint = shootNcCenter,
        zones = listOf(
            ScoringZone("X", 10, circle(shootNcCenter, 70.7)),
            ScoringZone("10", 10, circle(shootNcCenter, 169.7)),
            ScoringZone("9", 9, circle(shootNcCenter, 292.5)),
        ),
        look = TargetLook.SHOOT_N_C,
    )

    /** A stadium as wide as it is tall is a circle. */
    private fun circle(center: Vec2, diameterMm: Double) = Stadium(center, diameterMm, diameterMm)

    val all = listOf(BC27_12x18, SHOOT_N_C_12)

    fun byId(id: String): TargetGeometry = all.first { it.id == id }
}
