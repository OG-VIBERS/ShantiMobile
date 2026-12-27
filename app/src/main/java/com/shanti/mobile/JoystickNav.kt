package com.shanti.mobile

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/** Cursor navigation direction emitted by the Inverted-T arrow cluster. */
enum class NavDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN,
    UP_LEFT,
    UP_RIGHT,
    DOWN_LEFT,
    DOWN_RIGHT,
}

/** How strongly touch pressure modulates cursor repeat speed. */
enum class PressureSensitivity {
    OFF,
    LOW,
    MEDIUM,
    HIGH,
}

/** Overall cursor repeat speed curve for joystick dragging. */
enum class SpeedCurve {
    GENTLE,
    BALANCED,
    FAST,
}

/** User-configurable cursor joystick behavior. */
data class JoystickConfig(
    val diagonal: Boolean = true,
    val pressureSensitivity: PressureSensitivity = PressureSensitivity.MEDIUM,
    val deadzoneDp: Float = 10f,
    val speedCurve: SpeedCurve = SpeedCurve.BALANCED,
)

/** Active joystick drag output: direction and repeat interval in milliseconds. */
data class JoystickSample(
    val direction: NavDirection,
    val delayMs: Long,
)

/**
 * Pure geometry helpers for the Inverted-T tap / swipe / joystick cluster.
 *
 * Kept free of Android View classes so it can be unit-tested on the host JVM.
 */
object JoystickNav {

    const val DEADZONE_DP = 10f
    const val MEDIUM_DP = 20f
    const val FAST_DP = 36f

    const val DELAY_SLOW_MS = 260L
    const val DELAY_MEDIUM_MS = 130L
    const val DELAY_FAST_MS = 65L
    const val DELAY_VERTICAL_MS = 220L
    const val MIN_DELAY_MS = 25L

    /**
     * Evaluate a drag delta from pointer-down.
     *
     * Returns `null` inside [JoystickConfig.deadzoneDp]. Horizontal drags scale
     * repeat speed by pull distance; vertical drags move line-by-line at a
     * controlled pace; diagonal drags (when [JoystickConfig.diagonal] is true)
     * interpolate between horizontal and vertical paces. All active drags are
     * modulated by [pressure] and [JoystickConfig.speedCurve].
     */
    fun evaluateDrag(
        dxPx: Float,
        dyPx: Float,
        density: Float,
        pressure: Float = 0.5f,
        config: JoystickConfig = JoystickConfig(),
    ): JoystickSample? {
        val safeDensity = if (density > 0f) density else 1f
        val distDp = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat() / safeDensity
        if (distDp < config.deadzoneDp.coerceAtLeast(0f)) return null

        val dir = resolveDirection(dxPx, dyPx, config.diagonal)
        val horizBase = when {
            distDp > FAST_DP -> DELAY_FAST_MS
            distDp > MEDIUM_DP -> DELAY_MEDIUM_MS
            else -> DELAY_SLOW_MS
        }
        val baseDelay = when (dir) {
            NavDirection.LEFT, NavDirection.RIGHT -> horizBase
            NavDirection.UP, NavDirection.DOWN -> DELAY_VERTICAL_MS
            NavDirection.UP_LEFT,
            NavDirection.UP_RIGHT,
            NavDirection.DOWN_LEFT,
            NavDirection.DOWN_RIGHT,
            -> (horizBase + DELAY_VERTICAL_MS) / 2L
        }

        val curveFactor = when (config.speedCurve) {
            SpeedCurve.GENTLE -> 1.35f
            SpeedCurve.BALANCED -> 1.0f
            SpeedCurve.FAST -> 0.7f
        }
        val pressureFactor = pressureScale(pressure, config.pressureSensitivity)
        val delay = (baseDelay.toFloat() * curveFactor * pressureFactor)
            .roundToLong()
            .coerceAtLeast(MIN_DELAY_MS)

        return JoystickSample(dir, delay)
    }

    private fun resolveDirection(dxPx: Float, dyPx: Float, diagonal: Boolean): NavDirection {
        if (!diagonal) {
            return if (abs(dxPx) >= abs(dyPx)) {
                if (dxPx < 0f) NavDirection.LEFT else NavDirection.RIGHT
            } else {
                if (dyPx < 0f) NavDirection.UP else NavDirection.DOWN
            }
        }
        val angleDeg = Math.toDegrees(atan2(dyPx.toDouble(), dxPx.toDouble()))
        val sector = (((angleDeg + 360.0 + 22.5) % 360.0) / 45.0).toInt() % 8
        return when (sector) {
            0 -> NavDirection.RIGHT
            1 -> NavDirection.DOWN_RIGHT
            2 -> NavDirection.DOWN
            3 -> NavDirection.DOWN_LEFT
            4 -> NavDirection.LEFT
            5 -> NavDirection.UP_LEFT
            6 -> NavDirection.UP
            else -> NavDirection.UP_RIGHT
        }
    }

    private fun pressureScale(pressure: Float, sensitivity: PressureSensitivity): Float {
        if (sensitivity == PressureSensitivity.OFF) return 1.0f
        val gain = when (sensitivity) {
            PressureSensitivity.OFF -> 0f
            PressureSensitivity.LOW -> 0.3f
            PressureSensitivity.MEDIUM -> 0.6f
            PressureSensitivity.HIGH -> 0.9f
        }
        val clamped = pressure.coerceIn(0f, 1f)
        return (1f - (clamped - 0.5f) * gain).coerceIn(0.4f, 1.5f)
    }

    /**
     * Map a normalized tap coordinate inside the Inverted-T cluster
     * (`relX`, `relY` in `0f..1f`) to its directional zone.
     */
    fun tapZone(relX: Float, relY: Float): NavDirection = when {
        relX < 0.34f -> NavDirection.LEFT
        relX > 0.66f -> NavDirection.RIGHT
        relY < 0.5f -> NavDirection.UP
        else -> NavDirection.DOWN
    }

    /** Clamp a raw drag offset to a circular puck radius for HUD rendering. */
    fun clampedPuckOffset(dxPx: Float, dyPx: Float, maxRadiusPx: Float): Pair<Float, Float> {
        val dist = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat()
        if (dist <= maxRadiusPx || dist == 0f) return dxPx to dyPx
        val angle = atan2(dyPx.toDouble(), dxPx.toDouble())
        val r = min(dist, maxRadiusPx).toDouble()
        return (cos(angle) * r).toFloat() to (sin(angle) * r).toFloat()
    }
}
