package com.shanti.mobile

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareKeyboardControllerTest {

    private val phoneticIdle = HardwareContext(
        isPhonetic = true,
        isEnglish = false,
        isPassword = false,
        isComposing = false,
        candidateCount = 0,
        numberPadBangla = true,
    )

    private val phoneticComposing = phoneticIdle.copy(
        isComposing = true,
        candidateCount = 5,
    )

    private val fixedIdle = phoneticIdle.copy(isPhonetic = false)

    private val englishIdle = phoneticIdle.copy(
        isPhonetic = false,
        isEnglish = true,
    )

    private val passwordCtx = phoneticComposing.copy(isPassword = true)

    @Test
    fun passwordModeAlwaysPassesThroughAndNeverConsumesKeyUp() {
        val controller = HardwareKeyboardController()
        val cases = listOf(
            KeyEvent.KEYCODE_A to 0,
            KeyEvent.KEYCODE_SPACE to KeyEvent.META_CTRL_ON,
            KeyEvent.KEYCODE_SPACE to KeyEvent.META_SHIFT_ON,
            KeyEvent.KEYCODE_LANGUAGE_SWITCH to 0,
            KeyEvent.KEYCODE_L to (KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON),
            KeyEvent.KEYCODE_NUMPAD_1 to 0,
            KeyEvent.KEYCODE_DEL to 0,
            KeyEvent.KEYCODE_ENTER to 0,
            KeyEvent.KEYCODE_TAB to 0,
        )
        for ((code, meta) in cases) {
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(code, meta, passwordCtx))
            assertFalse(controller.shouldConsumeKeyUp(code))
        }
        assertEquals(0, controller.trackedKeyCount())
    }

    @Test
    fun layoutSwitchShortcuts() {
        val controller = HardwareKeyboardController()
        assertEquals(
            HardwareKeyDecision.SwitchLayout,
            controller.onKeyDown(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON, phoneticIdle),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_SPACE))

        assertEquals(
            HardwareKeyDecision.SwitchLayout,
            controller.onKeyDown(KeyEvent.KEYCODE_SPACE, KeyEvent.META_META_ON, englishIdle),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_SPACE))

        assertEquals(
            HardwareKeyDecision.SwitchLayout,
            controller.onKeyDown(KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0, fixedIdle),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_LANGUAGE_SWITCH))
    }

    @Test
    fun shiftSpaceAndShiftEnterInsertNewline() {
        val controller = HardwareKeyboardController()
        for (ctx in listOf(phoneticIdle, phoneticComposing, fixedIdle, englishIdle)) {
            assertEquals(
                HardwareKeyDecision.InsertNewline,
                controller.onKeyDown(KeyEvent.KEYCODE_SPACE, KeyEvent.META_SHIFT_ON, ctx),
            )
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_SPACE))

            assertEquals(
                HardwareKeyDecision.InsertNewline,
                controller.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON, ctx),
            )
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_ENTER))

            assertEquals(
                HardwareKeyDecision.InsertNewline,
                controller.onKeyDown(KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.META_SHIFT_LEFT_ON, ctx),
            )
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_NUMPAD_ENTER))
        }
    }

    @Test
    fun ctrlAltLTogglesLayoutPreview() {
        val controller = HardwareKeyboardController()
        assertEquals(
            HardwareKeyDecision.ToggleLayoutPreview,
            controller.onKeyDown(
                KeyEvent.KEYCODE_L,
                KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON,
                phoneticIdle,
            ),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_L))
        assertEquals(
            HardwareKeyDecision.ToggleLayoutPreview,
            controller.onKeyDown(
                KeyEvent.KEYCODE_L,
                KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_ALT_LEFT_ON,
                englishIdle,
            ),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_L))
    }

    @Test
    fun hostShortcutsFunctionAndMediaKeysPassThrough() {
        val controller = HardwareKeyboardController()
        val ctrlKeys = listOf(
            KeyEvent.KEYCODE_C,
            KeyEvent.KEYCODE_V,
            KeyEvent.KEYCODE_X,
            KeyEvent.KEYCODE_Z,
            KeyEvent.KEYCODE_Y,
            KeyEvent.KEYCODE_A,
            KeyEvent.KEYCODE_F,
            KeyEvent.KEYCODE_S,
        )
        for (code in ctrlKeys) {
            assertEquals(
                HardwareKeyDecision.PassThrough,
                controller.onKeyDown(code, KeyEvent.META_CTRL_ON, phoneticComposing),
            )
            assertFalse(controller.shouldConsumeKeyUp(code))
        }

        // Alt+Tab passes through even while composing
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_TAB, KeyEvent.META_ALT_ON, phoneticComposing),
        )
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_TAB))

        // Meta+* (except Meta+Space) passes through
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent.META_META_ON, phoneticIdle),
        )
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))

        // F1..F12 pass through
        val fnKeys = listOf(
            KeyEvent.KEYCODE_F1,
            KeyEvent.KEYCODE_F5,
            KeyEvent.KEYCODE_F12,
        )
        for (fn in fnKeys) {
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(fn, 0, phoneticComposing))
            assertFalse(controller.shouldConsumeKeyUp(fn))
        }

        // Media keys pass through
        val media = listOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_MUTE,
        )
        for (key in media) {
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(key, 0, phoneticIdle))
            assertFalse(controller.shouldConsumeKeyUp(key))
        }
    }

    @Test
    fun candidateNavigationWhileComposingWithCandidates() {
        val controller = HardwareKeyboardController()

        assertEquals(
            HardwareKeyDecision.CandidateMove(1),
            controller.onKeyDown(KeyEvent.KEYCODE_TAB, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_TAB))

        assertEquals(
            HardwareKeyDecision.CandidateMove(1),
            controller.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_DPAD_DOWN))

        assertEquals(
            HardwareKeyDecision.CandidateMove(1),
            controller.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_DPAD_RIGHT))

        assertEquals(
            HardwareKeyDecision.CandidateMove(-1),
            controller.onKeyDown(KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_TAB))

        assertEquals(
            HardwareKeyDecision.CandidateMove(-1),
            controller.onKeyDown(KeyEvent.KEYCODE_DPAD_UP, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_DPAD_UP))

        assertEquals(
            HardwareKeyDecision.CandidateMove(-1),
            controller.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_DPAD_LEFT))

        assertEquals(
            HardwareKeyDecision.CancelComposing,
            controller.onKeyDown(KeyEvent.KEYCODE_ESCAPE, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_ESCAPE))

        assertEquals(
            HardwareKeyDecision.Enter,
            controller.onKeyDown(KeyEvent.KEYCODE_ENTER, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_ENTER))

        assertEquals(
            HardwareKeyDecision.Space,
            controller.onKeyDown(KeyEvent.KEYCODE_SPACE, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_SPACE))
    }

    @Test
    fun candidateCommitByDigitOrAltDigitRespectsCandidateCount() {
        val controller = HardwareKeyboardController()

        assertEquals(
            HardwareKeyDecision.CandidateCommit(0),
            controller.onKeyDown(KeyEvent.KEYCODE_1, 0, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_1))

        assertEquals(
            HardwareKeyDecision.CandidateCommit(4),
            controller.onKeyDown(KeyEvent.KEYCODE_5, KeyEvent.META_ALT_ON, phoneticComposing),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_5))

        val nineCandidates = phoneticComposing.copy(candidateCount = 9)
        assertEquals(
            HardwareKeyDecision.CandidateCommit(8),
            controller.onKeyDown(KeyEvent.KEYCODE_9, KeyEvent.META_ALT_LEFT_ON, nineCandidates),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_9))

        // Digit beyond candidateCount falls back to normal typing (or PassThrough for Alt+digit)
        assertEquals(
            HardwareKeyDecision.PhoneticChar('6'),
            controller.onKeyDown(KeyEvent.KEYCODE_6, 0, phoneticComposing),
        )
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_6, KeyEvent.META_ALT_LEFT_ON, phoneticComposing),
        )

        // Shift+1 is '!' punctuation, not CandidateCommit(0)
        assertEquals(
            HardwareKeyDecision.CommitText("!"),
            controller.onKeyDown(KeyEvent.KEYCODE_1, KeyEvent.META_SHIFT_ON, phoneticComposing),
        )
    }

    @Test
    fun navigationKeysPassThroughWhenNotComposingOrNoCandidates() {
        val controller = HardwareKeyboardController()
        val composingNoCandidates = phoneticIdle.copy(isComposing = true, candidateCount = 0)

        for (ctx in listOf(phoneticIdle, composingNoCandidates)) {
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(KeyEvent.KEYCODE_TAB, 0, ctx))
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, 0, ctx))
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(KeyEvent.KEYCODE_DPAD_UP, 0, ctx))
        }

        // Escape cancels composing even if candidateCount is 0, and passes through when idle
        assertEquals(
            HardwareKeyDecision.CancelComposing,
            controller.onKeyDown(KeyEvent.KEYCODE_ESCAPE, 0, composingNoCandidates),
        )
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_ESCAPE, 0, phoneticIdle),
        )
    }

    @Test
    fun numpadDigitsBanglaAndPassThrough() {
        val controller = HardwareKeyboardController()
        val numpads = listOf(
            KeyEvent.KEYCODE_NUMPAD_0 to "০",
            KeyEvent.KEYCODE_NUMPAD_1 to "১",
            KeyEvent.KEYCODE_NUMPAD_2 to "২",
            KeyEvent.KEYCODE_NUMPAD_3 to "৩",
            KeyEvent.KEYCODE_NUMPAD_4 to "৪",
            KeyEvent.KEYCODE_NUMPAD_5 to "৫",
            KeyEvent.KEYCODE_NUMPAD_6 to "৬",
            KeyEvent.KEYCODE_NUMPAD_7 to "৭",
            KeyEvent.KEYCODE_NUMPAD_8 to "৮",
            KeyEvent.KEYCODE_NUMPAD_9 to "৯",
        )
        for ((code, bangla) in numpads) {
            assertEquals(
                HardwareKeyDecision.CommitText(bangla),
                controller.onKeyDown(code, 0, phoneticIdle),
            )
            assertTrue(controller.shouldConsumeKeyUp(code))

            assertEquals(
                HardwareKeyDecision.CommitText(bangla),
                controller.onKeyDown(code, 0, fixedIdle),
            )
            assertTrue(controller.shouldConsumeKeyUp(code))

            // Disabled setting -> PassThrough
            assertEquals(
                HardwareKeyDecision.PassThrough,
                controller.onKeyDown(code, 0, phoneticIdle.copy(numberPadBangla = false)),
            )
            assertFalse(controller.shouldConsumeKeyUp(code))

            // English layout -> PassThrough even when numberPadBangla is true
            assertEquals(
                HardwareKeyDecision.PassThrough,
                controller.onKeyDown(code, 0, englishIdle),
            )
            assertFalse(controller.shouldConsumeKeyUp(code))
        }
    }

    @Test
    fun fixedLayoutHandlesShiftAndAltGr() {
        val controller = HardwareKeyboardController()

        assertEquals(
            HardwareKeyDecision.FixedKey("a", shifted = false, altGr = false),
            controller.onKeyDown(KeyEvent.KEYCODE_A, 0, fixedIdle),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))

        assertEquals(
            HardwareKeyDecision.FixedKey("A", shifted = true, altGr = false),
            controller.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON, fixedIdle),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))

        assertEquals(
            HardwareKeyDecision.FixedKey("a", shifted = false, altGr = true),
            controller.onKeyDown(
                KeyEvent.KEYCODE_A,
                KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON,
                fixedIdle,
            ),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))

        assertEquals(
            HardwareKeyDecision.FixedKey("A", shifted = true, altGr = true),
            controller.onKeyDown(
                KeyEvent.KEYCODE_A,
                KeyEvent.META_SHIFT_ON or KeyEvent.META_ALT_RIGHT_ON,
                fixedIdle,
            ),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))

        assertEquals(
            HardwareKeyDecision.FixedKey("Period", shifted = false, altGr = true),
            controller.onKeyDown(KeyEvent.KEYCODE_PERIOD, KeyEvent.META_ALT_RIGHT_ON, fixedIdle),
        )
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_PERIOD))

        // Left Alt (non-AltGr) passes through
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent.META_ALT_LEFT_ON, fixedIdle),
        )
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))
    }

    @Test
    fun phoneticLayoutHandlesShiftXorCapsLockDigitsAndPunctuation() {
        val controller = HardwareKeyboardController()

        assertEquals(
            HardwareKeyDecision.PhoneticChar('k'),
            controller.onKeyDown(KeyEvent.KEYCODE_K, 0, phoneticIdle),
        )
        assertEquals(
            HardwareKeyDecision.PhoneticChar('T'),
            controller.onKeyDown(KeyEvent.KEYCODE_T, KeyEvent.META_SHIFT_ON, phoneticIdle),
        )
        assertEquals(
            HardwareKeyDecision.PhoneticChar('T'),
            controller.onKeyDown(KeyEvent.KEYCODE_T, KeyEvent.META_CAPS_LOCK_ON, phoneticIdle),
        )
        // Shift + CapsLock cancels case
        assertEquals(
            HardwareKeyDecision.PhoneticChar('t'),
            controller.onKeyDown(
                KeyEvent.KEYCODE_T,
                KeyEvent.META_SHIFT_ON or KeyEvent.META_CAPS_LOCK_ON,
                phoneticIdle,
            ),
        )
        // Digits when not composing (or beyond candidateCount)
        assertEquals(
            HardwareKeyDecision.PhoneticChar('7'),
            controller.onKeyDown(KeyEvent.KEYCODE_7, 0, phoneticIdle),
        )
        assertEquals(
            HardwareKeyDecision.PhoneticChar('7'),
            controller.onKeyDown(KeyEvent.KEYCODE_7, KeyEvent.META_CAPS_LOCK_ON, phoneticIdle),
        )
        // Punctuation commits text
        assertEquals(
            HardwareKeyDecision.CommitText("."),
            controller.onKeyDown(KeyEvent.KEYCODE_PERIOD, 0, phoneticIdle),
        )
        assertEquals(
            HardwareKeyDecision.CommitText(">"),
            controller.onKeyDown(KeyEvent.KEYCODE_PERIOD, KeyEvent.META_SHIFT_ON, phoneticIdle),
        )
        assertEquals(
            HardwareKeyDecision.Backspace,
            controller.onKeyDown(KeyEvent.KEYCODE_DEL, 0, phoneticIdle),
        )
    }

    @Test
    fun editingKeysWorkWhenIdleAndComposingOnBanglaLayouts() {
        val controller = HardwareKeyboardController()
        val composingNoCandidates = phoneticIdle.copy(isComposing = true, candidateCount = 0)
        for (ctx in listOf(phoneticIdle, fixedIdle, composingNoCandidates)) {
            assertEquals(HardwareKeyDecision.Backspace, controller.onKeyDown(KeyEvent.KEYCODE_DEL, 0, ctx))
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_DEL))

            assertEquals(HardwareKeyDecision.Space, controller.onKeyDown(KeyEvent.KEYCODE_SPACE, 0, ctx))
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_SPACE))

            assertEquals(HardwareKeyDecision.Enter, controller.onKeyDown(KeyEvent.KEYCODE_ENTER, 0, ctx))
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_ENTER))

            assertEquals(
                HardwareKeyDecision.Enter,
                controller.onKeyDown(KeyEvent.KEYCODE_NUMPAD_ENTER, 0, ctx),
            )
            assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_NUMPAD_ENTER))
        }
    }

    @Test
    fun englishLayoutPassesTypingThrough() {
        val controller = HardwareKeyboardController()
        for (code in listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER)) {
            assertEquals(HardwareKeyDecision.PassThrough, controller.onKeyDown(code, 0, englishIdle))
            assertFalse(controller.shouldConsumeKeyUp(code))
        }
    }

    @Test
    fun keyUpTrackingMatchesInterceptedKeyDownAndClearsOnceConsumed() {
        val controller = HardwareKeyboardController()

        // Modifier keys alone are never intercepted
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_ON, phoneticIdle),
        )
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_SHIFT_LEFT))

        // Intercepted key consumes exactly one matching keyUp
        assertEquals(
            HardwareKeyDecision.PhoneticChar('a'),
            controller.onKeyDown(KeyEvent.KEYCODE_A, 0, phoneticIdle),
        )
        assertEquals(1, controller.trackedKeyCount())
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_A))
        assertEquals(0, controller.trackedKeyCount())

        // Repeated keyDown followed by single keyUp
        controller.onKeyDown(KeyEvent.KEYCODE_B, 0, phoneticIdle)
        controller.onKeyDown(KeyEvent.KEYCODE_B, 0, phoneticIdle)
        assertTrue(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_B))
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_B))

        // If a later PassThrough occurs for a previously tracked key, tracking is cleared
        controller.onKeyDown(KeyEvent.KEYCODE_C, 0, phoneticIdle)
        assertEquals(
            HardwareKeyDecision.PassThrough,
            controller.onKeyDown(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON, phoneticIdle),
        )
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_C))

        // reset() clears all pending tracked keys
        controller.onKeyDown(KeyEvent.KEYCODE_D, 0, phoneticIdle)
        assertEquals(1, controller.trackedKeyCount())
        controller.reset()
        assertEquals(0, controller.trackedKeyCount())
        assertFalse(controller.shouldConsumeKeyUp(KeyEvent.KEYCODE_D))
    }
}
