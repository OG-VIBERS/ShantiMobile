package com.shanti.mobile

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class PcShortcutsTest {

    @Test
    fun resolveCtrlActionMapsStandardShortcuts() {
        assertEquals(CtrlAction.COPY, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_C, shifted = false))
        assertEquals(CtrlAction.CUT, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_X, shifted = false))
        assertEquals(CtrlAction.PASTE, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_V, shifted = false))
        assertEquals(CtrlAction.SELECT_ALL, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_A, shifted = false))
        assertEquals(CtrlAction.UNDO, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_Z, shifted = false))
        assertEquals(CtrlAction.REDO, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_Z, shifted = true))
        assertEquals(CtrlAction.REDO, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_Y, shifted = false))
        assertEquals(CtrlAction.DELETE_WORD, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_DEL, shifted = false))
    }

    @Test
    fun resolveCtrlActionForwardsOtherKeys() {
        assertEquals(CtrlAction.FORWARD_CTRL_KEY, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_F, shifted = false))
        assertEquals(CtrlAction.FORWARD_CTRL_KEY, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_B, shifted = true))
        assertEquals(CtrlAction.FORWARD_CTRL_KEY, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_SPACE, shifted = false))
        assertEquals(CtrlAction.FORWARD_CTRL_KEY, PcShortcuts.resolveCtrlAction(KeyEvent.KEYCODE_ENTER, shifted = false))
    }

    @Test
    fun previousWordCodePointsHandlesEmptyAndWhitespace() {
        assertEquals(0, PcShortcuts.previousWordCodePoints(""))
        assertEquals(3, PcShortcuts.previousWordCodePoints("   "))
        assertEquals(1, PcShortcuts.previousWordCodePoints("\t"))
    }

    @Test
    fun previousWordCodePointsSkipsTrailingWhitespaceThenDeletesWord() {
        assertEquals(5, PcShortcuts.previousWordCodePoints("hello"))
        assertEquals(8, PcShortcuts.previousWordCodePoints("hello   "))
        assertEquals(7, PcShortcuts.previousWordCodePoints("hello world  "))
        assertEquals(3, PcShortcuts.previousWordCodePoints("foo\nbar"))
        assertEquals(4, PcShortcuts.previousWordCodePoints("foo\n"))
    }

    @Test
    fun previousWordCodePointsCountsUnicodeAndSurrogatePairs() {
        // "আমি বাংলা" -> last word "বাংলা" has 5 code points
        assertEquals(5, PcShortcuts.previousWordCodePoints("আমি বাংলা"))
        assertEquals(7, PcShortcuts.previousWordCodePoints("আমি বাংলা  "))
        // Surrogate pair (2 UTF-16 chars, 1 code point)
        assertEquals(1, PcShortcuts.previousWordCodePoints("a \uD83D\uDE00"))
        assertEquals(2, PcShortcuts.previousWordCodePoints("a \uD83D\uDE00 "))
    }

    @Test
    fun navMetaStateComputesExpectedFlags() {
        assertEquals(0, PcShortcuts.navMetaState(ctrl = false, shifted = false))
        assertEquals(
            KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON,
            PcShortcuts.navMetaState(ctrl = false, shifted = true),
        )
        assertEquals(
            KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON,
            PcShortcuts.navMetaState(ctrl = true, shifted = false),
        )
        assertEquals(
            KeyEvent.META_SHIFT_ON or
                KeyEvent.META_SHIFT_LEFT_ON or
                KeyEvent.META_CTRL_ON or
                KeyEvent.META_CTRL_LEFT_ON,
            PcShortcuts.navMetaState(ctrl = true, shifted = true),
        )
    }
}
