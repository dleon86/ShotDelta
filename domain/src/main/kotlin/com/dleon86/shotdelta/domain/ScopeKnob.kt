package com.dleon86.shotdelta.domain

/**
 * Scope turret math. A knob's position is an absolute click count that runs the same way as the
 * numbers printed on the dial: the dial shows that count modulo the clicks per turn, so the same
 * number repeats every turn. Whether that's clockwise or counter-clockwise depends on the scope
 * (see [applyTurn]).
 */
object ScopeKnob {
    fun dialReading(clicks: Int, clicksPerTurn: Int = 10): Int = Math.floorMod(clicks, clicksPerTurn)

    /**
     * The click count nearest to [clicks] whose dial reads [reading]. Used when the scope doesn't
     * show what the app expects: we assume the user is off by less than half a turn.
     * A tie (exactly half a turn away) resolves to the higher count.
     */
    fun correctToReading(clicks: Int, reading: Int, clicksPerTurn: Int = 10): Int {
        val diff = Math.floorMod(reading - clicks, clicksPerTurn) // 0 until clicksPerTurn, moving up
        val up = clicks + diff
        val down = up - clicksPerTurn
        return if (up - clicks <= clicks - down) up else down
    }

    fun relative(clicks: Int, reference: Int): Int = clicks - reference
}

enum class Turn { CW, CCW }

/** The click count after turning [count] clicks. [numbersUpClockwise] is false for scopes whose dial numbers rise counter-clockwise. */
fun applyTurn(clicks: Int, turn: Turn, count: Int, numbersUpClockwise: Boolean = true): Int {
    val up = (turn == Turn.CW) == numbersUpClockwise
    return if (up) clicks + count else clicks - count
}
