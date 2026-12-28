package com.shanti.mobile

import java.text.Normalizer

/**
 * Pure-Kotlin state machine for US AltGr-Intl dead-key accent composition.
 *
 * Armed when an AltGr dead key is tapped on English QWERTY; resolves on the
 * next character (via Unicode NFC or an explicit stroke table) or Space
 * (producing the standalone dead symbol).
 */
class DeadKeyComposer {

    private var pendingSymbol: String? = null

    fun isArmed(): Boolean = pendingSymbol != null

    fun pendingSymbol(): String? = pendingSymbol

    fun arm(symbol: String) {
        require(isDeadKey(symbol)) { "Not a dead key symbol: $symbol" }
        pendingSymbol = symbol
    }

    fun cancel() {
        pendingSymbol = null
    }

    /**
     * Resolve the armed dead key against [base], clearing the pending state.
     *
     * - Space yields the standalone dead symbol.
     * - Stroke (`\u0337`) uses an explicit map because Unicode NFC does not
     *   compose stroked Latin letters (`ł`, `ø`, `đ`, `ħ`, `ŧ`).
     * - All other marks compose via [Normalizer.Form.NFC], falling back to
     *   `"$symbol$base"` when [base] does not form a precomposed character.
     */
    fun resolve(base: String): String {
        val symbol = pendingSymbol ?: return base
        pendingSymbol = null
        if (base == " ") return symbol
        val mark = DEAD_KEY_MARKS[symbol] ?: return "$symbol$base"
        if (mark == MARK_STROKE && base.length == 1) {
            return STROKE_MAP[base[0]] ?: "$symbol$base"
        }
        val combined = "$base$mark"
        val normalized = Normalizer.normalize(combined, Normalizer.Form.NFC)
        return if (normalized != combined) normalized else "$symbol$base"
    }

    companion object {
        private const val MARK_STROKE = "\u0337"

        private val DEAD_KEY_MARKS: Map<String, String> = mapOf(
            "`" to "\u0300",
            "~" to "\u0303",
            "´" to "\u0301",
            "¨" to "\u0308",
            "^" to "\u0302",
            "˝" to "\u030B",
            "¯" to "\u0304",
            "¸" to "\u0327",
            "˛" to "\u0328",
            "˘" to "\u0306",
            "°" to "\u030A",
            "˙" to "\u0307",
            "ˇ" to "\u030C",
            "\u031B" to "\u031B",
            "\u0323" to "\u0323",
            "\u0337" to MARK_STROKE,
            "\u0309" to "\u0309",
        )

        private val STROKE_MAP: Map<Char, String> = mapOf(
            'l' to "ł",
            'L' to "Ł",
            'o' to "ø",
            'O' to "Ø",
            'd' to "đ",
            'D' to "Đ",
            'h' to "ħ",
            'H' to "Ħ",
            't' to "ŧ",
            'T' to "Ŧ",
        )

        fun isDeadKey(symbol: String): Boolean = symbol in DEAD_KEY_MARKS
    }
}
