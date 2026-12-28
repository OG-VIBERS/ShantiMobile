package com.shanti.mobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Compact Material You candidate bar showing content-measured suggestion chips.
 *
 * Each chip sizes to its full Bengali word without aggressive truncation.
 * Supports horizontal scrolling (default) and a stacked vertical list.
 */
class CandidatesView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    private var barBgColor = 0
    private var primaryContainerColor = 0
    private var onPrimaryContainerColor = 0
    private var textColor = 0
    private var outlineColor = 0
    private var selectedColor = 0
    private var onSelectedTextColor = 0xFFFFFFFF.toInt()

    private var candidates: List<String> = emptyList()
    private var chipWidths: FloatArray = FloatArray(0)
    private var listener: OnCandidateSelectedListener? = null

    private val density = context.resources.displayMetrics.density
    private val barHeightPx = 40f * density
    private val chipHeightPx = 30f * density
    private val chipGapPx = 6f * density
    private val verticalGapPx = 4f * density
    private val cornerRadiusPx = 8f * density
    private val chipPadHPx = 10f * density
    private val minChipWidthPx = 44f * density

    private var orientation = Orientation.HORIZONTAL
    private var verticalScrollPx = 0f
    private var maxScrollPx = 0f
    private var horizontalScrollPx = 0f
    private var maxHorizontalScrollPx = 0f
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false

    private val touchSlop: Int by lazy { ViewConfiguration.get(context).scaledTouchSlop }

    private var selectedIndex: Int = -1
    private var pressedIndex: Int? = null

    private val textBounds = Rect()
    private val chipRect = RectF()

    init {
        chipPaint.style = Paint.Style.FILL
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 1f * density
        textPaint.style = Paint.Style.FILL
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 13.5f * density

        loadThemeColors()
        setBackgroundColor(barBgColor)
    }

    private fun loadThemeColors() {
        val isNight = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val attrs = intArrayOf(
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
            com.google.android.material.R.attr.colorPrimaryContainer,
            com.google.android.material.R.attr.colorOnPrimaryContainer,
            com.google.android.material.R.attr.colorOnSurface,
            com.google.android.material.R.attr.colorOutline,
            com.google.android.material.R.attr.colorPrimary,
            com.google.android.material.R.attr.colorOnPrimary,
        )
        context.theme.obtainStyledAttributes(attrs).use { ta ->
            barBgColor = ta.getColor(0, if (isNight) 0xFF2B2930.toInt() else 0xFFECE6F0.toInt())
            primaryContainerColor = ta.getColor(1, if (isNight) 0xFF4F378B.toInt() else 0xFFEADDFF.toInt())
            onPrimaryContainerColor = ta.getColor(2, if (isNight) 0xFFEADDFF.toInt() else 0xFF21005D.toInt())
            textColor = ta.getColor(3, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            outlineColor = ta.getColor(4, if (isNight) 0xFF938F99.toInt() else 0xFFCAC4D0.toInt())
            selectedColor = ta.getColor(5, if (isNight) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt())
            onSelectedTextColor = ta.getColor(6, if (isNight) 0xFF381E72.toInt() else 0xFFFFFFFF.toInt())
        }
    }

    enum class Orientation { HORIZONTAL, VERTICAL }

    fun setOrientation(orientation: Orientation) {
        this.orientation = orientation
        verticalScrollPx = 0f
        horizontalScrollPx = 0f
        pressedIndex = null
        selectedIndex = -1
        requestLayout()
        invalidate()
    }

    fun showCandidates(candidates: List<String>) {
        this.candidates = candidates
        selectedIndex = -1
        horizontalScrollPx = 0f
        verticalScrollPx = 0f
        measureChipWidths()
        requestLayout()
        invalidate()
    }

    fun setSelectedIndex(index: Int) {
        val clamped = if (index in candidates.indices) index else -1
        if (selectedIndex != clamped) {
            selectedIndex = clamped
            invalidate()
        }
    }

    fun clear() {
        candidates = emptyList()
        chipWidths = FloatArray(0)
        selectedIndex = -1
        horizontalScrollPx = 0f
        verticalScrollPx = 0f
        requestLayout()
        invalidate()
    }

    fun setOnCandidateSelectedListener(l: OnCandidateSelectedListener) {
        listener = l
    }

    private fun measureChipWidths() {
        chipWidths = FloatArray(candidates.size) { i ->
            max(minChipWidthPx, textPaint.measureText(candidates[i]) + chipPadHPx * 2f)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        val availableWidth = max(0f, widthSize.toFloat() - paddingLeft - paddingRight)

        if (chipWidths.size != candidates.size) {
            measureChipWidths()
        }

        if (orientation == Orientation.VERTICAL) {
            val visibleRows = min(candidates.size, 3)
            val totalHeight = if (candidates.isEmpty()) 0f else {
                candidates.size * chipHeightPx + (candidates.size - 1) * verticalGapPx
            }
            val desiredHeight = if (visibleRows == 0) barHeightPx else {
                visibleRows * chipHeightPx + (visibleRows - 1) * verticalGapPx + 8f * density
            }
            maxScrollPx = max(0f, totalHeight - (desiredHeight - 8f * density))
            verticalScrollPx = verticalScrollPx.coerceIn(0f, maxScrollPx)
            val measured = (desiredHeight + paddingTop + paddingBottom).toInt()
            setMeasuredDimension(widthSize, if (heightSize > 0) min(measured, heightSize) else measured)
            return
        }

        var contentWidth = 0f
        for (i in chipWidths.indices) {
            contentWidth += chipWidths[i]
            if (i < chipWidths.lastIndex) contentWidth += chipGapPx
        }
        maxHorizontalScrollPx = max(0f, contentWidth - availableWidth)
        horizontalScrollPx = horizontalScrollPx.coerceIn(0f, maxHorizontalScrollPx)
        maxScrollPx = 0f

        val desiredHeight = (barHeightPx + paddingTop + paddingBottom).toInt()
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val finalHeight = when (heightMode) {
            MeasureSpec.EXACTLY -> heightSize
            MeasureSpec.AT_MOST -> min(desiredHeight, heightSize)
            else -> desiredHeight
        }
        setMeasuredDimension(widthSize, finalHeight)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (candidates.isEmpty()) return

        if (orientation == Orientation.VERTICAL) {
            val availableWidth = max(0f, width.toFloat() - paddingLeft - paddingRight)
            var y = paddingTop + 4f * density - verticalScrollPx
            for ((i, candidate) in candidates.withIndex()) {
                if (y + chipHeightPx >= 0f && y <= height.toFloat()) {
                    drawChip(canvas, candidate, paddingLeft.toFloat(), y, availableWidth, chipHeightPx, i)
                }
                y += chipHeightPx + verticalGapPx
            }
            return
        }

        val y = (height - chipHeightPx) / 2f
        var x = paddingLeft.toFloat() - horizontalScrollPx
        for ((i, candidate) in candidates.withIndex()) {
            val w = chipWidths.getOrElse(i) { minChipWidthPx }
            if (x + w >= 0f && x <= width.toFloat()) {
                drawChip(canvas, candidate, x, y, w, chipHeightPx, i)
            }
            x += w + chipGapPx
        }
    }

    private fun drawChip(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        index: Int,
    ) {
        val isPressed = index == pressedIndex || index == selectedIndex
        val isTop = index == 0
        chipRect.set(x, y, x + w, y + h)

        when {
            isPressed -> {
                chipPaint.color = selectedColor
                canvas.drawRoundRect(chipRect, cornerRadiusPx, cornerRadiusPx, chipPaint)
                textPaint.color = ContrastColors.ensureContrast(onSelectedTextColor, selectedColor)
            }
            isTop -> {
                chipPaint.color = primaryContainerColor
                canvas.drawRoundRect(chipRect, cornerRadiusPx, cornerRadiusPx, chipPaint)
                textPaint.color = ContrastColors.ensureContrast(onPrimaryContainerColor, primaryContainerColor)
            }
            else -> {
                strokePaint.color = outlineColor
                canvas.drawRoundRect(chipRect, cornerRadiusPx, cornerRadiusPx, strokePaint)
                textPaint.color = ContrastColors.ensureContrast(textColor, barBgColor)
            }
        }

        textBounds.setEmpty()
        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val textX = x + w / 2f
        val textY = y + h / 2f - textBounds.exactCenterY()
        canvas.drawText(text, textX, textY, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                isDragging = false
                pressedIndex = findChipAt(event.x, event.y)
                if (pressedIndex != null) invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (orientation == Orientation.VERTICAL) {
                    val dy = event.y - downY
                    if (!isDragging && abs(dy) > touchSlop) {
                        isDragging = true
                        pressedIndex = null
                    }
                    if (isDragging) {
                        verticalScrollPx = (verticalScrollPx - (event.y - lastY)).coerceIn(0f, maxScrollPx)
                        lastY = event.y
                        invalidate()
                    }
                } else {
                    val dx = event.x - downX
                    if (!isDragging && abs(dx) > touchSlop) {
                        isDragging = true
                        pressedIndex = null
                    }
                    if (isDragging) {
                        horizontalScrollPx = (horizontalScrollPx - (event.x - lastX)).coerceIn(0f, maxHorizontalScrollPx)
                        lastX = event.x
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val index = pressedIndex
                val wasDragging = isDragging
                pressedIndex = null
                isDragging = false
                if (!wasDragging && index != null && findChipAt(event.x, event.y) == index && index < candidates.size) {
                    listener?.onCandidateSelected(candidates[index])
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedIndex = null
                isDragging = false
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findChipAt(x: Float, y: Float): Int? {
        if (candidates.isEmpty()) return null
        if (orientation == Orientation.VERTICAL) {
            var chipY = paddingTop + 4f * density - verticalScrollPx
            for (i in candidates.indices) {
                if (y >= chipY && y <= chipY + chipHeightPx) return i
                chipY += chipHeightPx + verticalGapPx
            }
            return null
        }

        var chipX = paddingLeft.toFloat() - horizontalScrollPx
        for (i in candidates.indices) {
            val w = chipWidths.getOrElse(i) { minChipWidthPx }
            if (x >= chipX && x <= chipX + w) return i
            chipX += w + chipGapPx
        }
        return null
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = CandidatesView::class.java.name
        info.text = if (candidates.isEmpty()) "No candidates" else "Candidates: ${candidates.joinToString(", ")}"
        info.isClickable = candidates.isNotEmpty()
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (action == AccessibilityNodeInfo.ACTION_CLICK && candidates.isNotEmpty()) {
            listener?.onCandidateSelected(candidates.first())
            return true
        }
        return super.performAccessibilityAction(action, arguments)
    }

    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.text.add(if (candidates.isEmpty()) "No candidates" else candidates.firstOrNull().orEmpty())
    }

    fun interface OnCandidateSelectedListener {
        fun onCandidateSelected(text: String)
    }
}
