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

        // Row 1: ` .. = + Backspace
        assertEquals(KeyEvent.KEYCODE_GRAVE, avro.rows[0].first().primaryCode)
        assertEquals(KeyEvent.KEYCODE_DEL, avro.rows[0].last().primaryCode)

        // Row 2: Tab on left with trimmed 0.95f width
        val tab = avro.rows[1].first()
        assertEquals(KeyEvent.KEYCODE_TAB, tab.primaryCode)
        assertEquals(0.95f, tab.width, 0.001f)

        // Row 3: Caps Lock on left, Enter on home row right
        assertEquals(KeyEvent.KEYCODE_CAPS_LOCK, avro.rows[2].first().primaryCode)
        assertEquals(KeyEvent.KEYCODE_ENTER, avro.rows[2].last().primaryCode)

        // Row 4: Left and Right Shift
        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, avro.rows[3].first().primaryCode)
        assertEquals(KeyEvent.KEYCODE_SHIFT_RIGHT, avro.rows[3].last().primaryCode)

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
        assertEquals(0.95f, latin.rows[1].first().width, 0.001f)
        assertEquals(6.15f, latin.rows[4][2].width, 0.001f)
    }
}
