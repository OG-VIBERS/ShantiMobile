package com.shanti.mobile

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodSubtype
import android.widget.LinearLayout
import androidx.preference.PreferenceManager
import com.shanti.mobile.jni.JniBridge

/**
 * ShantiMobile Input Method Service.
 *
 * Extends [InputMethodService] to provide a Bangla keyboard IME on Android.
 * The Rust engine drives transliteration/layout logic through [JniBridge];
 * this class owns all Android IME APIs (input view, inline composing,
 * [InputConnection], [EditorInfo] input-type handling).
 *
 * The suggestion row is the first row inside the input view, above the keys,
 * matching Android keyboard conventions. Desktop-style inline composing is
 * mirrored with [InputConnection.setComposingText].
 */
class ShantiInputMethodService : InputMethodService() {

    private lateinit var jniBridge: JniBridge
    private lateinit var layoutManager: LayoutManager
    private lateinit var keyboardView: KeyboardView
    private lateinit var candidatesView: CandidatesView

    private var currentEditorInfo: EditorInfo? = null
    private var showCandidateWindow = true
    private var cachedSubtypeExtra: String? = null
    private var isShifted = false
    private var isAltGr = false

    override fun onCreate() {
        super.onCreate()
        jniBridge = JniBridge.init(this)
        jniBridge.initEngine(filesDir.toString())
        layoutManager = LayoutManager.init(this)
    }

    override fun onCreateInputView(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // The IME window is edge-to-edge (it draws behind the gesture
            // navigation bar), so reserve the bottom inset here.
            setOnApplyWindowInsetsListener { view, insets ->
                val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }
                view.setPadding(0, 0, 0, bottom)
                insets
            }
        }

        candidatesView = CandidatesView(this, null).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            visibility = View.GONE
            setOnCandidateSelectedListener { text: String ->
                commitCandidate(text)
            }
        }

        keyboardView = KeyboardView(this, null).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnKeyboardActionListener(object : KeyboardView.OnKeyboardActionListener {
                override fun onPress(primaryCode: Int) {}
                override fun onRelease(primaryCode: Int) {}
                override fun onKey(primaryCode: Int, keyCode: Int) {
                    onKeyTap(primaryCode, keyCode)
                }
                override fun onText(text: CharSequence) {
                    handleTextInput(text.toString())
                }
                override fun swipeLeft() { swipeGesture(SwipeDirection.Left) }
                override fun swipeRight() { swipeGesture(SwipeDirection.Right) }
                override fun swipeUp() { swipeGesture(SwipeDirection.Up) }
                override fun swipeDown() { swipeGesture(SwipeDirection.Down) }
            })
        }

        container.addView(candidatesView)
        container.addView(keyboardView)
        return container
    }

    override fun onCreateCandidatesView(): View? = null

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
        keyboardView.setNumberPad(inputClass == EditorInfo.TYPE_CLASS_NUMBER)

        jniBridge.setInputConnection(currentInputConnection)
        applyPreferences()
        applySubtypeOrSavedLayout()
        updateCandidates()
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        cachedSubtypeExtra = newSubtype.extraValue
        if (!::keyboardView.isInitialized) return
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        applySubtypeOrSavedLayout(newSubtype.extraValue)
        updateCandidates()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        jniBridge.finishComposing()
        jniBridge.clearComposing()
        if (::candidatesView.isInitialized) {
            candidatesView.clear()
            candidatesView.visibility = View.GONE
        }
    }

    private fun applyPreferences() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        showCandidateWindow = prefs.getBoolean("show_candidate_window", true)
        val orientation = if (prefs.getString("candidate_orientation", "horizontal") == "vertical") {
            CandidatesView.Orientation.VERTICAL
        } else {
            CandidatesView.Orientation.HORIZONTAL
        }
        candidatesView.setOrientation(orientation)
    }

    /**
     * Pick the active layout from the current IME subtype, falling back to the
     * layout saved in settings. The English subtype uses the built-in Latin
     * QWERTY and never overwrites the stored Bangla layout.
     *
     * [extraOverride] is passed by the subtype-change callback because the
     * InputMethodManager may still report the previous subtype mid-callback.
     */
    private fun applySubtypeOrSavedLayout(extraOverride: String? = null) {
        val extra = extraOverride ?: currentSubtypeExtra()
        if (SubtypeMapping.isEnglish(extra)) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
            keyboardView.setLayout(DefaultLayouts.QWERTY_LATIN)
            return
        }

        val mapped = SubtypeMapping.layoutFor(extra)
        val saved = PreferenceManager.getDefaultSharedPreferences(this)
            .getString("layout", "avrophonetic") ?: "avrophonetic"
        val id = mapped ?: saved
        layoutManager.select(id, persist = mapped != null)
        keyboardView.setLayout(layoutManager.buildKeyboardLayout(layoutManager.currentLayout))
    }

    private fun currentSubtypeExtra(): String? {
        // InputMethodManager.getCurrentInputMethodSubtype exists since API 11.
        return getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.currentInputMethodSubtype
            ?.extraValue
            ?: cachedSubtypeExtra
    }

    private fun onKeyTap(primaryCode: Int, keyCode: Int) {
        when (keyCode) {
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                isShifted = !isShifted
                keyboardView.setShifted(isShifted)
            }
            KeyEvent.KEYCODE_ALT_RIGHT -> {
                isAltGr = !isAltGr
                keyboardView.setAltGr(isAltGr)
            }
            KeyEvent.KEYCODE_DEL -> handleBackspace()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> handleEnter()
            KeyEvent.KEYCODE_SPACE -> handleSpace()
            KeyEvent.KEYCODE_LANGUAGE_SWITCH -> switchSubtype()
            else -> {
                val ch = AndroidKeyNames.latinCharFor(primaryCode)
                if (ch != null) {
                    handleKeyResult(jniBridge.keyDown("char", ch))
                    updateCandidates()
                }
            }
        }
    }

    /**
     * Globe key: accept any live preedit before leaving the subtype, then
     * cycle this IME's enabled subtypes.
     */
    private fun switchSubtype() {
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        switchToNextInputMethod(true)
    }

    /**
     * Apply a key result from the engine:
     *   [KeyResult.COMPOSE] sets the inline preedit,
     *   [KeyResult.COMMIT] commits the returned text,
     *   [KeyResult.CLEAR] ends the preedit,
     *   [KeyResult.NONE] leaves the field alone.
     */
    private fun handleKeyResult(result: KeyResult) {
        when (result.code) {
            KeyResult.COMPOSE -> {
                jniBridge.setComposingText(result.text)
                updateCandidates()
            }
            KeyResult.COMMIT -> {
                jniBridge.commitText(result.text)
                jniBridge.clearComposing()
                updateCandidates()
            }
            KeyResult.CLEAR -> {
                // Do not finish an existing preedit: that would commit the
                // last composing character. Clear the region first.
                jniBridge.setComposingText("")
                jniBridge.finishComposing()
                updateCandidates()
            }
            KeyResult.NONE -> Unit
        }
    }

    private fun handleBackspace() {
        if (jniBridge.getComposing().isNotEmpty()) {
            handleKeyResult(jniBridge.keyDown("backspace"))
        } else {
            deleteBackward()
        }
        updateCandidates()
    }

    /**
     * Delete one user-perceived character from the field. Conjuncts and
     * combining marks are one grapheme cluster but several code points, so
     * the count is converted before calling the code-point API.
     */
    private fun deleteBackward() {
        val ic: InputConnection = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        val count = GraphemeDelete.lastClusterCodePoints(before)
        if (count > 0) {
            ic.deleteSurroundingTextInCodePoints(count, 0)
        }
    }

    private fun handleSpace() {
        handleKeyResult(jniBridge.keyDown("space"))
        jniBridge.commitText(" ")
        updateCandidates()
    }

    private fun handleEnter() {
        handleKeyResult(jniBridge.keyDown("return"))

        val info = currentEditorInfo
        val imeOptions = info?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val multiline = info != null &&
            info.inputType and EditorInfo.TYPE_MASK_CLASS == EditorInfo.TYPE_CLASS_TEXT &&
            info.inputType and EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE != 0

        if (info != null && action != EditorInfo.IME_ACTION_NONE && !noEnterAction && !multiline) {
            currentInputConnection?.performEditorAction(action)
        } else {
            jniBridge.commitText("\n")
        }
        updateCandidates()
    }

    /** Text from a direct-output (Latin) or fixed-layout key. */
    private fun handleTextInput(text: String) {
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
        }
        jniBridge.commitText(text)
        updateCandidates()
    }

    /** Candidate tap: commit the suggestion and drop the raw phonetic buffer. */
    private fun commitCandidate(text: String) {
        jniBridge.commitText(text)
        jniBridge.clearComposing()
        candidatesView.clear()
        updateCandidates()
    }

    private fun swipeGesture(direction: SwipeDirection) {
        // Swipe gestures are handled at Kotlin level; no JNI call needed.
        updateCandidates()
    }

    private fun updateCandidates() {
        if (!::candidatesView.isInitialized) return
        val candidates = if (showCandidateWindow) jniBridge.getCandidates() else emptyList()
        if (candidates.isEmpty()) {
            candidatesView.clear()
            candidatesView.visibility = View.GONE
        } else {
            candidatesView.showCandidates(candidates)
            candidatesView.visibility = View.VISIBLE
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
        // The engine is process-wide and LayoutManager is a process singleton;
        // releasing it here would leave the singleton pointing at an empty
        // engine after the service is recreated. Drop only the connection.
        jniBridge.setInputConnection(null)
    }

    enum class SwipeDirection { Left, Right, Up, Down }
}
