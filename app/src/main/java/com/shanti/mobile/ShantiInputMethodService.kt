package com.shanti.mobile

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.PreferenceManager
import com.shanti.mobile.jni.JniBridge
import com.shanti.mobile.uniffi.ShantiWhisper
import java.util.concurrent.Executors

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
    private lateinit var emojiPanelView: EmojiPanelView
    private lateinit var clipboardPanelView: ClipboardPanelView
    private lateinit var whisperVoiceSheetView: WhisperVoiceSheetView
    private lateinit var inlineClipboardBtn: ImageButton
    private lateinit var inlineMicBtn: ImageButton
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var whisperModelManager: WhisperModelManager
    private lateinit var whisperAudioRecorder: WhisperAudioRecorder
    private var inputContainer: LinearLayout? = null
    private val clipboardHistory = ClipboardHistory()
    private val hardwareKeyboardController = HardwareKeyboardController()
    private val deadKeyComposer = DeadKeyComposer()
    private val whisperExecutor = Executors.newSingleThreadExecutor()
    private var shantiWhisper: ShantiWhisper? = null
    private val voiceSessionId = java.util.concurrent.atomic.AtomicLong(0L)
    private val livePassRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastLiveSampleCount = 0
    @Volatile private var lastLiveTranscript = ""
    private var activePanel = ImePanel.KEYBOARD

    private val liveTranscribeRunnable = object : Runnable {
        override fun run() {
            if (!whisperAudioRecorder.isRecording()) return
            val currentCount = whisperAudioRecorder.sampleCount()
            if (!livePassRunning.get() && currentCount - lastLiveSampleCount >= 12800) {
                val modelFile = whisperModelManager.resolveActiveModelFile(preferredWhisperModel)
                if (modelFile != null) {
                    val samples = whisperAudioRecorder.snapshotSamples()
                    val sessionId = voiceSessionId.get()
                    val langCode = whisperLanguage.code
                    livePassRunning.set(true)
                    lastLiveSampleCount = samples.size
                    whisperExecutor.execute {
                        val result = runCatching {
                            val engine = shantiWhisper ?: ShantiWhisper().also { shantiWhisper = it }
                            engine.transcribe(modelFile.absolutePath, langCode, samples.toList())
                        }
                        livePassRunning.set(false)
                        whisperVoiceSheetView.post {
                            if (sessionId != voiceSessionId.get() || !whisperAudioRecorder.isRecording()) {
                                return@post
                            }
                            val text = result.getOrNull()?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                lastLiveTranscript = text
                                jniBridge.setComposingText(text)
                                whisperVoiceSheetView.setTranscript(text)
                            }
                        }
                    }
                }
            }
            whisperVoiceSheetView.postDelayed(this, 1200L)
        }
    }

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClip()
    }

    private enum class ImePanel { KEYBOARD, EMOJI, CLIPBOARD, VOICE }

    private var colorOnSurface = 0xFF1D1B20.toInt()
    private var colorPrimaryContainer = 0xFFEADDFF.toInt()
    private var colorOnPrimaryContainer = 0xFF21005D.toInt()

    private var currentEditorInfo: EditorInfo? = null
    private var currentCandidates: List<String> = emptyList()
    private var selectedCandidateIndex = -1
    private var showCandidateWindow = true
    private var showSoftWithHardKb = false
    private var hardKbSoftToggledOpen = false
    private var isEnglishActive = false
    private var numberPadBangla = false
    private var voiceEngine = WhisperEngine.WHISPER_OFFLINE
    private var preferredWhisperModel = WhisperModel.SMALL
    private var whisperLanguage = WhisperLanguage.BN
    private var whisperAutoStop = true
    private var cachedSubtypeExtra: String? = null
    private var isShifted = false
    private var isCapsLock = false
    private var isCtrl = false
    private var isAltGr = false

    override fun onCreate() {
        super.onCreate()
        PrefsMigration.migrateIfNeeded(PreferenceManager.getDefaultSharedPreferences(this))
        jniBridge = JniBridge.init(this)
        jniBridge.initEngine(filesDir.toString())
        layoutManager = LayoutManager.init(this)
        whisperModelManager = WhisperModelManager(noBackupFilesDir)
        whisperAudioRecorder = WhisperAudioRecorder(this)
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.addPrimaryClipChangedListener(clipChangedListener)
        captureCurrentClip()
    }

    override fun onCreateInputView(): View {
        val density = resources.displayMetrics.density
        val themed = com.google.android.material.color.DynamicColors.wrapContextIfAvailable(
            android.view.ContextThemeWrapper(this, R.style.Theme_ShantiMobile),
        )
        val isNight = (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val containerBg: Int
        val barBg: Int
        val outlineColor: Int
        themed.theme.obtainStyledAttributes(
            intArrayOf(
                com.google.android.material.R.attr.colorSurfaceContainer,
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                com.google.android.material.R.attr.colorOutline,
                com.google.android.material.R.attr.colorOnSurface,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
            ),
        ).use { ta ->
            containerBg = ta.getColor(0, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
            barBg = ta.getColor(1, if (isNight) 0xFF2B2930.toInt() else 0xFFECE6F0.toInt())
            outlineColor = ta.getColor(2, 0xFF49454F.toInt())
            colorOnSurface = ta.getColor(3, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            colorPrimaryContainer = ta.getColor(4, if (isNight) 0xFF4F378B.toInt() else 0xFFEADDFF.toInt())
            colorOnPrimaryContainer = ta.getColor(5, if (isNight) 0xFFEADDFF.toInt() else 0xFF21005D.toInt())
        }

        val extraBottomPx = (14f * density).toInt()
        val navBarResId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val rawNavBarPx = if (navBarResId > 0) resources.getDimensionPixelSize(navBarResId) else 0
        val fallbackNavBarPx = if (rawNavBarPx > 0) rawNavBarPx else (24f * density).toInt()

        val container = LinearLayout(themed).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(containerBg)
            // Reserve navigation bar height immediately before first insets dispatch,
            // plus extra clearance for the system dismiss chevron and IME switcher.
            setPadding(0, 0, 0, fallbackNavBarPx + extraBottomPx)
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                val gestureBottom = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
                val bottom = maxOf(navBottom, gestureBottom)
                view.setPadding(0, 0, 0, bottom + extraBottomPx)
                insets
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    ViewCompat.requestApplyInsets(v)
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            })
        }
        inputContainer = container
        container.post { ViewCompat.requestApplyInsets(container) }

        // Single inline suggestion bar: Candidates + Clipboard + Mic (no separate topbar).
        val topBar = LinearLayout(themed).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(barBg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            minimumHeight = (40f * density).toInt()
        }

        candidatesView = CandidatesView(themed, null).apply {
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
            setOnCandidateSelectedListener { text: String ->
                commitCandidate(text)
            }
        }

        val divider = View(themed).apply {
            setBackgroundColor(outlineColor)
            layoutParams = LinearLayout.LayoutParams(
                (1f * density).toInt().coerceAtLeast(1),
                (20f * density).toInt(),
            ).apply {
                marginStart = (4f * density).toInt()
                marginEnd = (2f * density).toInt()
            }
        }

        inlineClipboardBtn = ImageButton(themed).apply {
            setImageResource(R.drawable.ic_clipboard)
            setColorFilter(colorOnSurface)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Clipboard"
            layoutParams = LinearLayout.LayoutParams(
                (36f * density).toInt(),
                (40f * density).toInt(),
            )
            setOnClickListener { togglePanel(ImePanel.CLIPBOARD) }
        }

        inlineMicBtn = ImageButton(themed).apply {
            setImageResource(R.drawable.ic_mic)
            setColorFilter(colorOnSurface)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Voice typing"
            layoutParams = LinearLayout.LayoutParams(
                (34f * density).toInt(),
                (40f * density).toInt(),
            )
            setOnClickListener {
                if (voiceEngine == WhisperEngine.WHISPER_OFFLINE) {
                    if (activePanel == ImePanel.VOICE && whisperAudioRecorder.isRecording()) {
                        stopWhisperRecording()
                    } else {
                        togglePanel(ImePanel.VOICE)
                    }
                } else {
                    launchVoiceInput()
                }
            }
        }

        val inlineSettingsBtn = ImageButton(themed).apply {
            setImageResource(R.drawable.ic_settings)
            setColorFilter(colorOnSurface)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Keyboard settings"
            layoutParams = LinearLayout.LayoutParams(
                (34f * density).toInt(),
                (40f * density).toInt(),
            ).apply { marginEnd = (2f * density).toInt() }
            setOnClickListener { openSettings() }
        }

        topBar.addView(candidatesView)
        topBar.addView(divider)
        topBar.addView(inlineClipboardBtn)
        topBar.addView(inlineMicBtn)
        topBar.addView(inlineSettingsBtn)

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
                override fun onEnterRepeat() {
                    commitDirectText("\n")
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

        val panelHeightPx = (226f * density).toInt()
        emojiPanelView = EmojiPanelView(themed).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                panelHeightPx,
            )
            visibility = View.GONE
            setCallbacks(
                onSelect = { emoji -> commitDirectText(emoji) },
                onBackspace = { handleBackspace() },
                onClose = { showPanel(ImePanel.KEYBOARD) },
            )
        }

        clipboardPanelView = ClipboardPanelView(themed).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                panelHeightPx,
            )
            visibility = View.GONE
            setCallbacks(
                onPaste = { text ->
                    commitDirectText(text)
                    showPanel(ImePanel.KEYBOARD)
                },
                onPin = { id ->
                    clipboardHistory.togglePin(id)
                    render(clipboardHistory.items())
                },
                onDelete = { id ->
                    clipboardHistory.remove(id)
                    render(clipboardHistory.items())
                },
                onClose = { showPanel(ImePanel.KEYBOARD) },
            )
        }

        whisperVoiceSheetView = WhisperVoiceSheetView(themed).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                panelHeightPx,
            )
            visibility = View.GONE
            setCallbacks(
                onToggleRecord = { toggleWhisperRecording() },
                onCycleLanguage = { cycleWhisperLanguage() },
                onCancel = { cancelWhisperVoice() },
                onInsert = { text -> commitVoiceTextAndClose(text) },
                onOpenModels = { openSettings(ShantiSettingsActivity.SECTION_WHISPER_MODELS) },
            )
        }

        container.addView(topBar)
        container.addView(keyboardView)
        container.addView(emojiPanelView)
        container.addView(clipboardPanelView)
        container.addView(whisperVoiceSheetView)
        return container
    }

    override fun onCreateCandidatesView(): View? = null

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        currentEditorInfo = attribute
        hardwareKeyboardController.reset()
        cancelDeadKey(clearComposing = false)
        jniBridge.setInputConnection(currentInputConnection)
        applyPreferences()
        applySubtypeOrSavedLayout()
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
        keyboardView.setNumberPad(inputClass == EditorInfo.TYPE_CLASS_NUMBER)

        jniBridge.setInputConnection(currentInputConnection)
        applyPreferences()
        showPanel(ImePanel.KEYBOARD)
        cancelDeadKey(clearComposing = false)
        resetModifiers()
        applySubtypeOrSavedLayout()
        updateCandidates()
        inputContainer?.let { container ->
            ViewCompat.requestApplyInsets(container)
            container.post { ViewCompat.requestApplyInsets(container) }
        }
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        cachedSubtypeExtra = newSubtype.extraValue
        if (!::keyboardView.isInitialized) return
        cancelDeadKey()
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
        if (candidatesStart < 0 && candidatesEnd < 0) {
            if (deadKeyComposer.isArmed()) {
                deadKeyComposer.cancel()
            }
            if (jniBridge.getComposing().isNotEmpty()) {
                jniBridge.clearComposing()
                if (::candidatesView.isInitialized) candidatesView.clear()
                updateCandidates()
            }
        }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        hardwareKeyboardController.reset()
        cancelDeadKey()
        if (::whisperVoiceSheetView.isInitialized) {
            whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
        }
        if (::whisperAudioRecorder.isInitialized && whisperAudioRecorder.isRecording()) {
            voiceSessionId.incrementAndGet()
            whisperAudioRecorder.stop()
        }
        lastLiveTranscript = ""
        jniBridge.finishComposing()
        jniBridge.clearComposing()
        currentCandidates = emptyList()
        selectedCandidateIndex = -1
        if (::candidatesView.isInitialized) {
            candidatesView.clear()
        }
    }

    private fun applyPreferences() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        showCandidateWindow = prefs.getBoolean("show_candidate_window", true)
        showSoftWithHardKb = prefs.getBoolean("show_soft_with_hard_kb", false)
        numberPadBangla = prefs.getBoolean("number_pad", false)

        voiceEngine = WhisperEngine.fromId(
            prefs.getString("voice_engine", WhisperEngine.WHISPER_OFFLINE.id),
        )
        preferredWhisperModel = WhisperModel.fromId(
            prefs.getString("whisper_model", WhisperModel.SMALL.id),
        ) ?: WhisperModel.SMALL
        whisperLanguage = WhisperLanguage.fromCode(
            prefs.getString("whisper_language", WhisperLanguage.BN.code),
        )
        whisperAutoStop = prefs.getBoolean("whisper_auto_stop", true)

        val orientation = if (prefs.getString("candidate_orientation", "horizontal") == "vertical") {
            CandidatesView.Orientation.VERTICAL
        } else {
            CandidatesView.Orientation.HORIZONTAL
        }
        if (::candidatesView.isInitialized) {
            candidatesView.setOrientation(orientation)
        }

        val joystickConfig = JoystickConfig(
            diagonal = prefs.getBoolean("joystick_diagonal", true),
            pressureSensitivity = when (prefs.getString("joystick_pressure_sensitivity", "medium")) {
                "off" -> PressureSensitivity.OFF
                "low" -> PressureSensitivity.LOW
                "high" -> PressureSensitivity.HIGH
                else -> PressureSensitivity.MEDIUM
            },
            deadzoneDp = prefs.getString("joystick_deadzone", "10")
                ?.toFloatOrNull()
                ?: JoystickNav.DEADZONE_DP,
            speedCurve = when (prefs.getString("joystick_speed", "balanced")) {
                "gentle" -> SpeedCurve.GENTLE
                "fast" -> SpeedCurve.FAST
                else -> SpeedCurve.BALANCED
            },
        )
        val keySoundEnabled = prefs.getBoolean("key_sound", true)
        val keyRepeatEnabled = prefs.getBoolean("key_repeat_enabled", true)
        val keyRepeatDelayMs = prefs.getString("key_repeat_delay", "400")?.toLongOrNull() ?: 400L
        val keyRepeatIntervalMs = prefs.getString("key_repeat_interval", "75")?.toLongOrNull() ?: 75L
        if (::keyboardView.isInitialized) {
            keyboardView.setJoystickConfig(joystickConfig)
            keyboardView.setKeySoundEnabled(keySoundEnabled)
            keyboardView.setKeyRepeatConfig(keyRepeatEnabled, keyRepeatDelayMs, keyRepeatIntervalMs)
        }
        jniBridge.setSetting("general", "auto_vowel_form", prefs.getBoolean("auto_vowel_form", true).toString())
        jniBridge.setSetting("general", "auto_chandra_position", prefs.getBoolean("auto_chandra_position", true).toString())
        jniBridge.setSetting("general", "old_reph", prefs.getBoolean("old_reph", false).toString())
        jniBridge.setSetting("general", "traditional_kar_joining", prefs.getBoolean("traditional_kar_joining", false).toString())
        jniBridge.setSetting("general", "kar_order", prefs.getString("kar_order", "modern") ?: "modern")
    }

    /**
     * Pick the active layout from saved preferences, falling back to the
     * current IME subtype only on explicit subtype changes or first launch.
     *
     * [extraOverride] is passed by the subtype-change callback because the
     * InputMethodManager may still report the previous subtype mid-callback.
     */
    private fun applySubtypeOrSavedLayout(extraOverride: String? = null) {
        val extra = extraOverride ?: currentSubtypeExtra()
        val explicitSubtypeChange = extraOverride != null
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val savedActive = prefs.getString(ActiveLayoutResolver.PREF_ACTIVE_LAYOUT, null)
        val savedLayout = prefs.getString("layout", null)
        val resolvedId = ActiveLayoutResolver.resolve(
            savedActive = savedActive,
            savedLayout = savedLayout,
            subtypeExtra = extra,
            explicitSubtypeChange = explicitSubtypeChange,
        )

        if (resolvedId == "en_qwerty") {
            isEnglishActive = true
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            currentCandidates = emptyList()
            selectedCandidateIndex = -1
            if (::candidatesView.isInitialized) candidatesView.clear()
            if (::keyboardView.isInitialized) keyboardView.setLayout(DefaultLayouts.QWERTY_LATIN)
        } else {
            isEnglishActive = false
            layoutManager.select(resolvedId, persist = explicitSubtypeChange)
            if (::keyboardView.isInitialized) {
                keyboardView.setLayout(layoutManager.buildKeyboardLayout(layoutManager.currentLayout))
            }
        }

        if (explicitSubtypeChange) {
            prefs.edit()
                .putString(ActiveLayoutResolver.PREF_ACTIVE_LAYOUT, resolvedId)
                .apply()
        }
    }

    private fun currentSubtypeExtra(): String? {
        // InputMethodManager.getCurrentInputMethodSubtype exists since API 11.
        return getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.currentInputMethodSubtype
            ?.extraValue
            ?: cachedSubtypeExtra
    }

    private fun onKeyTap(primaryCode: Int, keyCode: Int) {
        if (isCtrl && keyCode !in CTRL_PASSTHROUGH_MODIFIERS) {
            handleCtrlShortcut(keyCode)
            isCtrl = false
            keyboardView.setCtrl(false)
            clearOneShotShift()
            updateCandidates()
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
                    commitDirectText(shiftedPunct)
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
                        commitDirectText(punct)
                    }
                }
            }
        }
    }

    private fun handleCtrlShortcut(keyCode: Int) {
        cancelDeadKey()
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        val ic = currentInputConnection ?: return
        when (PcShortcuts.resolveCtrlAction(keyCode, isShifted)) {
            CtrlAction.COPY -> ic.performContextMenuAction(android.R.id.copy)
            CtrlAction.CUT -> ic.performContextMenuAction(android.R.id.cut)
            CtrlAction.PASTE -> ic.performContextMenuAction(android.R.id.paste)
            CtrlAction.SELECT_ALL -> ic.performContextMenuAction(android.R.id.selectAll)
            CtrlAction.UNDO -> ic.performContextMenuAction(android.R.id.undo)
            CtrlAction.REDO -> ic.performContextMenuAction(android.R.id.redo)
            CtrlAction.DELETE_WORD -> {
                val before = ic.getTextBeforeCursor(256, 0)?.toString().orEmpty()
                val count = PcShortcuts.previousWordCodePoints(before)
                if (count > 0) {
                    ic.deleteSurroundingTextInCodePoints(count, 0)
                }
            }
            CtrlAction.FORWARD_CTRL_KEY -> {
                val now = SystemClock.uptimeMillis()
                var ctrlMeta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
                if (isShifted) {
                    ctrlMeta = ctrlMeta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
                }
                ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, ctrlMeta))
                ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, ctrlMeta))
            }
        }
    }

    private fun sendTabKey() {
        if (deadKeyComposer.isArmed()) {
            jniBridge.commitText(deadKeyComposer.resolve(" "))
        }
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
        }
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB))
        updateCandidates()
    }

    /** Toggle the Row 5 Emoji panel inside the IME frame. */
    private fun onEmojiToggle() {
        togglePanel(ImePanel.EMOJI)
    }

    private fun togglePanel(target: ImePanel) {
        val next = if (activePanel == target) ImePanel.KEYBOARD else target
        showPanel(next)
    }

    private fun showPanel(panel: ImePanel) {
        val previous = activePanel
        activePanel = panel
        if (previous == ImePanel.VOICE && panel != ImePanel.VOICE) {
            if (::whisperVoiceSheetView.isInitialized) {
                whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
            }
            if (::whisperAudioRecorder.isInitialized && whisperAudioRecorder.isRecording()) {
                voiceSessionId.incrementAndGet()
                whisperAudioRecorder.stop()
                lastLiveTranscript = ""
                jniBridge.setComposingText("")
                jniBridge.finishComposing()
                if (::whisperVoiceSheetView.isInitialized) {
                    whisperVoiceSheetView.setTranscript("")
                    whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.IDLE)
                }
            }
        }
        if (!::keyboardView.isInitialized) return
        if (panel == ImePanel.CLIPBOARD) {
            captureCurrentClip()
            clipboardPanelView.render(clipboardHistory.items())
        }
        if (panel == ImePanel.VOICE) {
            refreshWhisperSheet()
            if (whisperAudioRecorder.hasPermission() &&
                whisperModelManager.resolveActiveModelFile(preferredWhisperModel) != null &&
                !whisperAudioRecorder.isRecording()
            ) {
                startWhisperRecording()
            }
        }
        val showKeyboard = panel == ImePanel.KEYBOARD &&
            (!isHardKeyboardConnected() || showSoftWithHardKb || hardKbSoftToggledOpen)
        keyboardView.visibility = if (showKeyboard) View.VISIBLE else View.GONE
        emojiPanelView.visibility = if (panel == ImePanel.EMOJI) View.VISIBLE else View.GONE
        clipboardPanelView.visibility = if (panel == ImePanel.CLIPBOARD) View.VISIBLE else View.GONE
        whisperVoiceSheetView.visibility = if (panel == ImePanel.VOICE) View.VISIBLE else View.GONE
        if (::inlineClipboardBtn.isInitialized) {
            val active = panel == ImePanel.CLIPBOARD
            inlineClipboardBtn.setBackgroundColor(
                if (active) colorPrimaryContainer else android.graphics.Color.TRANSPARENT,
            )
            inlineClipboardBtn.setColorFilter(if (active) colorOnPrimaryContainer else colorOnSurface)
        }
        if (::inlineMicBtn.isInitialized) {
            val active = panel == ImePanel.VOICE
            inlineMicBtn.setBackgroundColor(
                if (active) colorPrimaryContainer else android.graphics.Color.TRANSPARENT,
            )
            inlineMicBtn.setColorFilter(if (active) colorOnPrimaryContainer else colorOnSurface)
        }
        if (isHardKeyboardConnected()) {
            updateInputViewShown()
        }
    }

    private fun captureCurrentClip() {
        val clip = runCatching { clipboardManager.primaryClip }.getOrNull() ?: return
        if (clip.itemCount <= 0) return
        val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        if (text.isNotBlank()) clipboardHistory.add(text)
    }

    private fun openSettings(section: String? = null) {
        val intent = Intent(this, ShantiSettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (section != null) {
                putExtra(ShantiSettingsActivity.EXTRA_OPEN_SECTION, section)
            }
        }
        startActivity(intent)
    }

    /** Switch to the system voice input IME if enabled, else open recognizer picker. */
    private fun launchVoiceInput() {
        val imm = getSystemService(InputMethodManager::class.java) ?: return
        val voiceIme = imm.enabledInputMethodList.firstOrNull { info ->
            info.serviceName.contains("Voice", ignoreCase = true)
        }
        if (voiceIme != null) {
            switchInputMethod(voiceIme.id)
            return
        }
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun refreshWhisperSheet() {
        if (!::whisperVoiceSheetView.isInitialized) return
        val modelFile = whisperModelManager.resolveActiveModelFile(preferredWhisperModel)
        val badgeModel = WhisperModel.fromFileName(modelFile?.name) ?: preferredWhisperModel
        val badgeSuffix = if (modelFile != null) "Offline" else "No model"
        whisperVoiceSheetView.setModelAvailable(modelFile != null)
        whisperVoiceSheetView.setModelBadge("${badgeModel.badgeLabel} · $badgeSuffix")
        whisperVoiceSheetView.setLanguage(whisperLanguage)
        if (!whisperAudioRecorder.isRecording()) {
            whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.IDLE)
        }
        if (modelFile != null) {
            whisperExecutor.execute {
                runCatching {
                    (shantiWhisper ?: ShantiWhisper().also { shantiWhisper = it })
                        .preload(modelFile.absolutePath)
                }
            }
        }
    }

    private fun toggleWhisperRecording() {
        if (whisperAudioRecorder.isRecording()) {
            stopWhisperRecording()
        } else {
            startWhisperRecording()
        }
    }

    private fun startWhisperRecording() {
        if (whisperAudioRecorder.isRecording()) return
        if (!whisperAudioRecorder.hasPermission()) {
            whisperVoiceSheetView.setState(
                WhisperVoiceSheetView.VoiceState.ERROR,
                "Grant Microphone permission in Settings",
            )
            return
        }
        val modelFile = whisperModelManager.resolveActiveModelFile(preferredWhisperModel)
        if (modelFile == null) {
            whisperVoiceSheetView.setModelAvailable(false)
            whisperVoiceSheetView.setState(
                WhisperVoiceSheetView.VoiceState.ERROR,
                "No offline model installed - tap Models to download or import",
            )
            return
        }
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            if (::candidatesView.isInitialized) candidatesView.clear()
        }
        val sessionId = voiceSessionId.incrementAndGet()
        lastLiveSampleCount = 0
        lastLiveTranscript = ""
        livePassRunning.set(false)
        whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
        whisperVoiceSheetView.setTranscript("")

        val started = whisperAudioRecorder.start(
            onAmplitude = { rms -> whisperVoiceSheetView.updateAmplitude(rms) },
            silenceAutoStopMs = if (whisperAutoStop) 1800L else 0L,
            onSilenceAutoStop = {
                whisperVoiceSheetView.post {
                    if (sessionId == voiceSessionId.get()) {
                        stopWhisperRecording()
                    }
                }
            },
            onError = { err ->
                whisperVoiceSheetView.post {
                    if (sessionId == voiceSessionId.get()) {
                        whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
                        whisperVoiceSheetView.setState(
                            WhisperVoiceSheetView.VoiceState.ERROR,
                            err.message ?: "Voice input unavailable",
                        )
                    }
                }
            },
        )
        if (started) {
            whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.LISTENING, "Live typing...")
            whisperVoiceSheetView.postDelayed(liveTranscribeRunnable, 1200L)
        }
    }

    private fun stopWhisperRecording() {
        whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
        val sessionId = voiceSessionId.incrementAndGet()
        val samples = whisperAudioRecorder.stop()
        if (samples.isEmpty()) {
            lastLiveTranscript = ""
            jniBridge.setComposingText("")
            jniBridge.finishComposing()
            whisperVoiceSheetView.setTranscript("")
            whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.IDLE)
            return
        }
        if (samples.size - lastLiveSampleCount < 4800 && lastLiveTranscript.isNotBlank()) {
            commitVoiceTextAndClose(lastLiveTranscript)
            return
        }
        val modelFile = whisperModelManager.resolveActiveModelFile(preferredWhisperModel)
        if (modelFile == null) {
            whisperVoiceSheetView.setModelAvailable(false)
            whisperVoiceSheetView.setState(
                WhisperVoiceSheetView.VoiceState.ERROR,
                "No offline model installed - tap Models to download or import",
            )
            return
        }
        whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.TRANSCRIBING, "Finishing...")
        val langCode = whisperLanguage.code
        whisperExecutor.execute {
            val result = runCatching {
                val engine = shantiWhisper ?: ShantiWhisper().also { shantiWhisper = it }
                engine.transcribe(modelFile.absolutePath, langCode, samples.toList())
            }
            whisperVoiceSheetView.post {
                if (sessionId != voiceSessionId.get()) return@post
                result.onSuccess { text ->
                    val trimmed = text.trim()
                    if (trimmed.isNotEmpty()) {
                        commitVoiceTextAndClose(trimmed)
                    } else if (lastLiveTranscript.isNotBlank()) {
                        commitVoiceTextAndClose(lastLiveTranscript)
                    } else {
                        lastLiveTranscript = ""
                        jniBridge.setComposingText("")
                        jniBridge.finishComposing()
                        whisperVoiceSheetView.setTranscript("")
                        whisperVoiceSheetView.setState(
                            WhisperVoiceSheetView.VoiceState.IDLE,
                            "No speech detected",
                        )
                        showPanel(ImePanel.KEYBOARD)
                    }
                }.onFailure { err ->
                    if (lastLiveTranscript.isNotBlank()) {
                        commitVoiceTextAndClose(lastLiveTranscript)
                    } else {
                        jniBridge.setComposingText("")
                        jniBridge.finishComposing()
                        whisperVoiceSheetView.setState(
                            WhisperVoiceSheetView.VoiceState.ERROR,
                            err.message ?: "Transcription failed",
                        )
                    }
                }
            }
        }
    }

    private fun commitVoiceTextAndClose(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            jniBridge.commitText("$trimmed ")
            jniBridge.clearComposing()
        }
        lastLiveTranscript = ""
        whisperVoiceSheetView.setTranscript("")
        whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.IDLE)
        showPanel(ImePanel.KEYBOARD)
    }

    private fun cycleWhisperLanguage() {
        whisperLanguage = whisperLanguage.next()
        whisperVoiceSheetView.setLanguage(whisperLanguage)
        PreferenceManager.getDefaultSharedPreferences(this)
            .edit()
            .putString("whisper_language", whisperLanguage.code)
            .apply()
    }

    private fun cancelWhisperVoice() {
        voiceSessionId.incrementAndGet()
        whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
        if (whisperAudioRecorder.isRecording()) {
            whisperAudioRecorder.stop()
        }
        lastLiveTranscript = ""
        jniBridge.setComposingText("")
        jniBridge.finishComposing()
        whisperVoiceSheetView.setTranscript("")
        whisperVoiceSheetView.setState(WhisperVoiceSheetView.VoiceState.IDLE)
        showPanel(ImePanel.KEYBOARD)
    }

    private fun navigateCursor(direction: NavDirection) {
        cancelDeadKey()
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            candidatesView.clear()
            updateCandidates()
        }
        val ic = currentInputConnection ?: return
        val codes = when (direction) {
            NavDirection.LEFT -> listOf(KeyEvent.KEYCODE_DPAD_LEFT)
            NavDirection.RIGHT -> listOf(KeyEvent.KEYCODE_DPAD_RIGHT)
            NavDirection.UP -> listOf(KeyEvent.KEYCODE_DPAD_UP)
            NavDirection.DOWN -> listOf(KeyEvent.KEYCODE_DPAD_DOWN)
            NavDirection.UP_LEFT -> listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT)
            NavDirection.UP_RIGHT -> listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
            NavDirection.DOWN_LEFT -> listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
            NavDirection.DOWN_RIGHT -> listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        val meta = PcShortcuts.navMetaState(isCtrl, isShifted)
        val now = SystemClock.uptimeMillis()
        for (keyCode in codes) {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
        }
    }

    /**
     * Spacebar horizontal swipe: finish any live preedit, reset modifiers,
     * and cycle layouts (preferring Android subtypes, falling back to direct
     * layout cycling when only one subtype is enabled).
     */
    private fun cycleLayoutOnSwipe(delta: Int) {
        cancelDeadKey()
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            if (::candidatesView.isInitialized) candidatesView.clear()
        }
        resetModifiers()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val enabled = EnabledLayouts.load(prefs)
        val ids = EnabledLayouts.filterCycleList(layoutManager.layoutIds + "en_qwerty", enabled)
        if (ids.size <= 1) return
        val currentId = if (isEnglishActive) {
            "en_qwerty"
        } else {
            layoutManager.currentLayout
        }
        val idx = ids.indexOf(currentId).let { if (it < 0) 0 else it }
        val nextId = ids[(idx + delta + ids.size) % ids.size]
        if (nextId == "en_qwerty") {
            isEnglishActive = true
            if (::keyboardView.isInitialized) keyboardView.setLayout(DefaultLayouts.QWERTY_LATIN)
        } else {
            isEnglishActive = false
            layoutManager.select(nextId, persist = true)
            if (::keyboardView.isInitialized) keyboardView.setLayout(layoutManager.buildKeyboardLayout(nextId))
        }
        prefs.edit()
            .putString(ActiveLayoutResolver.PREF_ACTIVE_LAYOUT, nextId)
            .apply()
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
        cancelDeadKey()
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

    private fun cancelDeadKey(clearComposing: Boolean = true) {
        if (!deadKeyComposer.isArmed()) return
        deadKeyComposer.cancel()
        if (clearComposing) {
            jniBridge.setComposingText("")
            jniBridge.finishComposing()
        }
    }

    private fun handleBackspace() {
        if (deadKeyComposer.isArmed()) {
            cancelDeadKey()
            updateCandidates()
            return
        }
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
        if (isEnglishActive && deadKeyComposer.isArmed()) {
            jniBridge.commitText(deadKeyComposer.resolve(" "))
            clearOneShotShift()
            updateCandidates()
            return
        }
        if (isShifted) {
            handleKeyResult(jniBridge.keyDown("return"))
            jniBridge.commitText("\n")
            clearOneShotShift()
            updateCandidates()
            return
        }
        handleKeyResult(jniBridge.keyDown("space"))
        jniBridge.commitText(" ")
        updateCandidates()
    }

    private fun handleEnter() {
        if (deadKeyComposer.isArmed()) {
            jniBridge.commitText(deadKeyComposer.resolve(" "))
        }
        handleKeyResult(jniBridge.keyDown("return"))

        if (isShifted) {
            jniBridge.commitText("\n")
            clearOneShotShift()
            updateCandidates()
            return
        }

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

    /** Commit direct text (emoji, clipboard, voice, punctuation) bypassing fixed-layout transforms. */
    private fun commitDirectText(text: String) {
        if (deadKeyComposer.isArmed()) {
            jniBridge.commitText(deadKeyComposer.resolve(text))
            clearOneShotShift()
            updateCandidates()
            return
        }
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
        }
        jniBridge.commitText(text)
        clearOneShotShift()
        updateCandidates()
    }

    /** Text from a direct-output (Latin/Arabic) or fixed Bangla layout key. */
    private fun handleTextInput(text: String) {
        if (!isEnglishActive &&
            !layoutManager.isPhonetic(layoutManager.currentLayout) &&
            layoutManager.currentLayout != "Arabic_Standard"
        ) {
            handleKeyResult(jniBridge.pushFixedText(text))
            clearOneShotShift()
            return
        }
        if (isEnglishActive && isAltGr && DeadKeyComposer.isDeadKey(text)) {
            if (deadKeyComposer.isArmed()) {
                jniBridge.commitText(deadKeyComposer.resolve(" "))
            }
            deadKeyComposer.arm(text)
            jniBridge.setComposingText(text)
            isAltGr = false
            keyboardView.setAltGr(false)
            clearOneShotShift()
            return
        }
        commitDirectText(text)
    }

    /** Candidate tap: commit the suggestion and drop the raw phonetic buffer. */
    private fun commitCandidate(text: String) {
        jniBridge.commitText(text)
        jniBridge.clearComposing()
        currentCandidates = emptyList()
        selectedCandidateIndex = -1
        if (::candidatesView.isInitialized) candidatesView.clear()
        updateCandidates()
    }

    private fun swipeGesture() {
        updateCandidates()
    }

    private fun updateCandidates() {
        val candidates = if (showCandidateWindow) jniBridge.getCandidates() else emptyList()
        currentCandidates = candidates
        selectedCandidateIndex = -1
        if (!::candidatesView.isInitialized) return
        if (candidates.isEmpty()) {
            candidatesView.clear()
        } else {
            candidatesView.showCandidates(candidates)
        }
    }

    private fun moveSelectedCandidate(delta: Int) {
        if (currentCandidates.isEmpty()) return
        selectedCandidateIndex = if (selectedCandidateIndex < 0) {
            if (delta > 0) 0 else currentCandidates.lastIndex
        } else {
            (selectedCandidateIndex + delta).coerceIn(0, currentCandidates.lastIndex)
        }
        if (::candidatesView.isInitialized) {
            candidatesView.setSelectedIndex(selectedCandidateIndex)
        }
    }

    private fun switchHardwareLayout() {
        cancelDeadKey()
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
            currentCandidates = emptyList()
            selectedCandidateIndex = -1
            if (::candidatesView.isInitialized) candidatesView.clear()
        }
        if (::keyboardView.isInitialized) {
            resetModifiers()
        }
        if (!switchToNextInputMethod(false)) {
            cycleLayoutOnSwipe(1)
        }
    }

    private fun isPasswordVariation(info: EditorInfo?): Boolean {
        val inputType = info?.inputType ?: return false
        val inputClass = inputType and EditorInfo.TYPE_MASK_CLASS
        val variation = inputType and EditorInfo.TYPE_MASK_VARIATION
        return (inputClass == EditorInfo.TYPE_CLASS_TEXT &&
            (variation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (inputClass == EditorInfo.TYPE_CLASS_NUMBER &&
                variation == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (currentInputConnection == null || !::jniBridge.isInitialized || !::layoutManager.isInitialized) {
            return super.onKeyDown(keyCode, event)
        }
        val context = HardwareContext(
            isPhonetic = !isEnglishActive && layoutManager.isPhonetic(layoutManager.currentLayout),
            isEnglish = isEnglishActive,
            isPassword = isPasswordVariation(currentEditorInfo),
            isComposing = jniBridge.getComposing().isNotEmpty(),
            candidateCount = currentCandidates.size,
            numberPadBangla = numberPadBangla,
        )
        return when (val decision = hardwareKeyboardController.onKeyDown(event, context)) {
            HardwareKeyDecision.PassThrough -> super.onKeyDown(keyCode, event)
            HardwareKeyDecision.SwitchLayout -> {
                switchHardwareLayout()
                true
            }
            HardwareKeyDecision.InsertNewline -> {
                handleKeyResult(jniBridge.keyDown("return"))
                jniBridge.commitText("\n")
                updateCandidates()
                true
            }
            HardwareKeyDecision.ToggleLayoutPreview -> {
                hardKbSoftToggledOpen = !hardKbSoftToggledOpen
                updateInputViewShown()
                if (::keyboardView.isInitialized && activePanel == ImePanel.KEYBOARD) {
                    showPanel(ImePanel.KEYBOARD)
                }
                true
            }
            is HardwareKeyDecision.CandidateMove -> {
                moveSelectedCandidate(decision.delta)
                true
            }
            is HardwareKeyDecision.CandidateCommit -> {
                if (decision.index in currentCandidates.indices) {
                    commitCandidate(currentCandidates[decision.index])
                }
                true
            }
            HardwareKeyDecision.CancelComposing -> {
                jniBridge.setComposingText("")
                jniBridge.finishComposing()
                jniBridge.clearComposing()
                currentCandidates = emptyList()
                selectedCandidateIndex = -1
                if (::candidatesView.isInitialized) candidatesView.clear()
                true
            }
            is HardwareKeyDecision.CommitText -> {
                commitDirectText(decision.text)
                true
            }
            is HardwareKeyDecision.PhoneticChar -> {
                handleKeyResult(jniBridge.keyDown("char", decision.ch))
                updateCandidates()
                true
            }
            is HardwareKeyDecision.FixedKey -> {
                val mapped = jniBridge.layoutOutput(
                    layoutManager.currentLayout,
                    decision.keyName,
                    decision.altGr,
                )
                if (mapped.isNotEmpty()) {
                    handleTextInput(mapped)
                } else {
                    val fallback = AndroidKeyNames.latinCharFor(keyCode, shifted = decision.shifted)?.toString()
                    if (fallback != null) {
                        commitDirectText(fallback)
                    }
                }
                true
            }
            HardwareKeyDecision.Backspace -> {
                handleBackspace()
                true
            }
            HardwareKeyDecision.Space -> {
                if (selectedCandidateIndex in currentCandidates.indices) {
                    commitCandidate(currentCandidates[selectedCandidateIndex])
                    jniBridge.commitText(" ")
                } else {
                    handleSpace()
                }
                true
            }
            HardwareKeyDecision.Enter -> {
                if (selectedCandidateIndex in currentCandidates.indices) {
                    commitCandidate(currentCandidates[selectedCandidateIndex])
                } else {
                    handleEnter()
                }
                true
            }
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (hardwareKeyboardController.shouldConsumeKeyUp(keyCode)) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isHardKeyboardConnected(config: Configuration = resources.configuration): Boolean =
        config.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO

    override fun onEvaluateInputViewShown(): Boolean {
        if (!isHardKeyboardConnected()) return true
        return showSoftWithHardKb || hardKbSoftToggledOpen || activePanel != ImePanel.KEYBOARD
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!isHardKeyboardConnected(newConfig)) {
            hardKbSoftToggledOpen = false
        }
        updateInputViewShown()
        if (::keyboardView.isInitialized) {
            showPanel(activePanel)
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        return resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::whisperVoiceSheetView.isInitialized) {
            whisperVoiceSheetView.removeCallbacks(liveTranscribeRunnable)
        }
        if (::whisperAudioRecorder.isInitialized) {
            whisperAudioRecorder.release()
        }
        runCatching { shantiWhisper?.unload() }
        shantiWhisper = null
        whisperExecutor.shutdownNow()
        clipboardManager.removePrimaryClipChangedListener(clipChangedListener)
        // The engine is process-wide and LayoutManager is a process singleton;
        // releasing it here would leave the singleton pointing at an empty
        // engine after the service is recreated. Drop only the connection.
        jniBridge.setInputConnection(null)
    }

    enum class SwipeDirection { Left, Right, Up, Down }

    companion object {
        private val CTRL_PASSTHROUGH_MODIFIERS = setOf(
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CAPS_LOCK,
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_ALT_RIGHT,
            ShantiKeyCodes.EMOJI,
            KeyEvent.KEYCODE_LANGUAGE_SWITCH,
        )
    }
}
