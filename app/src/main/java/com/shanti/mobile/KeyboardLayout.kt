package com.shanti.mobile

import android.view.KeyEvent

/** Custom keycodes for ShantiMobile-specific laptop row keys. */
object ShantiKeyCodes {
    const val EMOJI = -1001
    const val INVERTED_T = -1002
}

/** Visual role controlling Material You tonal styling and rendering. */
enum class KeyRole {
    NORMAL,
    ACTION,
    PRIMARY,
    SPACE,
    INVERTED_T_CLUSTER,
}

/**
 * A single key on the keyboard.
 *
 * [primaryCode] is the key code sent to the IME action listener.
 * [label] is the visible text on the key (may be Bangla script).
 * [shiftLabel] is the alternate symbol shown when Shift is active (e.g. `1` -> `!`).
 * [subLabel] and [shiftSubLabel] hold small phonetic Bangla hints (only on Avro/Khipro).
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
    val shiftLabel: String? = null,
    val subLabel: String? = null,
    val shiftSubLabel: String? = null,
    val role: KeyRole = KeyRole.NORMAL,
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
 * Default 5-row laptop QWERTY layouts for ShantiMobile (15.50u staggered grid).
 *
 * Row 1: `1 !`..`0 )`, `- _`, `= +`, Backspace
 * Row 2: `` ` ~ ``, `q`..`p`, `[ {`, `] }`, `\ |`
 * Row 3: `Caps`, `a`..`l`, `; :`, `' "`, Enter
 * Row 4: `Shift`, `z`..`m`, `, <`, `. >`, `/ ?`, `Shift`
 * Row 5: `Ctrl`, `Emoji`, `Space` (swipe switches layout), `AltGr`, Inverted-T
 */
object DefaultLayouts {

    private val AVRO_SUBS_NORMAL = mapOf(
        "q" to "ক", "w" to "ও", "e" to "এ", "r" to "র", "t" to "ত",
        "y" to "য়", "u" to "উ", "i" to "ই", "o" to "অ", "p" to "প",
        "a" to "আ", "s" to "স", "d" to "দ", "f" to "ফ", "g" to "গ",
        "h" to "হ", "j" to "জ", "k" to "ক", "l" to "ল",
        "z" to "য", "x" to "ক্স", "c" to "চ", "v" to "ভ", "b" to "ব",
        "n" to "ন", "m" to "ম",
    )

    private val AVRO_SUBS_SHIFT = mapOf(
        "q" to "ক", "w" to "ও", "e" to "এ", "r" to "ড়", "t" to "ট",
        "y" to "য়", "u" to "ঊ", "i" to "ঈ", "o" to "ও", "p" to "প",
        "a" to "আ", "s" to "ষ", "d" to "ড", "f" to "ফ", "g" to "গ",
        "h" to "হ", "j" to "জ", "k" to "ক", "l" to "ল",
        "z" to "য", "x" to "ক্স", "c" to "চ", "v" to "ভ", "b" to "ব",
        "n" to "ণ", "m" to "ম",
    )

    private val KHIPRO_SUBS_NORMAL = mapOf(
        "q" to "ঙ", "w" to "ও", "e" to "এ", "r" to "র", "t" to "ত",
        "y" to "য়", "u" to "উ", "i" to "ই", "o" to "অ", "p" to "প",
        "a" to "আ", "s" to "স", "d" to "দ", "f" to "ফ", "g" to "গ",
        "h" to "হ", "j" to "জ", "k" to "ক", "l" to "ল",
        "z" to "য", "x" to "ক্স", "c" to "চ", "v" to "ভ", "b" to "ব",
        "n" to "ন", "m" to "ম",
    )

    private val KHIPRO_SUBS_SHIFT = mapOf(
        "q" to "ং", "w" to "ও", "e" to "ঐ", "r" to "ড়", "t" to "ট",
        "y" to "য়", "u" to "ঊ", "i" to "ঈ", "o" to "ঔ", "p" to "প",
        "a" to "আ", "s" to "ষ", "d" to "ড", "f" to "ফ", "g" to "গ",
        "h" to "ঃ", "j" to "জ", "k" to "ক", "l" to "ল",
        "z" to "য", "x" to "ক্স", "c" to "ছ", "v" to "ভ", "b" to "ব",
        "n" to "ণ", "m" to "ম",
    )

    private val KYO_SUBS_NORMAL = mapOf(
        "q" to "ق", "w" to "و", "e" to "ي", "r" to "ر", "t" to "ت",
        "y" to "ي", "u" to "و", "i" to "ي", "o" to "و", "p" to "ب",
        "a" to "ا", "s" to "س", "d" to "د", "f" to "ف", "g" to "غ",
        "h" to "ه", "j" to "ج", "k" to "ك", "l" to "ل",
        "z" to "ز", "x" to "خ", "c" to "ك", "v" to "ف", "b" to "ب",
        "n" to "ن", "m" to "م",
    )

    private val KYO_SUBS_SHIFT = mapOf(
        "q" to "ق", "w" to "و", "e" to "ة", "r" to "ر", "t" to "ط",
        "y" to "ى", "u" to "ؤ", "i" to "إ", "o" to "أ", "p" to "ب",
        "a" to "ع", "s" to "ص", "d" to "ض", "f" to "ف", "g" to "غ",
        "h" to "ح", "j" to "ج", "k" to "ك", "l" to "ل",
        "z" to "ظ", "x" to "خ", "c" to "ك", "v" to "ف", "b" to "ب",
        "n" to "ن", "m" to "م",
    )

    private val EN_ALTGR_NORMAL = mapOf(
        // Row 1 (us(altgr-intl))
        KeyEvent.KEYCODE_1 to "¹",
        KeyEvent.KEYCODE_2 to "²",
        KeyEvent.KEYCODE_3 to "³",
        KeyEvent.KEYCODE_4 to "¤",
        KeyEvent.KEYCODE_5 to "€",
        KeyEvent.KEYCODE_6 to "^",
        KeyEvent.KEYCODE_7 to "\u031B",
        KeyEvent.KEYCODE_8 to "˛",
        KeyEvent.KEYCODE_9 to "‘",
        KeyEvent.KEYCODE_0 to "’",
        KeyEvent.KEYCODE_MINUS to "¥",
        KeyEvent.KEYCODE_EQUALS to "×",
        // Row 2
        KeyEvent.KEYCODE_GRAVE to "`",
        KeyEvent.KEYCODE_Q to "ä",
        KeyEvent.KEYCODE_W to "å",
        KeyEvent.KEYCODE_E to "é",
        KeyEvent.KEYCODE_R to "ë",
        KeyEvent.KEYCODE_T to "þ",
        KeyEvent.KEYCODE_Y to "ü",
        KeyEvent.KEYCODE_U to "ú",
        KeyEvent.KEYCODE_I to "í",
        KeyEvent.KEYCODE_O to "ó",
        KeyEvent.KEYCODE_P to "ö",
        KeyEvent.KEYCODE_LEFT_BRACKET to "«",
        KeyEvent.KEYCODE_RIGHT_BRACKET to "»",
        KeyEvent.KEYCODE_BACKSLASH to "¬",
        // Row 3
        KeyEvent.KEYCODE_A to "á",
        KeyEvent.KEYCODE_S to "ß",
        KeyEvent.KEYCODE_D to "ð",
        KeyEvent.KEYCODE_F to "f",
        KeyEvent.KEYCODE_G to "g",
        KeyEvent.KEYCODE_H to "h",
        KeyEvent.KEYCODE_J to "ï",
        KeyEvent.KEYCODE_K to "œ",
        KeyEvent.KEYCODE_L to "ø",
        KeyEvent.KEYCODE_SEMICOLON to "¶",
        KeyEvent.KEYCODE_APOSTROPHE to "´",
        // Row 4
        KeyEvent.KEYCODE_Z to "æ",
        KeyEvent.KEYCODE_X to "œ",
        KeyEvent.KEYCODE_C to "©",
        KeyEvent.KEYCODE_V to "®",
        KeyEvent.KEYCODE_B to "·",
        KeyEvent.KEYCODE_N to "ñ",
        KeyEvent.KEYCODE_M to "µ",
        KeyEvent.KEYCODE_COMMA to "ç",
        KeyEvent.KEYCODE_PERIOD to "˙",
        KeyEvent.KEYCODE_SLASH to "¿",
    )

    private val EN_ALTGR_SHIFT = mapOf(
        // Row 1 (us(altgr-intl) Shift+AltGr)
        KeyEvent.KEYCODE_1 to "¡",
        KeyEvent.KEYCODE_2 to "˝",
        KeyEvent.KEYCODE_3 to "¯",
        KeyEvent.KEYCODE_4 to "£",
        KeyEvent.KEYCODE_5 to "¸",
        KeyEvent.KEYCODE_6 to "¼",
        KeyEvent.KEYCODE_7 to "½",
        KeyEvent.KEYCODE_8 to "¾",
        KeyEvent.KEYCODE_9 to "˘",
        KeyEvent.KEYCODE_0 to "°",
        KeyEvent.KEYCODE_MINUS to "\u0323",
        KeyEvent.KEYCODE_EQUALS to "÷",
        // Row 2
        KeyEvent.KEYCODE_GRAVE to "~",
        KeyEvent.KEYCODE_Q to "Ä",
        KeyEvent.KEYCODE_W to "Å",
        KeyEvent.KEYCODE_E to "É",
        KeyEvent.KEYCODE_R to "Ë",
        KeyEvent.KEYCODE_T to "Þ",
        KeyEvent.KEYCODE_Y to "Ü",
        KeyEvent.KEYCODE_U to "Ú",
        KeyEvent.KEYCODE_I to "Í",
        KeyEvent.KEYCODE_O to "Ó",
        KeyEvent.KEYCODE_P to "Ö",
        KeyEvent.KEYCODE_LEFT_BRACKET to "“",
        KeyEvent.KEYCODE_RIGHT_BRACKET to "”",
        KeyEvent.KEYCODE_BACKSLASH to "¦",
        // Row 3
        KeyEvent.KEYCODE_A to "Á",
        KeyEvent.KEYCODE_S to "§",
        KeyEvent.KEYCODE_D to "Ð",
        KeyEvent.KEYCODE_F to "F",
        KeyEvent.KEYCODE_G to "G",
        KeyEvent.KEYCODE_H to "H",
        KeyEvent.KEYCODE_J to "Ï",
        KeyEvent.KEYCODE_K to "Œ",
        KeyEvent.KEYCODE_L to "Ø",
        KeyEvent.KEYCODE_SEMICOLON to "°",
        KeyEvent.KEYCODE_APOSTROPHE to "¨",
        // Row 4
        KeyEvent.KEYCODE_Z to "Æ",
        KeyEvent.KEYCODE_X to "Œ",
        KeyEvent.KEYCODE_C to "¢",
        KeyEvent.KEYCODE_V to "™",
        KeyEvent.KEYCODE_B to "\u0337",
        KeyEvent.KEYCODE_N to "Ñ",
        KeyEvent.KEYCODE_M to "±",
        KeyEvent.KEYCODE_COMMA to "Ç",
        KeyEvent.KEYCODE_PERIOD to "ˇ",
        KeyEvent.KEYCODE_SLASH to "\u0309",
    )

    private val KYO_ALTGR_NORMAL = mapOf(
        // Row 1
        KeyEvent.KEYCODE_1 to "١",
        KeyEvent.KEYCODE_2 to "٢",
        KeyEvent.KEYCODE_3 to "٣",
        KeyEvent.KEYCODE_4 to "٤",
        KeyEvent.KEYCODE_5 to "٥",
        KeyEvent.KEYCODE_6 to "٦",
        KeyEvent.KEYCODE_7 to "٧",
        KeyEvent.KEYCODE_8 to "٨",
        KeyEvent.KEYCODE_9 to "٩",
        KeyEvent.KEYCODE_0 to "٠",
        KeyEvent.KEYCODE_MINUS to "–",
        KeyEvent.KEYCODE_EQUALS to "≈",
        // Row 2
        KeyEvent.KEYCODE_GRAVE to "ٰ",
        KeyEvent.KEYCODE_Q to "َ",
        KeyEvent.KEYCODE_W to "ً",
        KeyEvent.KEYCODE_E to "ُ",
        KeyEvent.KEYCODE_R to "ٌ",
        KeyEvent.KEYCODE_T to "ِ",
        KeyEvent.KEYCODE_Y to "ٍ",
        KeyEvent.KEYCODE_U to "ّ",
        KeyEvent.KEYCODE_I to "ْ",
        KeyEvent.KEYCODE_O to "ـ",
        KeyEvent.KEYCODE_P to "پ",
        KeyEvent.KEYCODE_LEFT_BRACKET to "«",
        KeyEvent.KEYCODE_RIGHT_BRACKET to "»",
        KeyEvent.KEYCODE_BACKSLASH to "|",
        // Row 3
        KeyEvent.KEYCODE_A to "آ",
        KeyEvent.KEYCODE_S to "أ",
        KeyEvent.KEYCODE_D to "إ",
        KeyEvent.KEYCODE_F to "ٱ",
        KeyEvent.KEYCODE_G to "چ",
        KeyEvent.KEYCODE_H to "ژ",
        KeyEvent.KEYCODE_J to "گ",
        KeyEvent.KEYCODE_K to "ڤ",
        KeyEvent.KEYCODE_L to "ۀ",
        KeyEvent.KEYCODE_SEMICOLON to "؛",
        KeyEvent.KEYCODE_APOSTROPHE to "٬",
        // Row 4
        KeyEvent.KEYCODE_Z to "ء",
        KeyEvent.KEYCODE_X to "ؤ",
        KeyEvent.KEYCODE_C to "ئ",
        KeyEvent.KEYCODE_V to "ى",
        KeyEvent.KEYCODE_B to "ة",
        KeyEvent.KEYCODE_N to "لا",
        KeyEvent.KEYCODE_M to "لأ",
        KeyEvent.KEYCODE_COMMA to "،",
        KeyEvent.KEYCODE_PERIOD to "٫",
        KeyEvent.KEYCODE_SLASH to "؟",
    )

    private val KYO_ALTGR_SHIFT = mapOf(
        // Row 1
        KeyEvent.KEYCODE_1 to "٪",
        KeyEvent.KEYCODE_2 to "٫",
        KeyEvent.KEYCODE_3 to "٬",
        KeyEvent.KEYCODE_4 to "﷼",
        KeyEvent.KEYCODE_5 to "€",
        KeyEvent.KEYCODE_6 to "£",
        KeyEvent.KEYCODE_7 to "±",
        KeyEvent.KEYCODE_8 to "×",
        KeyEvent.KEYCODE_9 to "«",
        KeyEvent.KEYCODE_0 to "»",
        KeyEvent.KEYCODE_MINUS to "—",
        KeyEvent.KEYCODE_EQUALS to "≠",
    )

    private fun key(
        code: Int,
        label: String,
        width: Float = 1.0f,
        contentDescription: String = "",
        shiftLabel: String? = null,
        subLabel: String? = null,
        shiftSubLabel: String? = null,
        outputAltGr: String? = null,
        outputShiftAltGr: String? = null,
        role: KeyRole = KeyRole.NORMAL,
    ) = Key(
        primaryCode = code,
        label = label,
        width = width,
        contentDescription = contentDescription,
        outputAltGr = outputAltGr,
        outputShiftAltGr = outputShiftAltGr,
        shiftLabel = shiftLabel,
        subLabel = subLabel,
        shiftSubLabel = shiftSubLabel,
        role = role,
    )

    private fun buildLaptopRows(
        spaceLabel: String,
        subsNormal: Map<String, String>? = null,
        subsShift: Map<String, String>? = null,
        altGrNormal: Map<Int, String>? = null,
        altGrShift: Map<Int, String>? = null,
    ): List<List<Key>> {
        fun mappedKey(
            code: Int,
            label: String,
            width: Float = 1.0f,
            contentDescription: String = "",
            shiftLabel: String? = null,
            role: KeyRole = KeyRole.NORMAL,
        ): Key = key(
            code = code,
            label = label,
            width = width,
            contentDescription = contentDescription,
            shiftLabel = shiftLabel,
            outputAltGr = altGrNormal?.get(code),
            outputShiftAltGr = altGrShift?.get(code),
            role = role,
        )

        fun letter(code: Int, ch: String): Key = key(
            code = code,
            label = ch,
            width = 1.15f,
            contentDescription = ch,
            subLabel = subsNormal?.get(ch),
            shiftSubLabel = subsShift?.get(ch),
            outputAltGr = altGrNormal?.get(code),
            outputShiftAltGr = altGrShift?.get(code),
        )

        return listOf(
            // Row 1 (15.50): 1..= (12 x 1.16) + Backspace (1.58)
            listOf(
                mappedKey(KeyEvent.KEYCODE_1, "1", 1.16f, shiftLabel = "!"),
                mappedKey(KeyEvent.KEYCODE_2, "2", 1.16f, shiftLabel = "@"),
                mappedKey(KeyEvent.KEYCODE_3, "3", 1.16f, shiftLabel = "#"),
                mappedKey(KeyEvent.KEYCODE_4, "4", 1.16f, shiftLabel = "$"),
                mappedKey(KeyEvent.KEYCODE_5, "5", 1.16f, shiftLabel = "%"),
                mappedKey(KeyEvent.KEYCODE_6, "6", 1.16f, shiftLabel = "^"),
                mappedKey(KeyEvent.KEYCODE_7, "7", 1.16f, shiftLabel = "&"),
                mappedKey(KeyEvent.KEYCODE_8, "8", 1.16f, shiftLabel = "*"),
                mappedKey(KeyEvent.KEYCODE_9, "9", 1.16f, shiftLabel = "("),
                mappedKey(KeyEvent.KEYCODE_0, "0", 1.16f, shiftLabel = ")"),
                mappedKey(KeyEvent.KEYCODE_MINUS, "-", 1.16f, shiftLabel = "_", contentDescription = "Minus"),
                mappedKey(KeyEvent.KEYCODE_EQUALS, "=", 1.16f, shiftLabel = "+", contentDescription = "Equals"),
                key(KeyEvent.KEYCODE_DEL, "⌫", 1.58f, "Delete", role = KeyRole.ACTION),
            ),
            // Row 2 (15.50): ` (0.58) + Q..] (12 x 1.15) + \ (1.12)
            listOf(
                mappedKey(KeyEvent.KEYCODE_GRAVE, "`", 0.58f, shiftLabel = "~", contentDescription = "Grave"),
                letter(KeyEvent.KEYCODE_Q, "q"),
                letter(KeyEvent.KEYCODE_W, "w"),
                letter(KeyEvent.KEYCODE_E, "e"),
                letter(KeyEvent.KEYCODE_R, "r"),
                letter(KeyEvent.KEYCODE_T, "t"),
                letter(KeyEvent.KEYCODE_Y, "y"),
                letter(KeyEvent.KEYCODE_U, "u"),
                letter(KeyEvent.KEYCODE_I, "i"),
                letter(KeyEvent.KEYCODE_O, "o"),
                letter(KeyEvent.KEYCODE_P, "p"),
                mappedKey(KeyEvent.KEYCODE_LEFT_BRACKET, "[", 1.15f, shiftLabel = "{", contentDescription = "Left bracket"),
                mappedKey(KeyEvent.KEYCODE_RIGHT_BRACKET, "]", 1.15f, shiftLabel = "}", contentDescription = "Right bracket"),
                mappedKey(KeyEvent.KEYCODE_BACKSLASH, "\\", 1.12f, shiftLabel = "|", contentDescription = "Backslash"),
            ),
            // Row 3 (15.50): Caps Lock (1.00) + A..' (11 x 1.15) + Enter (1.85)
            listOf(
                key(KeyEvent.KEYCODE_CAPS_LOCK, "Caps", 1.00f, "Caps Lock", role = KeyRole.ACTION),
                letter(KeyEvent.KEYCODE_A, "a"),
                letter(KeyEvent.KEYCODE_S, "s"),
                letter(KeyEvent.KEYCODE_D, "d"),
                letter(KeyEvent.KEYCODE_F, "f"),
                letter(KeyEvent.KEYCODE_G, "g"),
                letter(KeyEvent.KEYCODE_H, "h"),
                letter(KeyEvent.KEYCODE_J, "j"),
                letter(KeyEvent.KEYCODE_K, "k"),
                letter(KeyEvent.KEYCODE_L, "l"),
                mappedKey(KeyEvent.KEYCODE_SEMICOLON, ";", 1.15f, shiftLabel = ":", contentDescription = "Semicolon"),
                mappedKey(KeyEvent.KEYCODE_APOSTROPHE, "'", 1.15f, shiftLabel = "\"", contentDescription = "Apostrophe"),
                key(KeyEvent.KEYCODE_ENTER, "⏎", 1.85f, "Enter", role = KeyRole.PRIMARY),
            ),
            // Row 4 (15.50): Left Shift (1.35) + Z../ (10 x 1.15) + Right Shift (2.65)
            listOf(
                key(KeyEvent.KEYCODE_SHIFT_LEFT, "⇧", 1.35f, "Shift", role = KeyRole.ACTION),
                letter(KeyEvent.KEYCODE_Z, "z"),
                letter(KeyEvent.KEYCODE_X, "x"),
                letter(KeyEvent.KEYCODE_C, "c"),
                letter(KeyEvent.KEYCODE_V, "v"),
                letter(KeyEvent.KEYCODE_B, "b"),
                letter(KeyEvent.KEYCODE_N, "n"),
                letter(KeyEvent.KEYCODE_M, "m"),
                mappedKey(KeyEvent.KEYCODE_COMMA, ",", 1.15f, shiftLabel = "<", contentDescription = "Comma"),
                mappedKey(KeyEvent.KEYCODE_PERIOD, ".", 1.15f, shiftLabel = ">", contentDescription = "Period"),
                mappedKey(KeyEvent.KEYCODE_SLASH, "/", 1.15f, shiftLabel = "?", contentDescription = "Slash"),
                key(KeyEvent.KEYCODE_SHIFT_RIGHT, "⇧", 2.65f, "Shift", role = KeyRole.ACTION),
            ),
            // Row 5: Ctrl + Emoji + Space + AltGr + Inverted-T
            listOf(
                key(KeyEvent.KEYCODE_CTRL_LEFT, "Ctrl", 1.2f, "Control", role = KeyRole.ACTION),
                key(ShantiKeyCodes.EMOJI, "Emoji", 1.1f, "Emoji", role = KeyRole.ACTION),
                key(KeyEvent.KEYCODE_SPACE, spaceLabel, 6.15f, "Space, swipe to switch layout", role = KeyRole.SPACE),
                key(KeyEvent.KEYCODE_ALT_RIGHT, "AltGr", 1.2f, "AltGr", role = KeyRole.ACTION),
                key(ShantiKeyCodes.INVERTED_T, "", 2.85f, "Arrow navigation cluster", role = KeyRole.INVERTED_T_CLUSTER),
            ),
        )
    }

    fun phoneticAvro(): KeyboardLayout = KeyboardLayout(
        name = "Avro Phonetic",
        rows = buildLaptopRows("Avro Phonetic", AVRO_SUBS_NORMAL, AVRO_SUBS_SHIFT),
    )

    fun phoneticKhipro(): KeyboardLayout = KeyboardLayout(
        name = "Khipro",
        rows = buildLaptopRows("Khipro", KHIPRO_SUBS_NORMAL, KHIPRO_SUBS_SHIFT),
    )

    fun phoneticKyo(): KeyboardLayout = KeyboardLayout(
        name = "Kyo (Arabic)",
        rows = buildLaptopRows(
            "Kyo (Arabic)",
            KYO_SUBS_NORMAL,
            KYO_SUBS_SHIFT,
            KYO_ALTGR_NORMAL,
            KYO_ALTGR_SHIFT,
        ),
    )

    val QWERTY_PHONETIC: KeyboardLayout = phoneticAvro()

    val QWERTY_LATIN: KeyboardLayout = KeyboardLayout(
        name = "English QWERTY",
        rows = buildLaptopRows(
            "English QWERTY",
            altGrNormal = EN_ALTGR_NORMAL,
            altGrShift = EN_ALTGR_SHIFT,
        ),
        directOutput = true,
    )

    val QWERTY_SYMBOLS = KeyboardLayout(
        name = "Symbols",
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
                key(KeyEvent.KEYCODE_SHIFT_LEFT, "ABC", 1.5f, "Alphabet", role = KeyRole.ACTION),
                key(KeyEvent.KEYCODE_PERIOD, "."),
                key(KeyEvent.KEYCODE_COMMA, ","),
                key(KeyEvent.KEYCODE_AT, "@"),
                key(KeyEvent.KEYCODE_POUND, "#"),
                key(KeyEvent.KEYCODE_PLUS, "+"),
                key(KeyEvent.KEYCODE_MINUS, "-"),
                key(KeyEvent.KEYCODE_EQUALS, "="),
                key(KeyEvent.KEYCODE_DEL, "⌫", 1.5f, "Delete", role = KeyRole.ACTION),
            ),
            listOf(
                key(KeyEvent.KEYCODE_ALT_RIGHT, "abc", 1.5f, "Alphabet", role = KeyRole.ACTION),
                key(KeyEvent.KEYCODE_SPACE, "space", 4.0f, "Space", role = KeyRole.SPACE),
                key(KeyEvent.KEYCODE_ENTER, "⏎", 1.5f, "Enter", role = KeyRole.PRIMARY),
            ),
        ),
    )
}
