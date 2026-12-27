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
    fun customDeadzoneIsRespected() {
        val strict = JoystickConfig(deadzoneDp = 18f)
        assertNull(JoystickNav.evaluateDrag(15f, 0f, density = 1f, config = strict))
        assertEquals(
            NavDirection.RIGHT,
            JoystickNav.evaluateDrag(20f, 0f, density = 1f, config = strict)!!.direction,
        )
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
    fun eightWayDiagonalSectorsResolveWhenEnabled() {
        assertEquals(NavDirection.UP_RIGHT, JoystickNav.evaluateDrag(20f, -20f, density = 1f)!!.direction)
        assertEquals(NavDirection.UP_LEFT, JoystickNav.evaluateDrag(-20f, -20f, density = 1f)!!.direction)
        assertEquals(NavDirection.DOWN_RIGHT, JoystickNav.evaluateDrag(20f, 20f, density = 1f)!!.direction)
        assertEquals(NavDirection.DOWN_LEFT, JoystickNav.evaluateDrag(-20f, 20f, density = 1f)!!.direction)

        // Within +/-22.5 deg of cardinal axes stays cardinal
        assertEquals(NavDirection.RIGHT, JoystickNav.evaluateDrag(30f, 5f, density = 1f)!!.direction)
        assertEquals(NavDirection.UP, JoystickNav.evaluateDrag(-5f, -30f, density = 1f)!!.direction)

        // Diagonal disabled snaps to 4-way cardinals
        val cardinalOnly = JoystickConfig(diagonal = false)
        assertEquals(
            NavDirection.RIGHT,
            JoystickNav.evaluateDrag(25f, -20f, density = 1f, config = cardinalOnly)!!.direction,
        )
        assertEquals(
            NavDirection.UP,
            JoystickNav.evaluateDrag(20f, -25f, density = 1f, config = cardinalOnly)!!.direction,
        )
    }

    @Test
    fun pressureScalingModulatesRepeatDelay() {
        val lowP = JoystickNav.evaluateDrag(25f, 0f, density = 1f, pressure = 0.1f)!!
        val midP = JoystickNav.evaluateDrag(25f, 0f, density = 1f, pressure = 0.5f)!!
        val highP = JoystickNav.evaluateDrag(25f, 0f, density = 1f, pressure = 0.95f)!!
        assertTrue(lowP.delayMs > midP.delayMs)
        assertTrue(highP.delayMs < midP.delayMs)

        val highSens = JoystickNav.evaluateDrag(
            25f,
            0f,
            density = 1f,
            pressure = 0.95f,
            config = JoystickConfig(pressureSensitivity = PressureSensitivity.HIGH),
        )!!
        val lowSens = JoystickNav.evaluateDrag(
            25f,
            0f,
            density = 1f,
            pressure = 0.95f,
            config = JoystickConfig(pressureSensitivity = PressureSensitivity.LOW),
        )!!
        val offSens = JoystickNav.evaluateDrag(
            25f,
            0f,
            density = 1f,
            pressure = 0.95f,
            config = JoystickConfig(pressureSensitivity = PressureSensitivity.OFF),
        )!!
        assertTrue(highSens.delayMs < lowSens.delayMs)
        assertEquals(JoystickNav.DELAY_MEDIUM_MS, offSens.delayMs)
    }

    @Test
    fun speedCurveOrdersRepeatDelay() {
        val gentle = JoystickNav.evaluateDrag(
            25f,
            0f,
            density = 1f,
            config = JoystickConfig(speedCurve = SpeedCurve.GENTLE),
        )!!
        val balanced = JoystickNav.evaluateDrag(
            25f,
            0f,
            density = 1f,
            config = JoystickConfig(speedCurve = SpeedCurve.BALANCED),
        )!!
        val fast = JoystickNav.evaluateDrag(
            25f,
            0f,
            density = 1f,
            config = JoystickConfig(speedCurve = SpeedCurve.FAST),
        )!!
        assertTrue(fast.delayMs < balanced.delayMs)
        assertTrue(balanced.delayMs < gentle.delayMs)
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
