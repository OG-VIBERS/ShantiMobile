package com.shanti.mobile

import android.view.KeyEvent

/**
 * Maps Android key codes to the bare key names used by Shanti desktop layout
 * JSON files (`Key_<name>_<Normal|AltGr>`).
 *
 * Shift is expressed by letter case in the layout files, so letters return
 * uppercase names when [shifted] is true.
 */
object AndroidKeyNames {

    private val letters: Map<Int, String> = mapOf(
        KeyEvent.KEYCODE_A to "a",
        KeyEvent.KEYCODE_B to "b",
        KeyEvent.KEYCODE_C to "c",
        KeyEvent.KEYCODE_D to "d",
        KeyEvent.KEYCODE_E to "e",
        KeyEvent.KEYCODE_F to "f",
        KeyEvent.KEYCODE_G to "g",
        KeyEvent.KEYCODE_H to "h",
        KeyEvent.KEYCODE_I to "i",
        KeyEvent.KEYCODE_J to "j",
        KeyEvent.KEYCODE_K to "k",
        KeyEvent.KEYCODE_L to "l",
        KeyEvent.KEYCODE_M to "m",
        KeyEvent.KEYCODE_N to "n",
        KeyEvent.KEYCODE_O to "o",
        KeyEvent.KEYCODE_P to "p",
        KeyEvent.KEYCODE_Q to "q",
        KeyEvent.KEYCODE_R to "r",
        KeyEvent.KEYCODE_S to "s",
        KeyEvent.KEYCODE_T to "t",
        KeyEvent.KEYCODE_U to "u",
        KeyEvent.KEYCODE_V to "v",
        KeyEvent.KEYCODE_W to "w",
        KeyEvent.KEYCODE_X to "x",
        KeyEvent.KEYCODE_Y to "y",
        KeyEvent.KEYCODE_Z to "z",
    )

    private val named: Map<Int, String> = mapOf(
        KeyEvent.KEYCODE_0 to "0",
        KeyEvent.KEYCODE_1 to "1",
        KeyEvent.KEYCODE_2 to "2",
        KeyEvent.KEYCODE_3 to "3",
        KeyEvent.KEYCODE_4 to "4",
        KeyEvent.KEYCODE_5 to "5",
        KeyEvent.KEYCODE_6 to "6",
        KeyEvent.KEYCODE_7 to "7",
        KeyEvent.KEYCODE_8 to "8",
        KeyEvent.KEYCODE_9 to "9",
        KeyEvent.KEYCODE_COMMA to "Comma",
        KeyEvent.KEYCODE_PERIOD to "Period",
        KeyEvent.KEYCODE_SLASH to "Slash",
        KeyEvent.KEYCODE_SEMICOLON to "Semicolon",
        KeyEvent.KEYCODE_APOSTROPHE to "Apostrophe",
        KeyEvent.KEYCODE_LEFT_BRACKET to "BracketLeft",
        KeyEvent.KEYCODE_RIGHT_BRACKET to "BracketRight",
        KeyEvent.KEYCODE_BACKSLASH to "BackSlash",
        KeyEvent.KEYCODE_MINUS to "Minus",
        KeyEvent.KEYCODE_EQUALS to "Equals",
        KeyEvent.KEYCODE_GRAVE to "Grave",
        KeyEvent.KEYCODE_AT to "At",
        KeyEvent.KEYCODE_POUND to "Hash",
        KeyEvent.KEYCODE_PLUS to "Plus",
        KeyEvent.KEYCODE_STAR to "Asterisk",
    )

    fun nameFor(primaryCode: Int, shifted: Boolean = false): String? {
        letters[primaryCode]?.let { return if (shifted) it.uppercase() else it }
        return named[primaryCode]
    }

    /**
     * The single Latin character for a phonetic key, or null for named and
     * special keys. The engine takes characters, not Android keycodes, so
     * `KEYCODE_A` (29) must become `'a'`, never the control character 29.
     *
     * When [shifted] is true, letters return uppercase `'A'`–`'Z'` so
     * case-sensitive Avro/Khipro rules (e.g. `T` -> `ট`, `D` -> `ড`) trigger.
     */
    fun latinCharFor(primaryCode: Int, shifted: Boolean = false): Char? {
        val name = nameFor(primaryCode, shifted = shifted) ?: return null
        return if (name.length == 1) name[0] else null
    }
}
