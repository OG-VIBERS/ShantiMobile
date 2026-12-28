package com.shanti.mobile

import android.view.KeyEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KeyboardLayoutTest {

    @Test
    fun laptopLayoutHasFiveRowsAndExpectedKeyPlacement() {
        val avro = DefaultLayouts.phoneticAvro()
        assertEquals(5, avro.rows.size)

        // Row 1 (15.50): 1..= (12 x 1.16f) + Backspace (1.58f)
        assertEquals(KeyEvent.KEYCODE_1, avro.rows[0].first().primaryCode)
        assertEquals(1.16f, avro.rows[0].first().width, 0.001f)
        assertEquals(KeyEvent.KEYCODE_DEL, avro.rows[0].last().primaryCode)
        assertEquals(1.58f, avro.rows[0].last().width, 0.001f)
        assertEquals(15.50f, avro.rows[0].sumOf { it.width.toDouble() }.toFloat(), 0.001f)

        // Row 2 (15.50): Grave (0.58f) on left + Q..] (12 x 1.15f) + Backslash (1.12f)
        val grave = avro.rows[1].first()
        assertEquals(KeyEvent.KEYCODE_GRAVE, grave.primaryCode)
        assertEquals(0.58f, grave.width, 0.001f)
        assertEquals(1.15f, avro.rows[1][1].width, 0.001f)
        assertEquals(KeyEvent.KEYCODE_BACKSLASH, avro.rows[1].last().primaryCode)
        assertEquals(1.12f, avro.rows[1].last().width, 0.001f)
        assertEquals(15.50f, avro.rows[1].sumOf { it.width.toDouble() }.toFloat(), 0.001f)

        // Row 3 (15.50): Caps Lock (1.00f) on left, Enter (1.85f) on home row right
        assertEquals(KeyEvent.KEYCODE_CAPS_LOCK, avro.rows[2].first().primaryCode)
        assertEquals(1.00f, avro.rows[2].first().width, 0.001f)
        assertEquals(1.15f, avro.rows[2][1].width, 0.001f)
        assertEquals(KeyEvent.KEYCODE_ENTER, avro.rows[2].last().primaryCode)
        assertEquals(1.85f, avro.rows[2].last().width, 0.001f)
        assertEquals(15.50f, avro.rows[2].sumOf { it.width.toDouble() }.toFloat(), 0.001f)

        // Row 4 (15.50): Left Shift (1.35f) and Right Shift (2.65f)
        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, avro.rows[3].first().primaryCode)
        assertEquals(1.35f, avro.rows[3].first().width, 0.001f)
        assertEquals(1.15f, avro.rows[3][1].width, 0.001f)
        assertEquals(KeyEvent.KEYCODE_SHIFT_RIGHT, avro.rows[3].last().primaryCode)
        assertEquals(2.65f, avro.rows[3].last().width, 0.001f)
        assertEquals(15.50f, avro.rows[3].sumOf { it.width.toDouble() }.toFloat(), 0.001f)

        // Row 5: Ctrl, Emoji, Space (6.15f), AltGr (no left Alt), Inverted-T
        val row5 = avro.rows[4]
        assertEquals(5, row5.size)
        assertEquals(KeyEvent.KEYCODE_CTRL_LEFT, row5[0].primaryCode)
        assertEquals(ShantiKeyCodes.EMOJI, row5[1].primaryCode)
        assertEquals(KeyEvent.KEYCODE_SPACE, row5[2].primaryCode)
        assertEquals(6.15f, row5[2].width, 0.001f)
        assertEquals(KeyEvent.KEYCODE_ALT_RIGHT, row5[3].primaryCode)
        assertEquals("AltGr", row5[3].label)
        assertEquals(ShantiKeyCodes.INVERTED_T, row5[4].primaryCode)
        assertEquals(KeyRole.INVERTED_T_CLUSTER, row5[4].role)

        val allCodes = avro.rows.flatten().map { it.primaryCode }
        assertFalse(KeyEvent.KEYCODE_ALT_LEFT in allCodes)
        assertFalse(KeyEvent.KEYCODE_TAB in allCodes)
    }

    @Test
    fun phoneticLayoutsHaveBanglaSubLabels() {
        val avro = DefaultLayouts.phoneticAvro()
        val aKey = avro.rows[2].first { it.primaryCode == KeyEvent.KEYCODE_A }
        val tKey = avro.rows[1].first { it.primaryCode == KeyEvent.KEYCODE_T }
        assertEquals("আ", aKey.subLabel)
        assertEquals("ত", tKey.subLabel)
        assertEquals("ট", tKey.shiftSubLabel)

        val khipro = DefaultLayouts.phoneticKhipro()
        val qKey = khipro.rows[1].first { it.primaryCode == KeyEvent.KEYCODE_Q }
        assertEquals("ঙ", qKey.subLabel)
        assertEquals("ং", qKey.shiftSubLabel)
        assertNotNull(qKey.shiftSubLabel)
    }

    @Test
    fun phoneticKyoHasFiveRowsAndArabicSubLabels() {
        val kyo = DefaultLayouts.phoneticKyo()
        assertEquals(5, kyo.rows.size)
        assertFalse(kyo.directOutput)
        assertFalse(kyo.fixedLayout)

        val aKey = kyo.rows[2].first { it.primaryCode == KeyEvent.KEYCODE_A }
        val sKey = kyo.rows[2].first { it.primaryCode == KeyEvent.KEYCODE_S }
        val qKey = kyo.rows[1].first { it.primaryCode == KeyEvent.KEYCODE_Q }
        assertEquals("ا", aKey.subLabel)
        assertEquals("ع", aKey.shiftSubLabel)
        assertEquals("س", sKey.subLabel)
        assertEquals("ص", sKey.shiftSubLabel)
        assertEquals("ق", qKey.subLabel)
    }

    @Test
    fun latinLayoutHasNoPhoneticSubLabels() {
        val latin = DefaultLayouts.QWERTY_LATIN
        val aKey = latin.rows[2].first { it.primaryCode == KeyEvent.KEYCODE_A }
        assertNull(aKey.subLabel)
        assertNull(aKey.shiftSubLabel)
        assertEquals(1.15f, aKey.width, 0.001f)
        assertEquals(KeyEvent.KEYCODE_GRAVE, latin.rows[1].first().primaryCode)
        assertEquals(0.58f, latin.rows[1].first().width, 0.001f)
        assertEquals(6.15f, latin.rows[4][2].width, 0.001f)
    }

    @Test
    fun latinLayoutResolvesAltGrAndShiftAltGr() {
        val latin = DefaultLayouts.QWERTY_LATIN
        val allKeys = latin.rows.flatten().associateBy { it.primaryCode }

        // Row 1: us(altgr-intl)
        assertEquals("¹", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_1), shifted = false, altGr = true))
        assertEquals("¡", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_1), shifted = true, altGr = true))
        assertEquals("²", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_2), shifted = false, altGr = true))
        assertEquals("˝", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_2), shifted = true, altGr = true))
        assertEquals("€", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_5), shifted = false, altGr = true))
        assertEquals("¸", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_5), shifted = true, altGr = true))
        assertEquals("^", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_6), shifted = false, altGr = true))
        assertEquals("¼", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_6), shifted = true, altGr = true))
        assertEquals("\u031B", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_7), shifted = false, altGr = true))
        assertEquals("◌̛", KeyLabelFormatter.displayLabel(KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_7), shifted = false, altGr = true)!!))
        assertEquals("½", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_7), shifted = true, altGr = true))
        assertEquals("¥", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_MINUS), shifted = false, altGr = true))
        assertEquals("\u0323", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_MINUS), shifted = true, altGr = true))
        assertEquals("◌̣", KeyLabelFormatter.displayLabel(KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_MINUS), shifted = true, altGr = true)!!))
        assertEquals("×", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_EQUALS), shifted = false, altGr = true))
        assertEquals("÷", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_EQUALS), shifted = true, altGr = true))

        // Row 2
        assertEquals("`", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_GRAVE), shifted = false, altGr = true))
        assertEquals("~", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_GRAVE), shifted = true, altGr = true))
        assertEquals("ä", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_Q), shifted = false, altGr = true))
        assertEquals("Ä", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_Q), shifted = true, altGr = true))
        assertEquals("ë", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_R), shifted = false, altGr = true))
        assertEquals("Ë", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_R), shifted = true, altGr = true))
        assertEquals("“", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_LEFT_BRACKET), shifted = true, altGr = true))
        assertEquals("”", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_RIGHT_BRACKET), shifted = true, altGr = true))
        assertEquals("¬", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_BACKSLASH), shifted = false, altGr = true))
        assertEquals("¦", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_BACKSLASH), shifted = true, altGr = true))

        // Row 3
        assertEquals("á", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_A), shifted = false, altGr = true))
        assertEquals("Á", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_A), shifted = true, altGr = true))
        assertEquals("f", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_F), shifted = false, altGr = true))
        assertEquals("F", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_F), shifted = true, altGr = true))
        assertEquals("ï", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_J), shifted = false, altGr = true))
        assertEquals("Ï", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_J), shifted = true, altGr = true))
        assertEquals("œ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_K), shifted = false, altGr = true))
        assertEquals("Œ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_K), shifted = true, altGr = true))
        assertEquals("´", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_APOSTROPHE), shifted = false, altGr = true))
        assertEquals("¨", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_APOSTROPHE), shifted = true, altGr = true))

        // Row 4
        assertEquals("æ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_Z), shifted = false, altGr = true))
        assertEquals("Æ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_Z), shifted = true, altGr = true))
        assertEquals("·", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_B), shifted = false, altGr = true))
        assertEquals("\u0337", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_B), shifted = true, altGr = true))
        assertEquals("◌̷", KeyLabelFormatter.displayLabel(KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_B), shifted = true, altGr = true)!!))
        assertEquals("˙", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_PERIOD), shifted = false, altGr = true))
        assertEquals("ˇ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_PERIOD), shifted = true, altGr = true))
        assertEquals("¿", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_SLASH), shifted = false, altGr = true))
        assertEquals("\u0309", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_SLASH), shifted = true, altGr = true))
        assertEquals("◌̉", KeyLabelFormatter.displayLabel(KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_SLASH), shifted = true, altGr = true)!!))

        assertNull(KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_Q), shifted = false, altGr = false))
    }

    @Test
    fun phoneticKyoResolvesAltGrWhilePreservingNormalPhoneticRouting() {
        val kyo = DefaultLayouts.phoneticKyo()
        val allKeys = kyo.rows.flatten().associateBy { it.primaryCode }

        // Normal and Shift remain null so KyoPhonetic handles them in the Rust engine.
        val qKey = allKeys.getValue(KeyEvent.KEYCODE_Q)
        assertNull(qKey.outputNormal)
        assertNull(qKey.outputShift)
        assertNull(KeyOutput.resolve(qKey, shifted = false, altGr = false))
        assertNull(KeyOutput.resolve(qKey, shifted = true, altGr = false))
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(qKey, kyo, hasOutput = false))

        // AltGr and Shift+AltGr resolve directly to Arabic Extended / tashkeel / digits.
        assertEquals("١", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_1), shifted = false, altGr = true))
        assertEquals("٪", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_1), shifted = true, altGr = true))
        assertEquals("≈", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_EQUALS), shifted = false, altGr = true))
        assertEquals("≠", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_EQUALS), shifted = true, altGr = true))
        assertEquals("ٰ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_GRAVE), shifted = false, altGr = true))
        assertEquals("َ", KeyOutput.resolve(qKey, shifted = false, altGr = true))
        assertEquals(KeyAction.TEXT, KeyDispatch.actionFor(qKey, kyo, hasOutput = true))
        assertEquals("پ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_P), shifted = false, altGr = true))
        assertEquals("آ", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_A), shifted = false, altGr = true))
        assertEquals("ء", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_Z), shifted = false, altGr = true))
        assertEquals("؟", KeyOutput.resolve(allKeys.getValue(KeyEvent.KEYCODE_SLASH), shifted = false, altGr = true))
    }

    @Test
    fun arabicStandardJsonHasWesternDigitsAndTashkeelAltGrEntries() {
        val candidates = listOf(
            File("src/main/assets/layouts/Arabic_Standard.json"),
            File("app/src/main/assets/layouts/Arabic_Standard.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
        assertNotNull("Arabic_Standard.json asset should exist", file)

        val root = JSONObject(file!!.readText())
        val layout = root.getJSONObject("layout")

        for (digit in 0..9) {
            val value = layout.getString("Key_${digit}_AltGr")
            assertTrue("Key_${digit}_AltGr should be non-empty", value.isNotEmpty())
            assertEquals(digit.toString(), value)
        }
        assertEquals("–", layout.getString("Key_Minus_AltGr"))
        assertEquals("≈", layout.getString("Key_Equals_AltGr"))
        assertEquals("٪", layout.getString("Key_Exclaim_AltGr"))
        assertEquals("≠", layout.getString("Key_Plus_AltGr"))

        val tashkeelKeys = listOf(
            "Key_Grave_AltGr" to "ٰ",
            "Key_q_AltGr" to "َ",
            "Key_w_AltGr" to "ً",
            "Key_e_AltGr" to "ُ",
            "Key_r_AltGr" to "ٌ",
            "Key_t_AltGr" to "ِ",
            "Key_y_AltGr" to "ٍ",
            "Key_u_AltGr" to "ّ",
            "Key_i_AltGr" to "ْ",
            "Key_o_AltGr" to "ـ",
        )
        for ((keyName, expected) in tashkeelKeys) {
            val actual = layout.getString(keyName)
            assertTrue("$keyName should be non-empty", actual.isNotEmpty())
            assertEquals(expected, actual)
        }
        assertEquals("آ", layout.getString("Key_a_AltGr"))
        assertEquals("؟", layout.getString("Key_Slash_AltGr"))
    }
}
