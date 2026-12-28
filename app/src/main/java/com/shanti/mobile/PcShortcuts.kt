package com.shanti.mobile

import android.view.KeyEvent

/** Action resolved for a key tap while Ctrl is active. */
enum class CtrlAction {
    COPY,
    CUT,
    PASTE,
    SELECT_ALL,
    UNDO,
    REDO,
    DELETE_WORD,
    FORWARD_CTRL_KEY,
}

/**
 * Pure-Kotlin helpers for PC-style Ctrl shortcuts, word deletion, and
 * Ctrl/Shift cursor navigation selection meta states.
 */
object PcShortcuts {

    fun resolveCtrlAction(keyCode: Int, shifted: Boolean): CtrlAction = when (keyCode) {
        KeyEvent.KEYCODE_C -> CtrlAction.COPY
        KeyEvent.KEYCODE_X -> CtrlAction.CUT
        KeyEvent.KEYCODE_V -> CtrlAction.PASTE
        KeyEvent.KEYCODE_A -> CtrlAction.SELECT_ALL
        KeyEvent.KEYCODE_Z -> if (shifted) CtrlAction.REDO else CtrlAction.UNDO
        KeyEvent.KEYCODE_Y -> CtrlAction.REDO
        KeyEvent.KEYCODE_DEL -> CtrlAction.DELETE_WORD
        else -> CtrlAction.FORWARD_CTRL_KEY
    }

    /**
     * Count code points to delete for Ctrl+Backspace: skips any trailing
     * whitespace, then deletes the preceding non-whitespace word.
     */
    fun previousWordCodePoints(textBeforeCursor: String): Int {
        if (textBeforeCursor.isEmpty()) return 0
        var i = textBeforeCursor.length
        var count = 0
        while (i > 0) {
            val cp = textBeforeCursor.codePointBefore(i)
            if (!Character.isWhitespace(cp)) break
            i -= Character.charCount(cp)
            count++
        }
        while (i > 0) {
            val cp = textBeforeCursor.codePointBefore(i)
            if (Character.isWhitespace(cp)) break
            i -= Character.charCount(cp)
            count++
        }
        return count
    }

    fun navMetaState(ctrl: Boolean, shifted: Boolean): Int = when {
        ctrl && shifted ->
            KeyEvent.META_SHIFT_ON or
                KeyEvent.META_SHIFT_LEFT_ON or
                KeyEvent.META_CTRL_ON or
                KeyEvent.META_CTRL_LEFT_ON
        ctrl || shifted ->
            KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        else -> 0
    }
}
