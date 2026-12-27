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
    private var isCapsLock = false
    private var isCtrl = false
    private var isAltGr = false

    override fun onCreate() {
        super.onCreate()
        jniBridge = JniBridge.init(this)
        jniBridge.initEngine(filesDir.toString())
        layoutManager = LayoutManager.init(this)
    }

    override fun onCreateInputView(): View {
        val density = resources.displayMetrics.density
        val themed = com.google.android.material.color.DynamicColors.wrapContextIfAvailable(
            android.view.ContextThemeWrapper(this, R.style.Theme_ShantiMobile),
        )
        val containerBg = themed.theme.obtainStyledAttributes(
            intArrayOf(com.google.android.material.R.attr.colorSurfaceContainer),
        ).use { ta ->
            val isNight = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            ta.getColor(0, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
        }

        val container = LinearLayout(themed).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(containerBg)
            // Reserve navigation bar height plus extra clearance for the system
            // dismiss chevron and IME switcher icons.
            val extraBottomPx = (14f * density).toInt()
            setOnApplyWindowInsetsListener { view, insets ->
                val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }
                view.setPadding(0, 0, 0, bottom + extraBottomPx)
                insets
            }
        }

        candidatesView = CandidatesView(themed, null).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            visibility = View.GONE
            setOnCandidateSelectedListener { text: String ->
                commitCandidate(text)
            }
        }

        keyboardView = KeyboardView(themed, null).apply {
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
                override fun onSpaceSwipe(delta: Int) {
                    cycleLayoutOnSwipe(delta)
                }
                override fun onNavigate(direction: NavDirection) {
                    navigateCursor(direction)
                }
                override fun swipeLeft() { swipeGesture() }
                override fun swipeRight() { swipeGesture() }
                override fun swipeUp() { swipeGesture() }
                override fun swipeDown() { swipeGesture() }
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
        resetModifiers()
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
        resetModifiers()
        applySubtypeOrSavedLayout(newSubtype.extraValue)
        updateCandidates()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd,
        )
        // The editor dropped our composing region (hardware delete, select-all,
        // cursor move, field clear). Drop the engine word too, otherwise the
        // next keystroke appends to stale input.
        if (candidatesStart < 0 && candidatesEnd < 0 && jniBridge.getComposing().isNotEmpty()) {
            jniBridge.clearComposing()
            if (::candidatesView.isInitialized) candidatesView.clear()
            updateCandidates()
        }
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
        if (isCtrl && handleCtrlShortcut(keyCode)) {
            isCtrl = false
            keyboardView.setCtrl(false)
            return
        }
        when (keyCode) {
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                isShifted = !isShifted
                keyboardView.setShifted(isShifted)
            }
            KeyEvent.KEYCODE_CAPS_LOCK -> {
                isCapsLock = !isCapsLock
                keyboardView.setCapsLock(isCapsLock)
            }
            KeyEvent.KEYCODE_CTRL_LEFT -> {
                isCtrl = !isCtrl
                keyboardView.setCtrl(isCtrl)
            }
            KeyEvent.KEYCODE_ALT_RIGHT -> {
                isAltGr = !isAltGr
                keyboardView.setAltGr(isAltGr)
            }
            KeyEvent.KEYCODE_ALT_LEFT -> Unit
            KeyEvent.KEYCODE_TAB -> sendTabKey()
            ShantiKeyCodes.EMOJI -> onEmojiToggle()
            KeyEvent.KEYCODE_DEL -> handleBackspace()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> handleEnter()
            KeyEvent.KEYCODE_SPACE -> handleSpace()
            KeyEvent.KEYCODE_LANGUAGE_SWITCH -> switchSubtype()
            else -> {
                val shiftedPunct = if (isShifted) shiftedPunctuationFor(primaryCode) else null
                if (shiftedPunct != null) {
                    handleTextInput(shiftedPunct)
                    return
                }
                val alphaUpper = isShifted != isCapsLock
                val ch = AndroidKeyNames.latinCharFor(primaryCode, shifted = alphaUpper)
                if (ch != null) {
                    handleKeyResult(jniBridge.keyDown("char", ch))
                    clearOneShotShift()
                    updateCandidates()
                } else {
                    val punct = unshiftedPunctuationFor(primaryCode)
                    if (punct != null) {
                        handleTextInput(punct)
                    }
                }
            }
        }
    }

    private fun handleCtrlShortcut(keyCode: Int): Boolean {
        val ic = currentInputConnection ?: return false
        val actionId = when (keyCode) {
            KeyEvent.KEYCODE_C -> android.R.id.copy
            KeyEvent.KEYCODE_V -> android.R.id.paste
            KeyEvent.KEYCODE_X -> android.R.id.cut
            KeyEvent.KEYCODE_A -> android.R.id.selectAll
            KeyEvent.KEYCODE_Z -> android.R.id.undo
            else -> return false
        }
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        ic.performContextMenuAction(actionId)
        updateCandidates()
        return true
    }

    private fun sendTabKey() {
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB))
        updateCandidates()
    }

    /** Phase 2 hook: Emoji picker panel toggled from the Row 5 Emoji key. */
    private fun onEmojiToggle() {
        // Emoji panel UI will be attached in Phase 2.
    }

    private fun navigateCursor(direction: NavDirection) {
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
            updateCandidates()
        }
        val keyCode = when (direction) {
            NavDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            NavDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            NavDirection.UP -> KeyEvent.KEYCODE_DPAD_UP
            NavDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        }
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    /**
     * Spacebar horizontal swipe: finish any live preedit, reset modifiers,
     * and cycle layouts (preferring Android subtypes, falling back to direct
     * layout cycling when only one subtype is enabled).
     */
    private fun cycleLayoutOnSwipe(delta: Int) {
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        resetModifiers()
        val ids = layoutManager.layoutIds + "en_qwerty"
        if (ids.size <= 1) return
        val currentId = if (keyboardView.isShown && SubtypeMapping.isEnglish(currentSubtypeExtra())) {
            "en_qwerty"
        } else {
            layoutManager.currentLayout
        }
        val idx = ids.indexOf(currentId).let { if (it < 0) 0 else it }
        val nextId = ids[(idx + delta + ids.size) % ids.size]
        if (nextId == "en_qwerty") {
            keyboardView.setLayout(DefaultLayouts.QWERTY_LATIN)
        } else {
            layoutManager.select(nextId, persist = true)
            keyboardView.setLayout(layoutManager.buildKeyboardLayout(nextId))
        }
        updateCandidates()
    }

    private fun clearOneShotShift() {
        if (isShifted) {
            isShifted = false
            keyboardView.setShifted(false)
        }
    }

    private fun shiftedPunctuationFor(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_GRAVE -> "~"
        KeyEvent.KEYCODE_1 -> "!"
        KeyEvent.KEYCODE_2 -> "@"
        KeyEvent.KEYCODE_3 -> "#"
        KeyEvent.KEYCODE_4 -> "$"
        KeyEvent.KEYCODE_5 -> "%"
        KeyEvent.KEYCODE_6 -> "^"
        KeyEvent.KEYCODE_7 -> "&"
        KeyEvent.KEYCODE_8 -> "*"
        KeyEvent.KEYCODE_9 -> "("
        KeyEvent.KEYCODE_0 -> ")"
        KeyEvent.KEYCODE_MINUS -> "_"
        KeyEvent.KEYCODE_EQUALS -> "+"
        KeyEvent.KEYCODE_LEFT_BRACKET -> "{"
        KeyEvent.KEYCODE_RIGHT_BRACKET -> "}"
        KeyEvent.KEYCODE_BACKSLASH -> "|"
        KeyEvent.KEYCODE_SEMICOLON -> ":"
        KeyEvent.KEYCODE_APOSTROPHE -> "\""
        KeyEvent.KEYCODE_COMMA -> "<"
        KeyEvent.KEYCODE_PERIOD -> ">"
        KeyEvent.KEYCODE_SLASH -> "?"
        else -> null
    }

    private fun unshiftedPunctuationFor(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_GRAVE -> "`"
        KeyEvent.KEYCODE_MINUS -> "-"
        KeyEvent.KEYCODE_EQUALS -> "="
        KeyEvent.KEYCODE_LEFT_BRACKET -> "["
        KeyEvent.KEYCODE_RIGHT_BRACKET -> "]"
        KeyEvent.KEYCODE_BACKSLASH -> "\\"
        KeyEvent.KEYCODE_SEMICOLON -> ";"
        KeyEvent.KEYCODE_APOSTROPHE -> "'"
        KeyEvent.KEYCODE_COMMA -> ","
        KeyEvent.KEYCODE_PERIOD -> "."
        KeyEvent.KEYCODE_SLASH -> "/"
        else -> null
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
        resetModifiers()
        switchToNextInputMethod(true)
    }

    /** Modifiers are per-word, not per-layout: drop them on a layout change. */
    private fun resetModifiers() {
        isShifted = false
        isCapsLock = false
        isCtrl = false
        isAltGr = false
        keyboardView.setShifted(false)
        keyboardView.setCapsLock(false)
        keyboardView.setCtrl(false)
        keyboardView.setAltGr(false)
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
        clearOneShotShift()
        updateCandidates()
    }

    /** Candidate tap: commit the suggestion and drop the raw phonetic buffer. */
    private fun commitCandidate(text: String) {
        jniBridge.commitText(text)
        jniBridge.clearComposing()
        candidatesView.clear()
        updateCandidates()
    }

    private fun swipeGesture() {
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
