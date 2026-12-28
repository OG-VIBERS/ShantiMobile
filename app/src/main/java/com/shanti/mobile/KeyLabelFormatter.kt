package com.shanti.mobile

/**
 * Formats invisible or non-printing Unicode key characters into readable
 * keycap tokens while leaving committed output strings untouched.
 */
object KeyLabelFormatter {

    private const val TOKEN_ZWJ = "ZWJ"
    private const val TOKEN_ZWNJ = "ZWNJ"
    private const val TOKEN_NBSP = "NBSP"

    private const val BANGLA_REPH = "\u09B0\u09CD"
    private const val BANGLA_REPH_DISPLAY = "\u09B0\u09CD\u25CC"
    private const val BANGLA_JA_PHALA = "\u09CD\u09AF"
    private const val BANGLA_JA_PHALA_DISPLAY = "\u25CC\u09CD\u09AF"
    private const val BANGLA_RA_PHALA = "\u09CD\u09B0"
    private const val BANGLA_RA_PHALA_DISPLAY = "\u25CC\u09CD\u09B0"

    private const val COMBINING_HORN_DISPLAY = "\u25CC\u031B"
    private const val COMBINING_BELOWDOT_DISPLAY = "\u25CC\u0323"
    private const val COMBINING_STROKE_DISPLAY = "\u25CC\u0337"
    private const val COMBINING_HOOK_DISPLAY = "\u25CC\u0309"

    fun displayLabel(raw: String): String = when (raw) {
        "\u200D" -> TOKEN_ZWJ
        "\u200C" -> TOKEN_ZWNJ
        "\u00A0" -> TOKEN_NBSP
        BANGLA_REPH -> BANGLA_REPH_DISPLAY
        BANGLA_JA_PHALA -> BANGLA_JA_PHALA_DISPLAY
        BANGLA_RA_PHALA -> BANGLA_RA_PHALA_DISPLAY
        "\u031B" -> COMBINING_HORN_DISPLAY
        "\u0323" -> COMBINING_BELOWDOT_DISPLAY
        "\u0337" -> COMBINING_STROKE_DISPLAY
        "\u0309" -> COMBINING_HOOK_DISPLAY
        else -> raw
    }

    fun isSpecialToken(label: String): Boolean =
        label == TOKEN_ZWJ || label == TOKEN_ZWNJ || label == TOKEN_NBSP
}
