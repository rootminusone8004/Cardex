package com.rootminusone8004.cardex.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QuadTrackerTest {

    private val card = Quad.fromRect(0.2f, 0.2f, 0.8f, 0.7f)
    private fun nudged(d: Float) = Quad.fromRect(0.2f + d, 0.2f, 0.8f + d, 0.7f)

    @Test
    fun steadyCardBecomesReadyAfterTheHoldTime() {
        val t = QuadTracker(stableMillis = 1000)
        t.update(card, 0)
        t.update(nudged(0.002f), 100) // first still frame starts the clock
        assertEquals(0f, t.steadiness(100), 1e-6f)
        t.update(card, 600)
        assertEquals(0.5f, t.steadiness(600), 1e-6f)
        t.update(nudged(0.001f), 1100)
        assertEquals(1f, t.steadiness(1100), 1e-6f)
    }

    @Test
    fun movingTheCardRestartsTheClock() {
        val t = QuadTracker(stableMillis = 1000)
        t.update(card, 0)
        t.update(card, 100)
        t.update(card, 800)
        t.update(nudged(0.04f), 900) // same card, but moved
        assertEquals(0f, t.steadiness(900), 1e-6f)
        assertNotNull(t.quad)
    }

    @Test
    fun aJumpSwitchesToTheNewOutlineAtOnce() {
        val t = QuadTracker()
        t.update(card, 0)
        val other = Quad.fromRect(0.05f, 0.1f, 0.4f, 0.4f)
        t.update(other, 100)
        assertEquals(other, t.quad)
    }

    @Test
    fun shortDropoutsAreBridgedLongOnesClear() {
        val t = QuadTracker(holdFrames = 3)
        t.update(card, 0)
        repeat(3) { t.update(null, 100L + it) }
        assertNotNull(t.quad)
        t.update(null, 200)
        assertNull(t.quad)
    }
}
