package com.shanti.mobile

/**
 * Formats invisible or non-printing Unicode key characters into readable
 * keycap tokens while leaving committed output strings untouched.
 */
object KeyLabelFormatter {

    private const val TOKEN_ZWJ = "ZWJ"
    private const val TOKEN_ZWNJ = "ZWNJ"
    private const val TOKEN_NBSP = "NBSP"

    fun displayLabel(raw: String): String = when (raw) {
        "\u200D" -> TOKEN_ZWJ
        "\u200C" -> TOKEN_ZWNJ
        "\u00A0" -> TOKEN_NBSP
        else -> raw
    }

    fun isSpecialToken(label: String): Boolean =
        label == TOKEN_ZWJ || label == TOKEN_ZWNJ || label == TOKEN_NBSP
}
