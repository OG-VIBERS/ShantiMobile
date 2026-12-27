package com.shanti.mobile

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Cursor navigation direction emitted by the Inverted-T arrow cluster. */
enum class NavDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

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

    /**
     * Evaluate a drag delta from pointer-down.
     *
     * Returns `null` inside the deadzone (`< 10dp`). Horizontal drags scale
     * repeat speed by pull distance; vertical drags move line-by-line at a
     * controlled pace.
     */
    fun evaluateDrag(dxPx: Float, dyPx: Float, density: Float): JoystickSample? {
        val safeDensity = if (density > 0f) density else 1f
        val distDp = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat() / safeDensity
        if (distDp < DEADZONE_DP) return null

        return if (abs(dxPx) >= abs(dyPx)) {
            val dir = if (dxPx < 0f) NavDirection.LEFT else NavDirection.RIGHT
            val delay = when {
                distDp > FAST_DP -> DELAY_FAST_MS
                distDp > MEDIUM_DP -> DELAY_MEDIUM_MS
                else -> DELAY_SLOW_MS
            }
            JoystickSample(dir, delay)
        } else {
            val dir = if (dyPx < 0f) NavDirection.UP else NavDirection.DOWN
            JoystickSample(dir, DELAY_VERTICAL_MS)
        }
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
