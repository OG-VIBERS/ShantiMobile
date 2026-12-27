package com.shanti.mobile

import android.view.KeyEvent

/** What a key tap should do in the host service. */
enum class KeyAction {
    /** Commit the key's resolved text directly (fixed or Latin layouts). */
    TEXT,

    /** Send the keycode to the engine (phonetic layouts and special keys). */
    KEY,

    /** Do nothing (fixed key with no mapped output). */
    NONE,
}

/**
 * Decides how a tapped key is dispatched.
 *
 * Special keys (space, enter, delete, shift, AltGr) always reach the host,
 * even on fixed layouts: they have no layout output, but they are editing
 * keys, not dead keys.
 */
object KeyDispatch {

    private val specialCodes = setOf(
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_CAPS_LOCK,
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_ALT_LEFT,
        KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DEL,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_LANGUAGE_SWITCH,
        ShantiKeyCodes.EMOJI,
        ShantiKeyCodes.INVERTED_T,
    )

    fun actionFor(key: Key, layout: KeyboardLayout, hasOutput: Boolean): KeyAction = when {
        key.primaryCode in specialCodes -> KeyAction.KEY
        hasOutput -> KeyAction.TEXT
        layout.directOutput -> KeyAction.TEXT
        layout.fixedLayout -> KeyAction.NONE
        else -> KeyAction.KEY
    }
}
