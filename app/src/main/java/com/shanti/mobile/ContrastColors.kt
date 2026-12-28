package com.shanti.mobile

import androidx.core.graphics.ColorUtils

/**
 * Ensures Material You foreground text and icon colors maintain at least
 * WCAG AA 4.5:1 contrast against their key, chip, or button fill color.
 */
object ContrastColors {

    private const val MIN_CONTRAST_RATIO = 4.5
    private const val LIGHT_FALLBACK = 0xFFFFFFFF.toInt()
    private const val DARK_FALLBACK = 0xFF1D1B20.toInt()

    fun ensureContrast(foreground: Int, background: Int): Int {
        val opaqueBg = background or (0xFF shl 24)
        val opaqueFg = ColorUtils.compositeColors(foreground, opaqueBg)
        if (ColorUtils.calculateContrast(opaqueFg, opaqueBg) >= MIN_CONTRAST_RATIO) {
            return foreground
        }
        val lightContrast = ColorUtils.calculateContrast(LIGHT_FALLBACK, opaqueBg)
        val darkContrast = ColorUtils.calculateContrast(DARK_FALLBACK, opaqueBg)
        return if (lightContrast >= darkContrast) LIGHT_FALLBACK else DARK_FALLBACK
    }
}
