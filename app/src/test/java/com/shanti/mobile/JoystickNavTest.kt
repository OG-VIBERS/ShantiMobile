package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class JoystickNavTest {

    @Test
    fun deadzoneReturnsNull() {
        assertNull(JoystickNav.evaluateDrag(0f, 0f, density = 1f))
        assertNull(JoystickNav.evaluateDrag(9f, 0f, density = 1f))
        assertNull(JoystickNav.evaluateDrag(0f, -9f, density = 1f))
    }

    @Test
    fun horizontalDragScalesSpeed() {
        val slow = JoystickNav.evaluateDrag(12f, 0f, density = 1f)!!
        assertEquals(NavDirection.RIGHT, slow.direction)
        assertEquals(JoystickNav.DELAY_SLOW_MS, slow.delayMs)

        val med = JoystickNav.evaluateDrag(-25f, 2f, density = 1f)!!
        assertEquals(NavDirection.LEFT, med.direction)
        assertEquals(JoystickNav.DELAY_MEDIUM_MS, med.delayMs)

        val fast = JoystickNav.evaluateDrag(45f, 0f, density = 1f)!!
        assertEquals(NavDirection.RIGHT, fast.direction)
        assertEquals(JoystickNav.DELAY_FAST_MS, fast.delayMs)
    }

    @Test
    fun verticalDragUsesControlledPace() {
        val up = JoystickNav.evaluateDrag(2f, -30f, density = 1f)!!
        assertEquals(NavDirection.UP, up.direction)
        assertEquals(JoystickNav.DELAY_VERTICAL_MS, up.delayMs)

        val down = JoystickNav.evaluateDrag(0f, 15f, density = 1f)!!
        assertEquals(NavDirection.DOWN, down.direction)
        assertEquals(JoystickNav.DELAY_VERTICAL_MS, down.delayMs)
    }

    @Test
    fun tapZoneMapsToInvertedTRegions() {
        assertEquals(NavDirection.LEFT, JoystickNav.tapZone(0.15f, 0.5f))
        assertEquals(NavDirection.RIGHT, JoystickNav.tapZone(0.85f, 0.5f))
        assertEquals(NavDirection.UP, JoystickNav.tapZone(0.5f, 0.25f))
        assertEquals(NavDirection.DOWN, JoystickNav.tapZone(0.5f, 0.75f))
    }

    @Test
    fun clampedPuckOffsetRespectsRadius() {
        val (x, y) = JoystickNav.clampedPuckOffset(100f, 0f, 22f)
        assertEquals(22f, x, 0.01f)
        assertEquals(0f, y, 0.01f)

        val (dx, dy) = JoystickNav.clampedPuckOffset(30f, 40f, 20f)
        assertTrue(hypot(dx.toDouble(), dy.toDouble()) <= 20.01)
    }
}
