package com.dleon86.shotdelta.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoCaptureTest {
    private val good = listOf(Vec2(300.0, 200.0), Vec2(700.0, 200.0), Vec2(700.0, 800.0), Vec2(300.0, 800.0))
    private fun controller() = AutoCaptureController(targetAspect = 1.5)

    @Test fun noCornersMeansNoPaper() {
        assertEquals(CaptureState.NoPaper, controller().onFrame(null, 1000, 1000, 0))
    }

    @Test fun tooSmallSaysMoveCloser() {
        val small = listOf(Vec2(450.0, 400.0), Vec2(550.0, 400.0), Vec2(550.0, 550.0), Vec2(450.0, 550.0))
        assertEquals(CaptureState.Hint("Move closer"), controller().onFrame(small, 1000, 1000, 0))
    }

    @Test fun tooBigSaysStepBack() {
        val big = listOf(Vec2(20.0, 0.0), Vec2(980.0, 0.0), Vec2(980.0, 1000.0), Vec2(20.0, 1000.0))
        assertEquals(CaptureState.Hint("Step back"), controller().onFrame(big, 1000, 1000, 0))
    }

    @Test fun skewSaysHoldFlatter() {
        val skewed = listOf(Vec2(250.0, 200.0), Vec2(750.0, 260.0), Vec2(700.0, 800.0), Vec2(300.0, 800.0))
        assertEquals(CaptureState.Hint("Hold flatter"), controller().onFrame(skewed, 1000, 1000, 0))
    }

    @Test fun wrongAspectSaysFitWholeTarget() {
        val square = listOf(Vec2(250.0, 250.0), Vec2(750.0, 250.0), Vec2(750.0, 750.0), Vec2(250.0, 750.0))
        assertEquals(CaptureState.Hint("Fit the whole target in view"), controller().onFrame(square, 1000, 1000, 0))
    }

    @Test fun steadyFor800msFiresOnce() {
        val c = controller()
        assertEquals(CaptureState.Steady(0f), c.onFrame(good, 1000, 1000, 0))
        assertEquals(CaptureState.Steady(0.5f), c.onFrame(good, 1000, 1000, 400))
        assertEquals(CaptureState.Fire, c.onFrame(good, 1000, 1000, 800))
        assertEquals(CaptureState.NoPaper, c.onFrame(good, 1000, 1000, 900))
        c.reset()
        assertEquals(CaptureState.Steady(0f), c.onFrame(good, 1000, 1000, 1000))
    }

    @Test fun movementResetsProgress() {
        val c = controller()
        c.onFrame(good, 1000, 1000, 0)
        c.onFrame(good, 1000, 1000, 400)
        val moved = good.map { it + Vec2(40.0, 0.0) } // 40 px > 1.5% of the 1414 px diagonal
        assertEquals(CaptureState.Steady(0f), c.onFrame(moved, 1000, 1000, 500))
    }
}
