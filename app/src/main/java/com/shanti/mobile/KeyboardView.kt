package com.shanti.mobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Custom keyboard view rendering a 5-row laptop QWERTY grid with Material You theming.
 *
 * Supports:
 * - Material 3 tonal hierarchy (surface keys, secondary action keys, primary Enter)
 * - Shift, Caps Lock (with indicator dot), Ctrl, and AltGr active states
 * - Phonetic Bangla sub-legends on Avro/Khipro letter keys (never on fixed layouts)
 * - Spacebar horizontal swipe to cycle layouts
 * - Inverted-T arrow cluster with tap, swipe, and variable-speed joystick scrubbing
 */
class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hudStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var surfaceColor = 0
    private var containerColor = 0
    private var actionColor = 0
    private var onSurfaceColor = 0
    private var primaryColor = 0
    private var onPrimaryColor = 0xFFFFFFFF.toInt()
    private var outlineColor = 0xFFCAC4D0.toInt()
    private var surfaceContainerHighColor = 0xFFECE6F0.toInt()

    private var layout: KeyboardLayout = DefaultLayouts.QWERTY_PHONETIC
    private var baseLayout: KeyboardLayout = DefaultLayouts.QWERTY_PHONETIC
    private var listener: OnKeyboardActionListener? = null

    private val density = context.resources.displayMetrics.density
    private var keySizePx = 0f
    private var rowHeightPx = 0f
    private var hGapPx = 3f * density
    private var vGapPx = 3.5f * density
    private var cornerRadiusPx = 6f * density
    private var offsetXPx = 0f
    private var offsetYPx = 0f

    private var shifted = false
    private var capsLock = false
    private var ctrl = false
    private var altGr = false
    private var passwordMode = false
    private var numberPad = false
    private var previewMode = false

    /** Currently pressed key (for visual feedback), or null. */
    private var pressedKey: Key? = null

    /** Spacebar swipe tracking. */
    private var spaceDownX = 0f
    private var spaceTracking = false

    /** Inverted-T joystick tracking. */
    private var navTracking = false
    private var navMoved = false
    private var navDownX = 0f
    private var navDownY = 0f
    private var navRect = RectF()
    private var navActiveDir: NavDirection? = null
    private var navRepeatDelayMs = JoystickNav.DELAY_SLOW_MS
    private var navPressure = 0.5f
    private var joystickConfig = JoystickConfig()
    private var joystickPuckX = 0f
    private var joystickPuckY = 0f
    private val joystickMaxRadiusPx = 22f * density
    private val spaceSwipeThresholdPx = 24f * density

    private val navRepeatRunnable = object : Runnable {
        override fun run() {
            val dir = navActiveDir ?: return
            listener?.onNavigate(dir)
            postDelayed(this, navRepeatDelayMs)
        }
    }

    /** Reusable bounds to avoid per-draw allocations. */
    private val textBounds = Rect()
    private val keyRect = RectF()

    init {
        keyPaint.style = Paint.Style.FILL
        labelPaint.style = Paint.Style.FILL
        labelPaint.textAlign = Paint.Align.CENTER
        subPaint.style = Paint.Style.FILL
        subPaint.textAlign = Paint.Align.RIGHT
        hudPaint.style = Paint.Style.FILL
        hudStrokePaint.style = Paint.Style.STROKE
        hudStrokePaint.strokeWidth = 2f * density

        loadThemeColors()
        setBackgroundColor(containerColor)
        val padH = (4f * density).toInt()
        val padV = (5f * density).toInt()
        setPadding(padH, padV, padH, padV)
    }

    private fun loadThemeColors() {
        val isNight = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val attrs = intArrayOf(
            com.google.android.material.R.attr.colorSurface,
            com.google.android.material.R.attr.colorOnSurface,
            com.google.android.material.R.attr.colorPrimary,
            com.google.android.material.R.attr.colorOnPrimary,
            com.google.android.material.R.attr.colorSecondaryContainer,
            com.google.android.material.R.attr.colorOutline,
            com.google.android.material.R.attr.colorSurfaceContainer,
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
            com.google.android.material.R.attr.colorSurfaceContainerHighest,
        )
        context.theme.obtainStyledAttributes(attrs).use { ta ->
            val rawSurface = ta.getColor(0, if (isNight) 0xFF141218.toInt() else 0xFFFFFFFF.toInt())
            onSurfaceColor = ta.getColor(1, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            primaryColor = ta.getColor(2, if (isNight) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt())
            onPrimaryColor = ta.getColor(3, if (isNight) 0xFF381E72.toInt() else 0xFFFFFFFF.toInt())
            actionColor = ta.getColor(4, if (isNight) 0xFF4A4458.toInt() else 0xFFE8DEF8.toInt())
            outlineColor = ta.getColor(5, 0xFF49454F.toInt())
            containerColor = ta.getColor(6, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
            surfaceContainerHighColor = ta.getColor(7, if (isNight) 0xFF2B2930.toInt() else 0xFFECE6F0.toInt())
            val highest = ta.getColor(8, if (isNight) 0xFF36343B.toInt() else 0xFFFFFFFF.toInt())
            surfaceColor = if (isNight) highest else 0xFFFFFFFF.toInt()
            if (!isNight && rawSurface != 0) {
                // Keep crisp white letter keys over surfaceContainer in light mode.
                surfaceColor = 0xFFFFFFFF.toInt()
            }
        }
    }

    fun setLayout(layout: KeyboardLayout) {
        baseLayout = layout
        refreshLayout()
    }

    private fun refreshLayout() {
        layout = if (numberPad) DefaultLayouts.QWERTY_SYMBOLS else baseLayout
        requestLayout()
        invalidate()
    }

    fun setPreviewMode(enabled: Boolean) {
        previewMode = enabled
    }

    fun setOnKeyboardActionListener(l: OnKeyboardActionListener) {
        listener = l
    }

    fun setShifted(s: Boolean) {
        shifted = s
        invalidate()
    }

    fun setCapsLock(c: Boolean) {
        capsLock = c
        invalidate()
    }

    fun setCtrl(c: Boolean) {
        ctrl = c
        invalidate()
    }

    fun setAltGr(a: Boolean) {
        altGr = a
        invalidate()
    }

    fun setPasswordMode(p: Boolean) {
        passwordMode = p
    }

    fun setJoystickConfig(config: JoystickConfig) {
        joystickConfig = config
        invalidate()
    }

    @Suppress("UNUSED_PARAMETER")
    fun setInputType(inputClass: Int, inputVariation: Int) {
        numberPad = inputClass == EditorInfo.TYPE_CLASS_NUMBER
        refreshLayout()
    }

    fun setNumberPad(n: Boolean) {
        numberPad = n
        refreshLayout()
    }

    private fun activeOutput(key: Key): String? = KeyOutput.resolve(key, shifted, altGr)

    private fun isSingleAlpha(text: String): Boolean =
        text.length == 1 && text[0] in 'a'..'z'

    private fun activeText(key: Key): String {
        val output = activeOutput(key)
        if (output != null) return output
        if (isSingleAlpha(key.label)) {
            return if (shifted != capsLock) key.label.uppercase() else key.label
        }
        return if (shifted && key.shiftLabel != null) key.shiftLabel else key.label
    }

    private fun secondaryLegend(key: Key): Pair<String, Boolean>? {
        if (layout.fixedLayout) return null
        val alphaUpper = shifted != capsLock
        val phonetic = if (alphaUpper) key.shiftSubLabel else key.subLabel
        if (!phonetic.isNullOrEmpty()) return phonetic to true
        if (key.shiftLabel != null) {
            return (if (shifted) key.label else key.shiftLabel) to false
        }
        return null
    }

    private fun isModifierActive(key: Key): Boolean = when (key.primaryCode) {
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> shifted
        KeyEvent.KEYCODE_CAPS_LOCK -> capsLock
        KeyEvent.KEYCODE_CTRL_LEFT -> ctrl
        KeyEvent.KEYCODE_ALT_RIGHT -> altGr
        else -> false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val availableWidth = widthSize.toFloat() - paddingLeft - paddingRight

        var maxWidthMultiplier = 1.0f
        var maxRowGaps = 0f
        for (row in layout.rows) {
            var rowMult = 0.0f
            for (key in row) rowMult += key.width
            if (rowMult > maxWidthMultiplier) {
                maxWidthMultiplier = rowMult
                maxRowGaps = (row.size - 1) * hGapPx
            }
        }

        val unitWidth = (availableWidth - maxRowGaps) / maxWidthMultiplier
        keySizePx = unitWidth
        rowHeightPx = max(34f * density, minOf(41f * density, unitWidth * 1.28f))

        val maxHeight = context.resources.displayMetrics.heightPixels * 0.5f
        var contentHeight = rowHeightPx * layout.rows.size + vGapPx * (layout.rows.size - 1)
        if (contentHeight > maxHeight) {
            rowHeightPx = (maxHeight - vGapPx * (layout.rows.size - 1)) / layout.rows.size
            contentHeight = maxHeight
        }

        offsetXPx = paddingLeft.toFloat()
        offsetYPx = paddingTop.toFloat()

        setMeasuredDimension(
            widthSize,
            (contentHeight + paddingTop + paddingBottom).toInt(),
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val availableWidth = width.toFloat() - paddingLeft - paddingRight

        var y = offsetYPx
        for (row in layout.rows) {
            var rowMult = 0f
            for (key in row) rowMult += key.width
            val rowGaps = (row.size - 1) * hGapPx
            val unitW = (availableWidth - rowGaps) / rowMult
            var x = offsetXPx
            for (key in row) {
                val w = key.width * unitW
                if (key.role == KeyRole.INVERTED_T_CLUSTER) {
                    navRect.set(x, y, x + w, y + rowHeightPx)
                    drawInvertedTCluster(canvas, x, y, w, rowHeightPx)
                } else {
                    drawKey(canvas, key, x, y, w, rowHeightPx)
                }
                x += w + hGapPx
            }
            y += rowHeightPx + vGapPx
        }

        if (navTracking && navMoved) {
            drawJoystickHud(canvas)
        }
    }

    private fun drawKey(
        canvas: Canvas,
        key: Key,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ) {
        val isPressed = pressedKey?.primaryCode == key.primaryCode
        val modActive = isModifierActive(key)
        val usePrimary = isPressed || modActive || key.role == KeyRole.PRIMARY

        keyPaint.color = when {
            usePrimary -> primaryColor
            key.role == KeyRole.ACTION -> actionColor
            else -> surfaceColor
        }
        keyRect.set(x, y, x + width, y + height)
        canvas.drawRoundRect(keyRect, cornerRadiusPx, cornerRadiusPx, keyPaint)

        // Caps Lock LED indicator dot
        if (key.primaryCode == KeyEvent.KEYCODE_CAPS_LOCK) {
            hudPaint.color = if (capsLock) onPrimaryColor else outlineColor
            canvas.drawCircle(x + 5f * density, y + 5f * density, 2.2f * density, hudPaint)
        }

        val textColor = if (usePrimary) onPrimaryColor else onSurfaceColor
        val legend = secondaryLegend(key)

        // Top-right secondary legend (phonetic Bangla hint or shifted symbol)
        if (legend != null && !usePrimary) {
            val (subText, isPhonetic) = legend
            subPaint.color = if (isPhonetic) primaryColor else onSurfaceColor
            subPaint.alpha = if (isPhonetic) 215 else 150
            subPaint.textSize = if (isPhonetic) 8.5f * density else 8f * density
            canvas.drawText(subText, x + width - 3f * density, y + 9.5f * density, subPaint)
            subPaint.alpha = 255
        }

        val label = activeText(key)
        val displayLabel = if (key.role == KeyRole.SPACE) "‹  $label  ›" else label
        labelPaint.color = textColor
        labelPaint.textSize = when {
            key.role == KeyRole.SPACE -> 10f * density
            key.role == KeyRole.ACTION && label.length > 2 -> 9.5f * density
            label.length > 2 -> 10f * density
            else -> 13f * density
        }
        labelPaint.getTextBounds(displayLabel, 0, displayLabel.length, textBounds)
        val nudgeY = if (legend != null && legend.second && !usePrimary) 3f * density else 0f
        val nudgeX = if (legend != null && legend.second && !usePrimary) -2f * density else 0f
        val textX = x + width / 2f + nudgeX
        val textY = y + height / 2f + textBounds.height() / 2f + nudgeY
        canvas.drawText(displayLabel, textX, textY, labelPaint)
    }

    private fun drawInvertedTCluster(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ) {
        val innerGap = 2f * density
        val colW = (width - innerGap * 2f) / 3f
        val halfH = (height - innerGap) / 2f
        val smallRadius = 4.5f * density

        fun isArrowActive(dir: NavDirection): Boolean = when (navActiveDir) {
            null -> false
            dir -> true
            NavDirection.UP_LEFT -> dir == NavDirection.UP || dir == NavDirection.LEFT
            NavDirection.UP_RIGHT -> dir == NavDirection.UP || dir == NavDirection.RIGHT
            NavDirection.DOWN_LEFT -> dir == NavDirection.DOWN || dir == NavDirection.LEFT
            NavDirection.DOWN_RIGHT -> dir == NavDirection.DOWN || dir == NavDirection.RIGHT
            else -> false
        }

        fun drawArrowBox(bx: Float, by: Float, bw: Float, bh: Float, glyph: String, dir: NavDirection, textSizeDp: Float) {
            val active = isArrowActive(dir)
            keyPaint.color = if (active) primaryColor else actionColor
            keyRect.set(bx, by, bx + bw, by + bh)
            canvas.drawRoundRect(keyRect, smallRadius, smallRadius, keyPaint)

            labelPaint.color = if (active) onPrimaryColor else onSurfaceColor
            labelPaint.textSize = textSizeDp * density
            labelPaint.getTextBounds(glyph, 0, glyph.length, textBounds)
            canvas.drawText(glyph, bx + bw / 2f, by + bh / 2f + textBounds.height() / 2f, labelPaint)
        }

        // Left
        drawArrowBox(x, y, colW, height, "◀", NavDirection.LEFT, 10f)
        // Center stacked Up / Down
        val midX = x + colW + innerGap
        drawArrowBox(midX, y, colW, halfH, "▲", NavDirection.UP, 8.5f)
        drawArrowBox(midX, y + halfH + innerGap, colW, halfH, "▼", NavDirection.DOWN, 8.5f)
        // Right
        drawArrowBox(midX + colW + innerGap, y, colW, height, "▶", NavDirection.RIGHT, 10f)
    }

    private fun drawJoystickHud(canvas: Canvas) {
        val cx = navRect.centerX()
        val cy = navRect.top - 10f * density
        val outerR = 26f * density
        val effectivePressure = if (joystickConfig.pressureSensitivity == PressureSensitivity.OFF) {
            0.5f
        } else {
            navPressure.coerceIn(0f, 1f)
        }
        val puckR = (8.5f + effectivePressure * 3f) * density
        val strokeW = (1.5f + effectivePressure * 1.5f) * density

        hudPaint.color = surfaceContainerHighColor
        hudPaint.alpha = 230
        canvas.drawCircle(cx, cy, outerR, hudPaint)
        hudPaint.alpha = 255

        hudStrokePaint.color = primaryColor
        hudStrokePaint.strokeWidth = strokeW
        canvas.drawCircle(cx, cy, outerR, hudStrokePaint)

        hudPaint.color = primaryColor
        canvas.drawCircle(cx + joystickPuckX, cy + joystickPuckY, puckR, hudPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val key = findKeyAt(event.x, event.y)
                if (key != null) {
                    if (key.role == KeyRole.INVERTED_T_CLUSTER && !previewMode) {
                        navTracking = true
                        navMoved = false
                        navDownX = event.x
                        navDownY = event.y
                        navActiveDir = null
                        navPressure = event.pressure
                        joystickPuckX = 0f
                        joystickPuckY = 0f
                        return true
                    }
                    if (key.primaryCode == KeyEvent.KEYCODE_SPACE && !previewMode) {
                        spaceTracking = true
                        spaceDownX = event.x
                    }
                    pressedKey = key
                    invalidate()
                    listener?.onPress(key.primaryCode)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (navTracking) {
                    val dx = event.x - navDownX
                    val dy = event.y - navDownY
                    navPressure = event.pressure
                    val sample = JoystickNav.evaluateDrag(dx, dy, density, navPressure, joystickConfig)
                    if (sample != null) {
                        navMoved = true
                        val (px, py) = JoystickNav.clampedPuckOffset(dx, dy, joystickMaxRadiusPx)
                        joystickPuckX = px
                        joystickPuckY = py
                        val changed = sample.direction != navActiveDir
                        navActiveDir = sample.direction
                        navRepeatDelayMs = sample.delayMs
                        if (changed) {
                            removeCallbacks(navRepeatRunnable)
                            navRepeatRunnable.run()
                        }
                        invalidate()
                    } else if (navMoved) {
                        invalidate()
                    }
                    return true
                }
                val key = findKeyAt(event.x, event.y)
                if (pressedKey != null && key?.primaryCode != pressedKey?.primaryCode) {
                    if (!spaceTracking) {
                        pressedKey = null
                        invalidate()
                    }
                } else if (pressedKey == null && key != null && !spaceTracking) {
                    pressedKey = key
                    invalidate()
                    listener?.onPress(key.primaryCode)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (navTracking) {
                    removeCallbacks(navRepeatRunnable)
                    val dx = event.x - navDownX
                    val dy = event.y - navDownY
                    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    val wasMoved = navMoved
                    navTracking = false
                    navMoved = false
                    navActiveDir = null
                    navPressure = 0.5f
                    joystickPuckX = 0f
                    joystickPuckY = 0f
                    if (!wasMoved) {
                        if (dist >= 14f * density) {
                            val dir = if (abs(dx) >= abs(dy)) {
                                if (dx < 0f) NavDirection.LEFT else NavDirection.RIGHT
                            } else {
                                if (dy < 0f) NavDirection.UP else NavDirection.DOWN
                            }
                            listener?.onNavigate(dir)
                        } else if (navRect.width() > 0f && navRect.height() > 0f) {
                            val relX = (event.x - navRect.left) / navRect.width()
                            val relY = (event.y - navRect.top) / navRect.height()
                            listener?.onNavigate(JoystickNav.tapZone(relX, relY))
                        }
                    }
                    invalidate()
                    return true
                }
                if (spaceTracking) {
                    val dx = event.x - spaceDownX
                    spaceTracking = false
                    pressedKey = null
                    invalidate()
                    if (abs(dx) >= spaceSwipeThresholdPx) {
                        listener?.onSpaceSwipe(if (dx < 0f) 1 else -1)
                    } else {
                        listener?.onKey(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_SPACE)
                    }
                    return true
                }
                val key = pressedKey
                pressedKey = null
                invalidate()
                if (key != null && findKeyAt(event.x, event.y) == key) {
                    onKeyTap(key)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (navTracking) {
                    removeCallbacks(navRepeatRunnable)
                    navTracking = false
                    navMoved = false
                    navActiveDir = null
                    navPressure = 0.5f
                }
                spaceTracking = false
                pressedKey = null
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(navRepeatRunnable)
        super.onDetachedFromWindow()
    }

    private fun findKeyAt(x: Float, y: Float): Key? {
        val availableWidth = width.toFloat() - paddingLeft - paddingRight
        var keyY = offsetYPx
        for (row in layout.rows) {
            if (y >= keyY - vGapPx / 2f && y <= keyY + rowHeightPx + vGapPx / 2f) {
                var rowMult = 0f
                for (key in row) rowMult += key.width
                val unitW = (availableWidth - (row.size - 1) * hGapPx) / rowMult
                var keyX = offsetXPx
                for (key in row) {
                    val w = key.width * unitW
                    if (x >= keyX - hGapPx / 2f && x <= keyX + w + hGapPx / 2f) {
                        return key
                    }
                    keyX += w + hGapPx
                }
            }
            keyY += rowHeightPx + vGapPx
        }
        return null
    }

    private fun onKeyTap(key: Key) {
        if (previewMode) {
            when (key.primaryCode) {
                KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                    shifted = !shifted
                    invalidate()
                }
                KeyEvent.KEYCODE_ALT_RIGHT -> {
                    altGr = !altGr
                    invalidate()
                }
            }
            return
        }
        when (KeyDispatch.actionFor(key, layout, activeOutput(key) != null)) {
            KeyAction.TEXT -> listener?.onText(activeText(key))
            KeyAction.KEY -> listener?.onKey(key.primaryCode, key.primaryCode)
            KeyAction.NONE -> Unit
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = KeyboardView::class.java.name
        info.isClickable = true
    }

    /** Interface for keyboard action callbacks. */
    interface OnKeyboardActionListener {
        fun onPress(primaryCode: Int)
        fun onRelease(primaryCode: Int)
        fun onKey(primaryCode: Int, keyCode: Int)
        fun onText(text: CharSequence)
        fun onSpaceSwipe(delta: Int) {}
        fun onNavigate(direction: NavDirection) {}
        fun swipeLeft()
        fun swipeRight()
        fun swipeUp()
        fun swipeDown()
    }
}
