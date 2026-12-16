package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShootNcTargetTest {
    private val target = Targets.SHOOT_N_C_12
    private fun scoreAt(mmFromCenter: Double) = target.score(target.aimPoint + Vec2(mmFromCenter, 0.0))?.label

    @Test fun scoresByTheAreaTheNumberIsPrintedIn() {
        assertEquals("X", scoreAt(0.0))
        assertEquals("X", scoreAt(35.0))
        assertEquals("10", scoreAt(36.0))
        assertEquals("10", scoreAt(84.0))
        assertEquals("9", scoreAt(86.0))
        assertEquals("9", scoreAt(146.0))
        assertNull(scoreAt(147.0))
    }

    @Test fun idsStillFindTheirTargets() {
        assertEquals(Targets.SHOOT_N_C_12, Targets.byId("shootnc-12"))
        assertEquals(Targets.BC27_12x18, Targets.byId("bc27-12x18"))
    }

    @Test fun tiltReadsTheWayItLooks() {
        val level = listOf(Vec2(0.0, 0.0), Vec2(100.0, 0.0), Vec2(100.0, 100.0), Vec2(0.0, 100.0))
        assertEquals("Level", tiltText(level))
        // The right side is 7 px higher than the left over 100 px: leaning left by about 4 degrees.
        val left = listOf(Vec2(0.0, 7.0), Vec2(100.0, 0.0), Vec2(107.0, 100.0), Vec2(7.0, 107.0))
        assertEquals("Tilted 4° left", tiltText(left))
        val right = listOf(Vec2(7.0, 0.0), Vec2(107.0, 7.0), Vec2(100.0, 107.0), Vec2(0.0, 100.0))
        assertEquals("Tilted 4° right", tiltText(right))
    }
}
