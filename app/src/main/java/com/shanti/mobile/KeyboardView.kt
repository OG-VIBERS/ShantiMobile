package com.shanti.mobile

import android.content.Context
import android.content.res.Configuration
import android.content.res.TypedArray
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

/**
 * Custom keyboard view rendering a grid of keys with Material You theming.
 *
 * Each key has a minimum 48×48dp touch target. The view draws key backgrounds,
 * labels, and pressed-state overlays using the theme's colorPrimary,
 * colorSurface, and colorOnSurface attributes.
 *
 * Key taps are reported through [OnKeyboardActionListener].
 */
class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pressedPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var layout: KeyboardLayout = DefaultLayouts.QWERTY_PHONETIC
    private var baseLayout: KeyboardLayout = DefaultLayouts.QWERTY_PHONETIC
    private var listener: OnKeyboardActionListener? = null

    private var keySizePx = 0f
    private var rowHeightPx = 0f
    private var gapPx = 0f
    private var cornerRadiusPx = 0f
    private var minTouchTargetPx = 0f
    private var offsetXPx = 0f
    private var offsetYPx = 0f

    private var shifted = false
    private var altGr = false
    private var passwordMode = false
    private var numberPad = false
    private var previewMode = false

    private val specialCodes = setOf(
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_DEL,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
    )

    /** Currently pressed key (for visual feedback), or null. */
    private var pressedKey: Key? = null

    /** Reusable text bounds to avoid per-draw allocations. */
    private val textBounds = Rect()

    init {
        val density = context.resources.displayMetrics.density
        minTouchTargetPx = 48f * density
        gapPx = 6f * density
        cornerRadiusPx = 10f * density

        keyPaint.style = Paint.Style.FILL
        labelPaint.style = Paint.Style.FILL
        labelPaint.textAlign = Paint.Align.CENTER
        pressedPaint.style = Paint.Style.FILL

        loadThemeColors()
    }

    private fun loadThemeColors() {
        val attrs = intArrayOf(
            com.google.android.material.R.attr.colorSurface,
            com.google.android.material.R.attr.colorOnSurface,
            com.google.android.material.R.attr.colorPrimary,
        )
        context.theme.obtainStyledAttributes(attrs).use { ta ->
            keyPaint.color = ta.getColor(0, 0xFFFFFBFE.toInt())      // colorSurface
            labelPaint.color = ta.getColor(1, 0xFF1C1B1F.toInt())   // colorOnSurface
            pressedPaint.color = ta.getColor(2, 0xFF6750A4.toInt()) // colorPrimary
        }
    }

    /** Set the keyboard layout to render. */
    fun setLayout(layout: KeyboardLayout) {
        baseLayout = layout
        refreshLayout()
    }

    /** Swap between the active layout and the symbol page. */
    private fun refreshLayout() {
        layout = if (numberPad) DefaultLayouts.QWERTY_SYMBOLS else baseLayout
        requestLayout()
        invalidate()
    }

    /** In settings preview, taps do not type. */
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

    fun setAltGr(a: Boolean) {
        altGr = a
        invalidate()
    }

    private fun activeOutput(key: Key): String? = KeyOutput.resolve(key, shifted, altGr)

    private fun activeText(key: Key): String {
        val output = activeOutput(key)
        if (output != null) return output
        return if (shifted && key.label.length == 1 && key.label[0].isLowerCase()) {
            key.label.uppercase()
        } else {
            key.label
        }
    }

    fun setPasswordMode(p: Boolean) {
        passwordMode = p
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = View.MeasureSpec.getSize(widthMeasureSpec)
        val heightSize = View.MeasureSpec.getSize(heightMeasureSpec)

        val availableWidth = widthSize.toFloat() - paddingLeft - paddingRight

        // Find max keys per row and max total width multiplier
        var maxKeysPerRow = 1
        var maxWidthMultiplier = 1.0f
        for (row in layout.rows) {
            maxKeysPerRow = kotlin.math.max(maxKeysPerRow, row.size)
            var rowMult = 0.0f
            for (key in row) rowMult += key.width
            if (rowMult > maxWidthMultiplier) maxWidthMultiplier = rowMult
        }

        val totalGaps = (maxKeysPerRow - 1) * gapPx
        keySizePx = (availableWidth - totalGaps) / maxWidthMultiplier
        rowHeightPx = keySizePx * 1.05f

        // Cap height at 50% of screen (Material You guideline)
        val maxHeight = heightSize * 0.5f
        val totalHeight = rowHeightPx * layout.rows.size + gapPx * (layout.rows.size - 1)
        if (totalHeight > maxHeight) {
            val scaledRowHeight = (maxHeight - gapPx * (layout.rows.size - 1)) / layout.rows.size
            keySizePx = scaledRowHeight / 1.05f
            rowHeightPx = scaledRowHeight
        }

        // Center horizontally
        var maxRowWidth = 0f
        for (row in layout.rows) {
            var rowMult = 0.0f
            for (key in row) rowMult += key.width
            val rowWidth = rowMult * keySizePx + (row.size - 1) * gapPx
            if (rowWidth > maxRowWidth) maxRowWidth = rowWidth
        }
        offsetXPx = paddingLeft + (availableWidth - maxRowWidth) / 2

        // Center vertically
        offsetYPx = paddingTop + (heightSize - totalHeight) / 2.0f

        setMeasuredDimension(widthSize, heightSize)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        var y = offsetYPx
        for (row in layout.rows) {
            var x = offsetXPx
            for (key in row) {
                drawKey(canvas, key, x, y, key.width * keySizePx, rowHeightPx)
                x += key.width * keySizePx + gapPx
            }
            y += rowHeightPx + gapPx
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

        // Key background: primary when pressed, surface otherwise.
        keyPaint.color = if (isPressed) pressedPaint.color else keyPaint.color
        val rect = RectF(x, y, x + width, y + height)
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, keyPaint)

        // Pressed overlay omitted: background color change provides feedback.

        // Key label: onPrimary when pressed, onSurface otherwise.
        val label = activeText(key)
        labelPaint.textSize = keySizePx * 0.35f
        labelPaint.getTextBounds(label, 0, label.length, textBounds)
        val textX = x + width / 2f
        val textY = y + height / 2f + textBounds.height() / 2f
        labelPaint.color = if (isPressed) 0xFFFFFFFF.toInt() else labelPaint.color
        canvas.drawText(label, textX, textY, labelPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val key = findKeyAt(event.x, event.y)
                if (key != null) {
                    pressedKey = key
                    invalidate()
                    listener?.onPress(key.primaryCode)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val key = findKeyAt(event.x, event.y)
                if (pressedKey != null && key?.primaryCode != pressedKey?.primaryCode) {
                    pressedKey = null
                    invalidate()
                } else if (pressedKey == null && key != null) {
                    pressedKey = key
                    invalidate()
                    listener?.onPress(key.primaryCode)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val key = pressedKey
                pressedKey = null
                invalidate()
                if (key != null && findKeyAt(event.x, event.y) == key) {
                    onKeyTap(key)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedKey = null
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findKeyAt(x: Float, y: Float): Key? {
        var keyY = offsetYPx
        for (row in layout.rows) {
            var keyX = offsetXPx
            for (key in row) {
                val keyWidth = key.width * keySizePx
                val keyHeight = rowHeightPx
                // Expand hit area to minTouchTargetPx for accessibility
                val hitLeft = keyX - kotlin.math.max(0f, (minTouchTargetPx - keyWidth) / 2)
                val hitRight =
                    keyX + keyWidth + kotlin.math.max(0f, (minTouchTargetPx - keyWidth) / 2)
                val hitTop = keyY - kotlin.math.max(0f, (minTouchTargetPx - keyHeight) / 2)
                val hitBottom =
                    keyY + keyHeight + kotlin.math.max(0f, (minTouchTargetPx - keyHeight) / 2)
                if (x >= hitLeft && x <= hitRight && y >= hitTop && y <= hitBottom) {
                    return key
                }
                keyX += keyWidth + gapPx
            }
            keyY += rowHeightPx + gapPx
        }
        return null
    }

    private fun onKeyTap(key: Key) {
        when (key.primaryCode) {
            KeyEvent.KEYCODE_SHIFT_LEFT -> {
                shifted = !shifted
                invalidate()
            }
            KeyEvent.KEYCODE_ALT_RIGHT -> {
                altGr = !altGr
                invalidate()
            }
            else -> {
                if (previewMode) return
                val output = activeOutput(key)
                when {
                    output != null -> listener?.onText(output)
                    layout.directOutput && key.primaryCode !in specialCodes ->
                        listener?.onText(activeText(key))
                    layout.fixedLayout -> Unit // no mapped output: key does nothing
                    else -> listener?.onKey(key.primaryCode, key.primaryCode)
                }
            }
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
        fun swipeLeft()
        fun swipeRight()
        fun swipeUp()
        fun swipeDown()
    }
}
