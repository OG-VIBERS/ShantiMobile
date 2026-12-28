package com.shanti.mobile

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import kotlin.math.sin

/**
 * Material You in-IME voice input sheet for on-device Whisper recognition.
 *
 * Layout:
 * - Top bar: language pill (`বাংলা (bn)` / `English (en)` / `Auto`), offline model badge, `Cancel`
 * - Center: live amplitude waveform, status text, scrollable transcript preview
 * - Bottom bar: `Models` shortcut, `Record`/`Stop` primary control, `Insert` button
 */
class WhisperVoiceSheetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    enum class VoiceState {
        IDLE,
        LISTENING,
        TRANSCRIBING,
        READY,
        ERROR,
    }

    private val density = context.resources.displayMetrics.density

    private val surfaceContainerColor: Int
    private val surfaceContainerHighColor: Int
    private val onSurfaceColor: Int
    private val primaryColor: Int
    private val onPrimaryColor: Int
    private val primaryContainerColor: Int
    private val onPrimaryContainerColor: Int
    private val secondaryContainerColor: Int
    private val onSecondaryContainerColor: Int
    private val errorColor: Int
    private val onErrorColor: Int
    private val outlineColor: Int

    private val languagePill: TextView
    private val modelBadge: TextView
    private val cancelButton: TextView
    private val waveformView: AmplitudeWaveformView
    private val statusText: TextView
    private val transcriptText: TextView
    private val modelsButton: TextView
    private val recordButton: TextView
    private val insertButton: TextView

    private var currentLanguage: WhisperLanguage = WhisperLanguage.BN
    private var currentState: VoiceState = VoiceState.IDLE
    private var currentTranscript: String = ""
    private var hasInstalledModel: Boolean = true

    private var onToggleRecordListener: (() -> Unit)? = null
    private var onCycleLanguageListener: (() -> Unit)? = null
    private var onCancelListener: (() -> Unit)? = null
    private var onInsertListener: ((String) -> Unit)? = null
    private var onOpenModelsListener: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        val isNight = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        context.theme.obtainStyledAttributes(
            intArrayOf(
                com.google.android.material.R.attr.colorSurfaceContainer,
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                com.google.android.material.R.attr.colorOnSurface,
                com.google.android.material.R.attr.colorPrimary,
                com.google.android.material.R.attr.colorOnPrimary,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
                com.google.android.material.R.attr.colorError,
                com.google.android.material.R.attr.colorOnError,
                com.google.android.material.R.attr.colorOutline,
            ),
        ).use { ta ->
            surfaceContainerColor = ta.getColor(0, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
            surfaceContainerHighColor = ta.getColor(1, if (isNight) 0xFF2B2930.toInt() else 0xFFECE6F0.toInt())
            onSurfaceColor = ta.getColor(2, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            primaryColor = ta.getColor(3, if (isNight) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt())
            onPrimaryColor = ta.getColor(4, if (isNight) 0xFF381E72.toInt() else 0xFFFFFFFF.toInt())
            primaryContainerColor = ta.getColor(5, if (isNight) 0xFF4F378B.toInt() else 0xFFEADDFF.toInt())
            onPrimaryContainerColor = ta.getColor(6, if (isNight) 0xFFEADDFF.toInt() else 0xFF21005D.toInt())
            secondaryContainerColor = ta.getColor(7, if (isNight) 0xFF4A4458.toInt() else 0xFFE8DEF8.toInt())
            onSecondaryContainerColor = ta.getColor(8, if (isNight) 0xFFE8DEF8.toInt() else 0xFF1D192B.toInt())
            errorColor = ta.getColor(9, if (isNight) 0xFFF2B8B5.toInt() else 0xFFB3261E.toInt())
            onErrorColor = ta.getColor(10, if (isNight) 0xFF601410.toInt() else 0xFFFFFFFF.toInt())
            outlineColor = ta.getColor(11, 0xFF79747E.toInt())
        }

        setBackgroundColor(surfaceContainerColor)
        setPadding(dp(10), dp(6), dp(10), dp(6))

        // Top bar: Language pill | Offline model badge | Cancel
        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
        }

        val resolvedOnSecondary = ContrastColors.ensureContrast(onSecondaryContainerColor, secondaryContainerColor)
        val resolvedOnSurfaceHigh = ContrastColors.ensureContrast(onSurfaceColor, surfaceContainerHighColor)

        languagePill = TextView(context).apply {
            text = currentLanguage.displayLabel
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(resolvedOnSecondary)
            background = pillDrawable(secondaryContainerColor, dp(16).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
            minHeight = dp(34)
            contentDescription = "Cycle voice recognition language"
            setOnClickListener { onCycleLanguageListener?.invoke() }
        }
        topBar.addView(languagePill)

        modelBadge = TextView(context).apply {
            text = "Small Q5 · Offline"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(resolvedOnSurfaceHigh)
            alpha = 0.85f
            background = pillDrawable(surfaceContainerHighColor, dp(12).toFloat(), outlineColor)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) }
        }
        topBar.addView(modelBadge)

        val spacer = View(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
        }
        topBar.addView(spacer)

        cancelButton = TextView(context).apply {
            text = "Cancel"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(resolvedOnSurfaceHigh)
            background = pillDrawable(surfaceContainerHighColor, dp(16).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
            minHeight = dp(34)
            contentDescription = "Cancel voice input"
            setOnClickListener { onCancelListener?.invoke() }
        }
        topBar.addView(cancelButton)
        addView(topBar)

        // Center section: animated waveform + status + transcript preview
        val centerArea = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
        }

        waveformView = AmplitudeWaveformView(context).apply {
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        }
        centerArea.addView(waveformView)

        statusText = TextView(context).apply {
            text = "Tap mic to speak"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(primaryColor)
            setPadding(0, dp(2), 0, dp(4))
        }
        centerArea.addView(statusText)

        transcriptText = TextView(context).apply {
            text = "Recognized text will appear here"
            textSize = 13f
            setTextColor(resolvedOnSurfaceHigh)
            alpha = 0.68f
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        val transcriptScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            background = pillDrawable(surfaceContainerHighColor, dp(12).toFloat())
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(transcriptText)
        }
        centerArea.addView(transcriptScroll)
        addView(centerArea)

        // Bottom bar: Models shortcut | Record/Stop | Insert
        val bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        }

        modelsButton = TextView(context).apply {
            text = "Models"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(resolvedOnSecondary)
            background = pillDrawable(secondaryContainerColor, dp(24).toFloat())
            minWidth = dp(76)
            minHeight = dp(48)
            setPadding(dp(14), 0, dp(14), 0)
            contentDescription = "Manage Whisper models"
            setOnClickListener { onOpenModelsListener?.invoke() }
        }
        bottomBar.addView(modelsButton)

        val leftFlex = View(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
        }
        bottomBar.addView(leftFlex)

        recordButton = TextView(context).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            compoundDrawablePadding = dp(6)
            minWidth = dp(118)
            minHeight = dp(48)
            setPadding(dp(18), 0, dp(18), 0)
            setOnClickListener { onToggleRecordListener?.invoke() }
        }
        bottomBar.addView(recordButton)

        val rightFlex = View(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
        }
        bottomBar.addView(rightFlex)

        insertButton = TextView(context).apply {
            text = "Insert"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(76)
            minHeight = dp(48)
            setPadding(dp(14), 0, dp(14), 0)
            contentDescription = "Insert recognized text"
            setOnClickListener {
                val text = currentTranscript.trim()
                if (text.isNotEmpty()) {
                    onInsertListener?.invoke(text)
                }
            }
        }
        bottomBar.addView(insertButton)

        addView(bottomBar)

        setState(VoiceState.IDLE)
        updateInsertButton()
    }

    fun setCallbacks(
        onToggleRecord: () -> Unit,
        onCycleLanguage: () -> Unit,
        onCancel: () -> Unit,
        onInsert: (String) -> Unit,
        onOpenModels: () -> Unit,
    ) {
        onToggleRecordListener = onToggleRecord
        onCycleLanguageListener = onCycleLanguage
        onCancelListener = onCancel
        onInsertListener = onInsert
        onOpenModelsListener = onOpenModels
    }

    fun setLanguage(language: WhisperLanguage) {
        currentLanguage = language
        languagePill.text = language.displayLabel
    }

    fun setModelBadge(label: String) {
        modelBadge.text = label
    }

    fun setModelAvailable(available: Boolean) {
        hasInstalledModel = available
    }

    fun setState(state: VoiceState, statusOverride: String? = null) {
        currentState = state
        statusText.text = statusOverride ?: when (state) {
            VoiceState.IDLE -> if (hasInstalledModel) {
                "Tap mic to speak"
            } else {
                "No offline model installed - tap Models to download or import"
            }
            VoiceState.LISTENING -> "Live typing..."
            VoiceState.TRANSCRIBING -> "Finishing..."
            VoiceState.READY -> "Ready to insert"
            VoiceState.ERROR -> "Voice input unavailable"
        }
        statusText.setTextColor(
            ContrastColors.ensureContrast(
                if (state == VoiceState.ERROR) errorColor else primaryColor,
                surfaceContainerColor,
            ),
        )

        waveformView.setMode(
            active = state == VoiceState.LISTENING,
            pulsing = state == VoiceState.TRANSCRIBING,
        )

        val isListening = state == VoiceState.LISTENING
        val isTranscribing = state == VoiceState.TRANSCRIBING
        recordButton.isEnabled = !isTranscribing
        recordButton.alpha = if (isTranscribing) 0.6f else 1f
        recordButton.text = if (isListening) "Stop & Finish" else "Record"
        recordButton.contentDescription =
            if (isListening) "Stop and finish voice typing" else "Start recording"

        val btnBg = if (isListening) errorColor else primaryColor
        val btnFg = ContrastColors.ensureContrast(
            if (isListening) onErrorColor else onPrimaryColor,
            btnBg,
        )
        recordButton.setTextColor(btnFg)
        recordButton.background = pillDrawable(btnBg, dp(24).toFloat())

        val micIcon = ContextCompat.getDrawable(context, R.drawable.ic_mic)?.mutate()
        if (micIcon != null) {
            DrawableCompat.setTint(micIcon, btnFg)
            val iconSize = dp(18)
            micIcon.setBounds(0, 0, iconSize, iconSize)
            recordButton.setCompoundDrawables(micIcon, null, null, null)
        }
        updateInsertButton()
    }

    fun setTranscript(text: String) {
        currentTranscript = text
        if (text.isBlank()) {
            transcriptText.text = "Recognized text will appear here"
            transcriptText.alpha = 0.55f
        } else {
            transcriptText.text = text
            transcriptText.alpha = 1f
        }
        updateInsertButton()
    }

    fun getTranscript(): String = currentTranscript

    fun updateAmplitude(rms: Float) {
        waveformView.pushRms(rms)
    }

    private fun updateInsertButton() {
        val showReadyInsert = currentState == VoiceState.READY && currentTranscript.isNotBlank()
        insertButton.visibility = if (showReadyInsert) View.VISIBLE else View.GONE
        insertButton.isEnabled = showReadyInsert
        insertButton.alpha = if (showReadyInsert) 1f else 0.55f
        val insertBg = if (showReadyInsert) primaryContainerColor else surfaceContainerHighColor
        val insertFg = ContrastColors.ensureContrast(
            if (showReadyInsert) onPrimaryContainerColor else onSurfaceColor,
            insertBg,
        )
        insertButton.setTextColor(insertFg)
        insertButton.background = pillDrawable(insertBg, dp(24).toFloat())
    }

    private fun pillDrawable(
        color: Int,
        radius: Float,
        strokeColor: Int? = null,
    ): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (strokeColor != null) {
            setStroke(dp(1), strokeColor)
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    /**
     * Smooth Material You waveform bar visualizer driven by live RMS amplitude.
     */
    private inner class AmplitudeWaveformView(context: Context) : View(context) {

        private val barCount = 24
        private val heights = FloatArray(barCount) { 0.14f }
        private val targets = FloatArray(barCount) { 0.14f }
        private val barRect = RectF()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var isActive = false
        private var isPulsing = false
        private var phase = 0f

        private val animatorTick = object : Runnable {
            override fun run() {
                phase += 0.18f
                if (isPulsing) {
                    for (i in 0 until barCount) {
                        val wave = (sin(phase + i * 0.45f) + 1f) * 0.5f
                        targets[i] = 0.16f + wave * 0.42f
                    }
                } else if (!isActive) {
                    for (i in 0 until barCount) {
                        targets[i] = 0.14f
                    }
                }

                var needsMoreFrames = isActive || isPulsing
                for (i in 0 until barCount) {
                    val delta = targets[i] - heights[i]
                    heights[i] += delta * 0.35f
                    if (kotlin.math.abs(delta) > 0.005f) {
                        needsMoreFrames = true
                    }
                }
                invalidate()
                if (needsMoreFrames) {
                    postOnAnimation(this)
                }
            }
        }

        fun setMode(active: Boolean, pulsing: Boolean) {
            val wasRunning = isActive || isPulsing
            isActive = active
            isPulsing = pulsing
            if ((active || pulsing) && !wasRunning) {
                removeCallbacks(animatorTick)
                postOnAnimation(animatorTick)
            } else if (!active && !pulsing) {
                removeCallbacks(animatorTick)
                postOnAnimation(animatorTick)
            }
        }

        fun pushRms(rms: Float) {
            val normalized = (rms * 8f).coerceIn(0.08f, 1f)
            post {
                for (i in 0 until barCount - 1) {
                    targets[i] = targets[i + 1]
                }
                val centerBias = 0.85f + 0.15f * sin(phase)
                targets[barCount - 1] = (normalized * centerBias).coerceIn(0.12f, 1f)
                invalidate()
            }
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(animatorTick)
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val step = w / barCount
            val barWidth = (step * 0.52f).coerceAtLeast(3f * density)
            val corner = barWidth / 2f
            val centerY = h / 2f
            val maxHalf = (h * 0.44f).coerceAtLeast(4f * density)

            paint.color = when {
                isActive -> primaryColor
                isPulsing -> primaryColor
                else -> outlineColor
            }
            paint.alpha = when {
                isActive -> 235
                isPulsing -> 175
                else -> 110
            }

            for (i in 0 until barCount) {
                val cx = (i + 0.5f) * step
                val halfH = (heights[i] * maxHalf).coerceAtLeast(corner)
                barRect.set(
                    cx - barWidth / 2f,
                    centerY - halfH,
                    cx + barWidth / 2f,
                    centerY + halfH,
                )
                canvas.drawRoundRect(barRect, corner, corner, paint)
            }
        }
    }
}
