package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import kotlin.math.abs
import kotlin.math.acos

/** Four corners of the target sheet in image pixels: top-left, top-right, bottom-right, bottom-left. */
data class Quad(val tl: Vec2, val tr: Vec2, val br: Vec2, val bl: Vec2) {
    fun corners(): List<Vec2> = listOf(tl, tr, br, bl)

    fun scaled(f: Double) = Quad(tl * f, tr * f, br * f, bl * f)

    /** Shoelace formula. */
    fun areaPx(): Double {
        val c = corners()
        var sum = 0.0
        for (i in 0 until 4) {
            val a = c[i]; val b = c[(i + 1) % 4]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2
    }

    /** Interior angle at each corner, in degrees, in [corners] order. */
    fun cornerAnglesDeg(): List<Double> {
        val c = corners()
        return (0 until 4).map { i ->
            val prev = c[(i + 3) % 4] - c[i]
            val next = c[(i + 1) % 4] - c[i]
            val cos = (prev.x * next.x + prev.y * next.y) / (prev.length() * next.length())
            Math.toDegrees(acos(cos.coerceIn(-1.0, 1.0)))
        }
    }

    companion object {
        /** Picks the four extreme points of an upright-ish sheet from any set of outline points. */
        fun fromOutline(points: List<Vec2>): Quad = Quad(
            tl = points.minBy { it.x + it.y },
            tr = points.maxBy { it.x - it.y },
            br = points.maxBy { it.x + it.y },
            bl = points.maxBy { it.y - it.x },
        )

        fun fromCorners(c: List<Vec2>): Quad = Quad(c[0], c[1], c[2], c[3])
    }
}
