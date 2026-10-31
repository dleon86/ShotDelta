package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ScopeKnobTest {
    @Test fun dialWrapsIncludingNegatives() {
        assertEquals(3, ScopeKnob.dialReading(23))
        assertEquals(7, ScopeKnob.dialReading(-3))
        assertEquals(0, ScopeKnob.dialReading(-10))
    }

    @Test fun correctsToNearestMatchingReading() {
        assertEquals(21, ScopeKnob.correctToReading(23, 1))
        assertEquals(28, ScopeKnob.correctToReading(23, 8)) // tie (18 vs 28) prefers the higher count
        assertEquals(23, ScopeKnob.correctToReading(23, 3))
        assertEquals(-1, ScopeKnob.correctToReading(2, 9))
    }

    @Test fun turnsAndRelative() {
        assertEquals(26, applyTurn(23, Turn.CW, 3))
        assertEquals(20, applyTurn(23, Turn.CCW, 3))
        assertEquals(-4, ScopeKnob.relative(19, 23))
    }

    // Some scopes print their numbers counter-clockwise: there, turning clockwise counts down.
    @Test fun turnsFollowTheDialsNumberingDirection() {
        assertEquals(20, applyTurn(23, Turn.CW, 3, numbersUpClockwise = false))
        assertEquals(26, applyTurn(23, Turn.CCW, 3, numbersUpClockwise = false))
    }
}
