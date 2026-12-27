package com.shanti.mobile

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidKeyNamesTest {
    @Test
    fun letters() {
        assertEquals("a", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_A))
        assertEquals("Z", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_Z, shifted = true))
    }

    @Test
    fun digitsAndPunctuation() {
        assertEquals("0", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_0))
        assertEquals("Semicolon", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_SEMICOLON))
        assertEquals("Period", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_PERIOD))
    }

    @Test
    fun specialKeysAreNull() {
        assertNull(AndroidKeyNames.nameFor(KeyEvent.KEYCODE_SPACE))
        assertNull(AndroidKeyNames.nameFor(KeyEvent.KEYCODE_DEL))
    }

    @Test
    fun phoneticCharsUseLatinLetters() {
        assertEquals('a', AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_A))
        assertEquals('A', AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_A, shifted = true))
        assertEquals('T', AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_T, shifted = true))
        assertEquals('q', AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_Q))
        assertEquals('z', AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_Z))
        assertEquals('1', AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_1))
        assertNull(AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_SPACE))
        assertNull(AndroidKeyNames.latinCharFor(KeyEvent.KEYCODE_SEMICOLON))
    }
}
