package com.shanti.mobile

import android.view.KeyEvent

/**
 * Pure-Kotlin state and routing decisions for physical/hardware keyboards.
 *
 * Keeps all Android [InputConnection] and [android.view.View] side effects in
 * [ShantiInputMethodService], making every shortcut, candidate navigation,
 * numpad, fixed/phonetic dispatch, and `onKeyDown`/`onKeyUp` matching rule
 * directly unit-testable on the JVM.
 */
sealed class HardwareKeyDecision {
    data object PassThrough : HardwareKeyDecision()
    data object SwitchLayout : HardwareKeyDecision()
    data object InsertNewline : HardwareKeyDecision()
    data object ToggleLayoutPreview : HardwareKeyDecision()
    data class CandidateMove(val delta: Int) : HardwareKeyDecision()
    data class CandidateCommit(val index: Int) : HardwareKeyDecision()
    data object CancelComposing : HardwareKeyDecision()
    data class CommitText(val text: String) : HardwareKeyDecision()
    data class PhoneticChar(val ch: Char) : HardwareKeyDecision()
    data class FixedKey(val keyName: String, val shifted: Boolean, val altGr: Boolean) :
        HardwareKeyDecision()
    data object Backspace : HardwareKeyDecision()
    data object Space : HardwareKeyDecision()
    data object Enter : HardwareKeyDecision()
}

/**
 * Snapshot of IME state needed to decide how a hardware key event is handled.
 */
data class HardwareContext(
    val isPhonetic: Boolean,
    val isEnglish: Boolean,
    val isPassword: Boolean,
    val isComposing: Boolean,
    val candidateCount: Int,
    val numberPadBangla: Boolean,
)

class HardwareKeyboardController {

    private val interceptedKeys = mutableSetOf<Int>()

    /**
     * Decide how to handle a hardware `onKeyDown` event given its [keyCode],
     * [metaState], and current [context]. Any decision other than
     * [HardwareKeyDecision.PassThrough] records [keyCode] so
     * [shouldConsumeKeyUp] consumes the matching `onKeyUp`.
     */
    fun onKeyDown(
        keyCode: Int,
        metaState: Int,
        context: HardwareContext,
    ): HardwareKeyDecision {
        if (context.isPassword || keyCode in MODIFIER_KEYS) {
            return passThrough(keyCode)
        }

        val ctrl = (metaState and CTRL_MASK) != 0
        val shift = (metaState and SHIFT_MASK) != 0
        val meta = (metaState and META_MASK) != 0
        val altGr = (metaState and KeyEvent.META_ALT_RIGHT_ON) != 0
        val alt = (metaState and ALT_MASK) != 0
        val nonAltGrAlt = (metaState and KeyEvent.META_ALT_LEFT_ON) != 0 ||
            ((metaState and KeyEvent.META_ALT_ON) != 0 && !altGr)
        val capsLock = (metaState and KeyEvent.META_CAPS_LOCK_ON) != 0

        // Global IME shortcuts (checked before host pass-throughs like Meta+*).
        if (keyCode == KeyEvent.KEYCODE_LANGUAGE_SWITCH) {
            return intercept(keyCode, HardwareKeyDecision.SwitchLayout)
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE && ((ctrl && !alt) || (meta && !ctrl && !alt))) {
            return intercept(keyCode, HardwareKeyDecision.SwitchLayout)
        }
        if (shift && !ctrl && !alt && !meta &&
            (keyCode == KeyEvent.KEYCODE_SPACE ||
                keyCode == KeyEvent.KEYCODE_ENTER ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        ) {
            return intercept(keyCode, HardwareKeyDecision.InsertNewline)
        }
        if (ctrl && alt && !meta && keyCode == KeyEvent.KEYCODE_L) {
            return intercept(keyCode, HardwareKeyDecision.ToggleLayoutPreview)
        }

        // Host-app shortcuts and system/media keys always pass through unmodified.
        if (ctrl || meta || (alt && keyCode == KeyEvent.KEYCODE_TAB) ||
            keyCode in FUNCTION_KEYS || keyCode in MEDIA_KEYS
        ) {
            return passThrough(keyCode)
        }

        if (context.isEnglish) {
            return passThrough(keyCode)
        }

        // Candidate bar navigation & quick commit while composing with candidates.
        if (context.isComposing && context.candidateCount > 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_TAB -> {
                    val delta = if (shift) -1 else 1
                    return intercept(keyCode, HardwareKeyDecision.CandidateMove(delta))
                }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!alt) {
                        return intercept(keyCode, HardwareKeyDecision.CandidateMove(1))
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!alt) {
                        return intercept(keyCode, HardwareKeyDecision.CandidateMove(-1))
                    }
                }
                KeyEvent.KEYCODE_ESCAPE -> {
                    if (!alt) {
                        return intercept(keyCode, HardwareKeyDecision.CancelComposing)
                    }
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (!alt) {
                        return intercept(keyCode, HardwareKeyDecision.Enter)
                    }
                }
                KeyEvent.KEYCODE_SPACE -> {
                    if (!alt) {
                        return intercept(keyCode, HardwareKeyDecision.Space)
                    }
                }
                else -> {
                    if (!shift) {
                        val candidateIdx = CANDIDATE_DIGIT_KEYS[keyCode]
                        if (candidateIdx != null && candidateIdx < context.candidateCount) {
                            return intercept(
                                keyCode,
                                HardwareKeyDecision.CandidateCommit(candidateIdx),
                            )
                        }
                    }
                }
            }
        }

        // Number pad digits: Bangla digits when enabled on Bangla layouts, else pass through.
        val banglaDigit = NUMPAD_BANGLA_DIGITS[keyCode]
        if (banglaDigit != null) {
            return if (context.numberPadBangla && !alt) {
                intercept(keyCode, HardwareKeyDecision.CommitText(banglaDigit))
            } else {
                passThrough(keyCode)
            }
        }

        // Left Alt (non-AltGr) combinations not handled above pass through to host.
        if (nonAltGrAlt) {
            return passThrough(keyCode)
        }

        // Editing / composing control keys on Bangla layouts.
        when (keyCode) {
            KeyEvent.KEYCODE_DEL -> if (!altGr) return intercept(keyCode, HardwareKeyDecision.Backspace)
            KeyEvent.KEYCODE_SPACE -> if (!altGr) return intercept(keyCode, HardwareKeyDecision.Space)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (!altGr) return intercept(keyCode, HardwareKeyDecision.Enter)
            KeyEvent.KEYCODE_ESCAPE ->
                if (context.isComposing && !altGr) {
                    return intercept(keyCode, HardwareKeyDecision.CancelComposing)
                } else {
                    return passThrough(keyCode)
                }
        }

        if (!context.isPhonetic) {
            val keyName = AndroidKeyNames.nameFor(keyCode, shifted = shift)
                ?: return passThrough(keyCode)
            return intercept(keyCode, HardwareKeyDecision.FixedKey(keyName, shift, altGr))
        }

        // Phonetic layouts do not use AltGr; pass AltGr combos through.
        if (altGr) {
            return passThrough(keyCode)
        }

        if (shift) {
            SHIFTED_PUNCTUATION[keyCode]?.let { punct ->
                return intercept(keyCode, HardwareKeyDecision.CommitText(punct))
            }
        }

        val ch = AndroidKeyNames.latinCharFor(keyCode, shifted = shift != capsLock)
        if (ch != null) {
            return intercept(keyCode, HardwareKeyDecision.PhoneticChar(ch))
        }

        if (!shift) {
            UNSHIFTED_PUNCTUATION[keyCode]?.let { punct ->
                return intercept(keyCode, HardwareKeyDecision.CommitText(punct))
            }
        }

        return passThrough(keyCode)
    }

    /** Convenience overload for [KeyEvent] callers in the IME service. */
    fun onKeyDown(event: KeyEvent, context: HardwareContext): HardwareKeyDecision =
        onKeyDown(event.keyCode, event.metaState, context)

    /**
     * Returns `true` and clears tracking if [keyCode] was intercepted on
     * `onKeyDown`, ensuring every intercepted key consumes its matching `onKeyUp`.
     */
    fun shouldConsumeKeyUp(keyCode: Int): Boolean = interceptedKeys.remove(keyCode)

    /** Drop all tracked intercepted key codes (e.g., on focus/input reset). */
    fun reset() {
        interceptedKeys.clear()
    }

    internal fun trackedKeyCount(): Int = interceptedKeys.size

    private fun intercept(keyCode: Int, decision: HardwareKeyDecision): HardwareKeyDecision {
        interceptedKeys.add(keyCode)
        return decision
    }

    private fun passThrough(keyCode: Int): HardwareKeyDecision {
        interceptedKeys.remove(keyCode)
        return HardwareKeyDecision.PassThrough
    }

    companion object {
        private const val CTRL_MASK =
            KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_CTRL_RIGHT_ON
        private const val SHIFT_MASK =
            KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_RIGHT_ON
        private const val META_MASK =
            KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON or KeyEvent.META_META_RIGHT_ON
        private const val ALT_MASK =
            KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_RIGHT_ON

        private val MODIFIER_KEYS = setOf(
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_META_LEFT,
            KeyEvent.KEYCODE_META_RIGHT,
            KeyEvent.KEYCODE_CAPS_LOCK,
            KeyEvent.KEYCODE_NUM_LOCK,
            KeyEvent.KEYCODE_SCROLL_LOCK,
            KeyEvent.KEYCODE_FUNCTION,
            KeyEvent.KEYCODE_SYM,
        )

        private val FUNCTION_KEYS = setOf(
            KeyEvent.KEYCODE_F1,
            KeyEvent.KEYCODE_F2,
            KeyEvent.KEYCODE_F3,
            KeyEvent.KEYCODE_F4,
            KeyEvent.KEYCODE_F5,
            KeyEvent.KEYCODE_F6,
            KeyEvent.KEYCODE_F7,
            KeyEvent.KEYCODE_F8,
            KeyEvent.KEYCODE_F9,
            KeyEvent.KEYCODE_F10,
            KeyEvent.KEYCODE_F11,
            KeyEvent.KEYCODE_F12,
        )

        private val MEDIA_KEYS = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_CLOSE,
            KeyEvent.KEYCODE_MEDIA_EJECT,
            KeyEvent.KEYCODE_MEDIA_RECORD,
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK,
            KeyEvent.KEYCODE_MEDIA_TOP_MENU,
            KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
            KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_FORWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD,
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MUTE,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
        )

        private val CANDIDATE_DIGIT_KEYS = mapOf(
            KeyEvent.KEYCODE_1 to 0,
            KeyEvent.KEYCODE_2 to 1,
            KeyEvent.KEYCODE_3 to 2,
            KeyEvent.KEYCODE_4 to 3,
            KeyEvent.KEYCODE_5 to 4,
            KeyEvent.KEYCODE_6 to 5,
            KeyEvent.KEYCODE_7 to 6,
            KeyEvent.KEYCODE_8 to 7,
            KeyEvent.KEYCODE_9 to 8,
        )

        private val NUMPAD_BANGLA_DIGITS = mapOf(
            KeyEvent.KEYCODE_NUMPAD_0 to "\u09E6",
            KeyEvent.KEYCODE_NUMPAD_1 to "\u09E7",
            KeyEvent.KEYCODE_NUMPAD_2 to "\u09E8",
            KeyEvent.KEYCODE_NUMPAD_3 to "\u09E9",
            KeyEvent.KEYCODE_NUMPAD_4 to "\u09EA",
            KeyEvent.KEYCODE_NUMPAD_5 to "\u09EB",
            KeyEvent.KEYCODE_NUMPAD_6 to "\u09EC",
            KeyEvent.KEYCODE_NUMPAD_7 to "\u09ED",
            KeyEvent.KEYCODE_NUMPAD_8 to "\u09EE",
            KeyEvent.KEYCODE_NUMPAD_9 to "\u09EF",
        )

        private val SHIFTED_PUNCTUATION = mapOf(
            KeyEvent.KEYCODE_GRAVE to "~",
            KeyEvent.KEYCODE_1 to "!",
            KeyEvent.KEYCODE_2 to "@",
            KeyEvent.KEYCODE_3 to "#",
            KeyEvent.KEYCODE_4 to "$",
            KeyEvent.KEYCODE_5 to "%",
            KeyEvent.KEYCODE_6 to "^",
            KeyEvent.KEYCODE_7 to "&",
            KeyEvent.KEYCODE_8 to "*",
            KeyEvent.KEYCODE_9 to "(",
            KeyEvent.KEYCODE_0 to ")",
            KeyEvent.KEYCODE_MINUS to "_",
            KeyEvent.KEYCODE_EQUALS to "+",
            KeyEvent.KEYCODE_LEFT_BRACKET to "{",
            KeyEvent.KEYCODE_RIGHT_BRACKET to "}",
            KeyEvent.KEYCODE_BACKSLASH to "|",
            KeyEvent.KEYCODE_SEMICOLON to ":",
            KeyEvent.KEYCODE_APOSTROPHE to "\"",
            KeyEvent.KEYCODE_COMMA to "<",
            KeyEvent.KEYCODE_PERIOD to ">",
            KeyEvent.KEYCODE_SLASH to "?",
        )

        private val UNSHIFTED_PUNCTUATION = mapOf(
            KeyEvent.KEYCODE_GRAVE to "`",
            KeyEvent.KEYCODE_MINUS to "-",
            KeyEvent.KEYCODE_EQUALS to "=",
            KeyEvent.KEYCODE_LEFT_BRACKET to "[",
            KeyEvent.KEYCODE_RIGHT_BRACKET to "]",
            KeyEvent.KEYCODE_BACKSLASH to "\\",
            KeyEvent.KEYCODE_SEMICOLON to ";",
            KeyEvent.KEYCODE_APOSTROPHE to "'",
            KeyEvent.KEYCODE_COMMA to ",",
            KeyEvent.KEYCODE_PERIOD to ".",
            KeyEvent.KEYCODE_SLASH to "/",
            KeyEvent.KEYCODE_AT to "@",
            KeyEvent.KEYCODE_POUND to "#",
            KeyEvent.KEYCODE_PLUS to "+",
            KeyEvent.KEYCODE_STAR to "*",
        )
    }
}
