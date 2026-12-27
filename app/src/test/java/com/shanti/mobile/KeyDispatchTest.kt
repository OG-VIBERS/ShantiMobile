package com.shanti.mobile

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyDispatchTest {

    private val letter = Key(KeyEvent.KEYCODE_A, "a")
    private val letterFee = Key(
        primaryCode = KeyEvent.KEYCODE_A,
        label = "া",
        outputNormal = "া",
    )

    private fun fixed(rows: List<List<Key>>) =
        KeyboardLayout("fixed", rows, fixedLayout = true)

    @Test
    fun fixedSpecialKeysReachTheHost() {
        val layout = fixed(listOf(listOf(Key(KeyEvent.KEYCODE_SPACE, "space"))))
        assertEquals(
            KeyAction.KEY,
            KeyDispatch.actionFor(layout.rows[0][0], layout, hasOutput = false),
        )
        val del = Key(KeyEvent.KEYCODE_DEL, "⌫")
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(del, layout, hasOutput = false))
        val enter = Key(KeyEvent.KEYCODE_ENTER, "⏎")
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(enter, layout, hasOutput = false))
        val caps = Key(KeyEvent.KEYCODE_CAPS_LOCK, "Caps")
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(caps, layout, hasOutput = false))
        val tab = Key(KeyEvent.KEYCODE_TAB, "Tab")
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(tab, layout, hasOutput = false))
        val emoji = Key(ShantiKeyCodes.EMOJI, "Emoji")
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(emoji, layout, hasOutput = false))
    }

    @Test
    fun fixedKeyWithOutputCommitsText() {
        val layout = fixed(listOf(listOf(letterFee)))
        assertEquals(KeyAction.TEXT, KeyDispatch.actionFor(letterFee, layout, hasOutput = true))
    }

    @Test
    fun fixedKeyWithoutOutputDoesNothing() {
        val layout = fixed(listOf(listOf(letter)))
        assertEquals(KeyAction.NONE, KeyDispatch.actionFor(letter, layout, hasOutput = false))
    }

    @Test
    fun phoneticKeyGoesToTheEngine() {
        val layout = KeyboardLayout("phonetic", listOf(listOf(letter)))
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(letter, layout, hasOutput = false))
    }

    @Test
    fun directOutputCommitsTextButKeepsSpecialKeys() {
        val layout = KeyboardLayout("latin", listOf(listOf(letter)), directOutput = true)
        assertEquals(KeyAction.TEXT, KeyDispatch.actionFor(letter, layout, hasOutput = false))
        val space = Key(KeyEvent.KEYCODE_SPACE, "space")
        assertEquals(KeyAction.KEY, KeyDispatch.actionFor(space, layout, hasOutput = false))
    }
}
