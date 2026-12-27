package com.shanti.mobile

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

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
}
