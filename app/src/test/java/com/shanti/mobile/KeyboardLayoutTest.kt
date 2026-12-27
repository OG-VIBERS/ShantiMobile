package com.shanti.mobile

import android.view.KeyEvent
import org.junit.Assert.assertEquals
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

        // Row 2: Tab on left
        assertEquals(KeyEvent.KEYCODE_TAB, avro.rows[1].first().primaryCode)

        // Row 3: Caps Lock on left, Enter on home row right
        assertEquals(KeyEvent.KEYCODE_CAPS_LOCK, avro.rows[2].first().primaryCode)
        assertEquals(KeyEvent.KEYCODE_ENTER, avro.rows[2].last().primaryCode)

        // Row 4: Left and Right Shift
        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, avro.rows[3].first().primaryCode)
        assertEquals(KeyEvent.KEYCODE_SHIFT_RIGHT, avro.rows[3].last().primaryCode)

        // Row 5: Ctrl, Emoji, Alt, Space, AltGr, Inverted-T
        val row5 = avro.rows[4]
        assertEquals(KeyEvent.KEYCODE_CTRL_LEFT, row5[0].primaryCode)
        assertEquals(ShantiKeyCodes.EMOJI, row5[1].primaryCode)
        assertEquals(KeyEvent.KEYCODE_ALT_LEFT, row5[2].primaryCode)
        assertEquals(KeyEvent.KEYCODE_SPACE, row5[3].primaryCode)
        assertEquals(KeyEvent.KEYCODE_ALT_RIGHT, row5[4].primaryCode)
        assertEquals(ShantiKeyCodes.INVERTED_T, row5[5].primaryCode)
        assertEquals(KeyRole.INVERTED_T_CLUSTER, row5[5].role)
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
    fun latinLayoutHasNoPhoneticSubLabels() {
        val latin = DefaultLayouts.QWERTY_LATIN
        val aKey = latin.rows[2].first { it.primaryCode == KeyEvent.KEYCODE_A }
        assertNull(aKey.subLabel)
        assertNull(aKey.shiftSubLabel)
    }
}
