package com.shanti.mobile

import android.view.KeyEvent

/**
 * A single key on the keyboard.
 *
 * [primaryCode] is the key code sent to the IME action listener.
 * [label] is the visible text on the key (may be Bangla script).
 * [secondaryCodes] are alternative codes for long-press popups.
 * [width] is the relative width multiplier (1.0 = normal key width).
 */
data class Key(
    val primaryCode: Int,
    val label: String,
    val secondaryCodes: List<Int> = emptyList(),
    val width: Float = 1.0f,
    val contentDescription: String = "",
    val outputNormal: String? = null,
    val outputShift: String? = null,
    val outputAltGr: String? = null,
    val outputShiftAltGr: String? = null,
)

/**
 * Defines a keyboard layout: rows of keys with their positions and labels.
 *
 * [directOutput] means taps commit the key label (or its output) as text
 * instead of sending a keycode to the engine. Used by the Latin QWERTY layout.
 */
data class KeyboardLayout(
    val name: String,
    val rows: List<List<Key>>,
    val directOutput: Boolean = false,
    val fixedLayout: Boolean = false,
)

/**
 * Resolve the active output for a key from the Shift/AltGr state.
 *
 * Precedence: Shift+AltGr → AltGr → Shift → Normal. Missing entries fall
 * back toward Normal so a layout with only `Key_x_Normal` still types.
 */
object KeyOutput {
    fun resolve(key: Key, shifted: Boolean, altGr: Boolean): String? = when {
        altGr && shifted -> key.outputShiftAltGr
            ?: key.outputAltGr
            ?: key.outputShift
            ?: key.outputNormal
        altGr -> key.outputAltGr ?: key.outputNormal
        shifted -> key.outputShift ?: key.outputNormal
        else -> key.outputNormal
    }
}

/**
 * Default QWERTY layouts with Bangla phonetic keycaps (Avro Phonetic mapping).
 *
 * Uses Latin keycodes as primary codes with Bangla labels; the Rust engine's
 * phonetic transliteration handles the actual Bangla output. All keycodes
 * are available at API 24 (minSdk).
 */
object DefaultLayouts {

    private fun key(code: Int, label: String, width: Float = 1.0f, contentDescription: String = "") =
        Key(code, label, width = width, contentDescription = contentDescription)

    val QWERTY_PHONETIC = KeyboardLayout(
        name = "QWERTY Phonetic",
        rows = listOf(
            listOf(
                key(KeyEvent.KEYCODE_Q, "q"),
                key(KeyEvent.KEYCODE_W, "w"),
                key(KeyEvent.KEYCODE_E, "e"),
                key(KeyEvent.KEYCODE_R, "r"),
                key(KeyEvent.KEYCODE_T, "t"),
                key(KeyEvent.KEYCODE_Y, "y"),
                key(KeyEvent.KEYCODE_U, "u"),
                key(KeyEvent.KEYCODE_I, "i"),
                key(KeyEvent.KEYCODE_O, "o"),
                key(KeyEvent.KEYCODE_P, "p"),
            ),
            listOf(
                key(KeyEvent.KEYCODE_A, "a"),
                key(KeyEvent.KEYCODE_S, "s"),
                key(KeyEvent.KEYCODE_D, "d"),
                key(KeyEvent.KEYCODE_F, "f"),
                key(KeyEvent.KEYCODE_G, "g"),
                key(KeyEvent.KEYCODE_H, "h"),
                key(KeyEvent.KEYCODE_J, "j"),
                key(KeyEvent.KEYCODE_K, "k"),
                key(KeyEvent.KEYCODE_L, "l"),
            ),
            listOf(
                key(KeyEvent.KEYCODE_SHIFT_LEFT, "⇧", 1.5f, "Shift"),
                key(KeyEvent.KEYCODE_Z, "z"),
                key(KeyEvent.KEYCODE_X, "x"),
                key(KeyEvent.KEYCODE_C, "c"),
                key(KeyEvent.KEYCODE_V, "v"),
                key(KeyEvent.KEYCODE_B, "b"),
                key(KeyEvent.KEYCODE_N, "n"),
                key(KeyEvent.KEYCODE_M, "m"),
                key(KeyEvent.KEYCODE_DEL, "⌫", 1.5f, "Delete"),
            ),
            listOf(
                key(KeyEvent.KEYCODE_ALT_RIGHT, "123", 1.5f, "Symbols"),
                key(KeyEvent.KEYCODE_SPACE, "space", 5.0f, "Space"),
                key(KeyEvent.KEYCODE_LANGUAGE_SWITCH, "Lang", 1.5f, "Switch language"),
                key(KeyEvent.KEYCODE_ENTER, "⏎", 2.0f, "Enter"),
            ),
        ),
    )

    val QWERTY_LATIN = KeyboardLayout(
        name = "QWERTY Latin",
        rows = QWERTY_PHONETIC.rows,
        directOutput = true,
    )

    val QWERTY_SYMBOLS = KeyboardLayout(
        name = "Symbols",
        // Digit and symbol keycaps are their own output; committing the label
        // avoids routing Android keycodes through the phonetic engine.
        directOutput = true,
        rows = listOf(
            listOf(
                key(KeyEvent.KEYCODE_1, "1"),
                key(KeyEvent.KEYCODE_2, "2"),
                key(KeyEvent.KEYCODE_3, "3"),
                key(KeyEvent.KEYCODE_4, "4"),
                key(KeyEvent.KEYCODE_5, "5"),
                key(KeyEvent.KEYCODE_6, "6"),
                key(KeyEvent.KEYCODE_7, "7"),
                key(KeyEvent.KEYCODE_8, "8"),
                key(KeyEvent.KEYCODE_9, "9"),
                key(KeyEvent.KEYCODE_0, "0"),
            ),
            listOf(
                key(KeyEvent.KEYCODE_SHIFT_LEFT, "ABC", 1.5f, "Alphabet"),
                key(KeyEvent.KEYCODE_PERIOD, "."),
                key(KeyEvent.KEYCODE_COMMA, ","),
                key(KeyEvent.KEYCODE_AT, "@"),
                key(KeyEvent.KEYCODE_POUND, "#"),
                key(KeyEvent.KEYCODE_PLUS, "+"),
                key(KeyEvent.KEYCODE_MINUS, "-"),
                key(KeyEvent.KEYCODE_EQUALS, "="),
                key(KeyEvent.KEYCODE_DEL, "⌫", 1.5f, "Delete"),
            ),
            listOf(
                key(KeyEvent.KEYCODE_ALT_RIGHT, "abc", 1.5f, "Alphabet"),
                key(KeyEvent.KEYCODE_SPACE, "space", 4.0f, "Space"),
                key(KeyEvent.KEYCODE_ENTER, "⏎", 1.5f, "Enter"),
            ),
        ),
    )
}
