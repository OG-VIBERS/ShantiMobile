package com.shanti.mobile

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.shanti.mobile.jni.JniBridge

/**
 * ShantiMobile Input Method Service.
 *
 * Extends [InputMethodService] to provide a Bangla keyboard IME on Android.
 * The Rust engine drives transliteration/layout logic through [JniBridge];
 * this class owns all Android IME APIs (input view, candidates view,
 * [InputConnection], [EditorInfo] input-type handling).
 */
class ShantiInputMethodService : InputMethodService() {

    private lateinit var jniBridge: JniBridge
    private lateinit var keyboardView: KeyboardView
    private lateinit var candidatesView: CandidatesView

    private var currentEditorInfo: EditorInfo? = null
    private var isShifted = false
    private var isAltGr = false

    override fun onCreate() {
        super.onCreate()
        jniBridge = JniBridge.init(this)
        jniBridge.initEngine(filesDir.toString())
    }

    override fun onCreateInputView(): android.view.View {
        keyboardView = KeyboardView(this, null)
        keyboardView.setOnKeyboardActionListener(object : KeyboardView.OnKeyboardActionListener {
            override fun onPress(primaryCode: Int) {}
            override fun onRelease(primaryCode: Int) {}
            override fun onKey(primaryCode: Int, keyCode: Int) {
                onKeyTap(primaryCode, keyCode)
            }
            override fun onText(text: CharSequence) {
                handleCommitResult(text.toString())
            }
            override fun swipeLeft() { swipeGesture(SwipeDirection.Left) }
            override fun swipeRight() { swipeGesture(SwipeDirection.Right) }
            override fun swipeUp() { swipeGesture(SwipeDirection.Up) }
            override fun swipeDown() { swipeGesture(SwipeDirection.Down) }
        })
        return keyboardView
    }

    override fun onCreateCandidatesView(): android.view.View? {
        candidatesView = CandidatesView(this, null)
        candidatesView.setOnCandidateSelectedListener { text: String ->
            handleCommitResult(text)
        }
        return candidatesView
    }

    override fun onStartInputView(editorInfo: EditorInfo, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        currentEditorInfo = editorInfo
        val inputType = editorInfo.inputType
        val inputClass = inputType and EditorInfo.TYPE_MASK_CLASS
        val inputVariation = inputType and EditorInfo.TYPE_MASK_VARIATION

        keyboardView.setInputType(inputClass, inputVariation)

        // Password fields: hide text in UI, don't store
        if (inputVariation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
            inputVariation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            inputVariation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            inputVariation == EditorInfo.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        ) {
            keyboardView.setPasswordMode(true)
        } else {
            keyboardView.setPasswordMode(false)
        }

        // Numeric fields: show numeric pad
        if (inputClass == EditorInfo.TYPE_CLASS_NUMBER) {
            keyboardView.setNumberPad(true)
        } else {
            keyboardView.setNumberPad(false)
        }

        // Restore previous composing state
        jniBridge.setInputConnection(currentInputConnection)
        val composing = jniBridge.getComposing()
        if (composing.isNotEmpty()) {
            candidatesView.showCandidates(jniBridge.getCandidates())
        }
    }

    private fun onKeyTap(primaryCode: Int, keyCode: Int) {
        when {
            keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                isShifted = !isShifted
                keyboardView.setShifted(isShifted)
            }
            keyCode == KeyEvent.KEYCODE_ALT_RIGHT -> {
                isAltGr = !isAltGr
                keyboardView.setAltGr(isAltGr)
            }
            keyCode == KeyEvent.KEYCODE_DEL -> {
                val result = jniBridge.keyDown("backspace")
                handleKeyResult(result)
            }
            keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                val result = jniBridge.keyDown("return")
                handleKeyResult(result)
            }
            keyCode == KeyEvent.KEYCODE_SPACE -> {
                val result = jniBridge.keyDown("space")
                handleKeyResult(result)
            }
            else -> {
                val ch = primaryCode.toChar()
                if (ch.isLetterOrDigit() || ch.isWhitespace() || ch > ' ' && ch <= '~') {
                    val result = jniBridge.keyDown("char", ch)
                    handleKeyResult(result)
                }
            }
        }
        updateCandidates()
    }

    /**
     * Handle the JNI key result code:
     *   0 = Commit — commit composing text to the input field
     *   1 = Compose — show composing text as candidate
     *   2 = ClearCompose — clear composing state
     *   3 = None — no visible change
     */
    private fun handleKeyResult(result: Int) {
        when (result) {
            0 -> {
                // Commit: send composing text to the application field
                val composing = jniBridge.getComposing()
                if (composing.isNotEmpty()) {
                    jniBridge.commitText(composing)
                }
                jniBridge.clearComposing()
                setCandidatesViewShown(false)
            }
            1 -> {
                // Compose: candidates will be refreshed by updateCandidates()
            }
            2 -> {
                // ClearCompose: clear composing state
                jniBridge.clearComposing()
                setCandidatesViewShown(false)
            }
            3 -> { /* None — no action */ }
        }
    }

    private fun handleCommitResult(text: String) {
        jniBridge.commitText(text)
        jniBridge.clearComposing()
        setCandidatesViewShown(false)
    }

    private fun swipeGesture(direction: SwipeDirection) {
        when (direction) {
            SwipeDirection.Left -> jniBridge.swipeLeft()
            SwipeDirection.Right -> jniBridge.swipeRight()
            SwipeDirection.Up -> jniBridge.swipeUp()
            SwipeDirection.Down -> jniBridge.swipeDown()
        }
        updateCandidates()
    }

    private fun updateCandidates() {
        val candidates = jniBridge.getCandidates()
        if (candidates.isNotEmpty()) {
            candidatesView.showCandidates(candidates)
            setCandidatesViewShown(true)
        } else {
            candidatesView.clear()
            setCandidatesViewShown(false)
        }
    }

    override fun onEvaluateInputViewShown(): Boolean {
        return true
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        return resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
    }

    override fun onDestroy() {
        super.onDestroy()
        jniBridge.release()
    }

    enum class SwipeDirection { Left, Right, Up, Down }
}
