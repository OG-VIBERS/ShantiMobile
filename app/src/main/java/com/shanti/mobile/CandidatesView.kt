package com.shanti.mobile

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
 * Candidate bar showing suggestion chips above the keyboard.
 *
 * Renders horizontally scrolling candidate chips with Material You styling:
 * surface container background, primary tint for selected chip, content descriptions
 * for accessibility. Tapping a chip reports the candidate text through
 * [OnCandidateSelectedListener].
 *
 * Each chip has a minimum 48×48dp touch target per Material Design accessibility
 * requirements.
 */
class CandidatesView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var candidates: List<String> = emptyList()
    private var listener: OnCandidateSelectedListener? = null

    private var chipWidthPx = 0f
    private var chipHeightPx = 0f
    private var chipGapPx = 0f
    private var verticalGapPx = 0f
    private var cornerRadiusPx = 0f

    private var orientation = Orientation.HORIZONTAL
    private var verticalScrollPx = 0f
    private var maxScrollPx = 0f
    private var downY = 0f
    private var lastY = 0f
    private var isDragging = false

    private val touchSlop: Int by lazy { ViewConfiguration.get(context).scaledTouchSlop }

    private var selectedIndex: Int = -1
    private var pressedIndex: Int? = null

    /** Reusable text bounds to avoid per-draw allocations. */
    private val textBounds = Rect()

    private var minTouchTargetPx = 0f

    init {
        val density = context.resources.displayMetrics.density
        chipHeightPx = 48f * density // 48dp minimum touch target
        chipGapPx = 8f * density
        verticalGapPx = 6f * density
        cornerRadiusPx = 24f * density
        minTouchTargetPx = 48f * density

        chipPaint.style = Paint.Style.FILL
        textPaint.style = Paint.Style.FILL
        textPaint.textAlign = Paint.Align.CENTER
        selectedPaint.style = Paint.Style.FILL
        selectedPaint.alpha = 90

        loadThemeColors()
    }

    private fun loadThemeColors() {
        val attrs = intArrayOf(
            com.google.android.material.R.attr.colorSurfaceContainer,
            com.google.android.material.R.attr.colorOnSurface,
            com.google.android.material.R.attr.colorPrimary,
        )
        context.theme.obtainStyledAttributes(attrs).use { ta ->
            chipPaint.color = ta.getColor(0, 0xFFF7F2FA.toInt())   // colorSurfaceContainer
            textPaint.color = ta.getColor(1, 0xFF1C1B1F.toInt())   // colorOnSurface
            selectedPaint.color = ta.getColor(2, 0xFF6750A4.toInt()) // colorPrimary
        }
    }

    /** Orientation of the candidate strip. */
    enum class Orientation { HORIZONTAL, VERTICAL }

    /** Switch between a single scrolling row and a stacked, scrollable list. */
    fun setOrientation(orientation: Orientation) {
        this.orientation = orientation
        verticalScrollPx = 0f
        pressedIndex = null
        selectedIndex = -1
        requestLayout()
        invalidate()
    }

    /** Show candidate suggestions. Clears previous selection. */
    fun showCandidates(candidates: List<String>) {
        this.candidates = candidates
        selectedIndex = -1
        verticalScrollPx = verticalScrollPx.coerceIn(0f, maxScrollPx)
        requestLayout()
        invalidate()
    }

    fun clear() {
        candidates = emptyList()
        selectedIndex = -1
        requestLayout()
        invalidate()
    }

    fun setOnCandidateSelectedListener(l: OnCandidateSelectedListener) {
        listener = l
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = View.MeasureSpec.getSize(widthMeasureSpec)
        val heightSize = View.MeasureSpec.getSize(heightMeasureSpec)

        val availableWidth = widthSize.toFloat() - paddingLeft - paddingRight

        if (orientation == Orientation.VERTICAL) {
            chipWidthPx = availableWidth
            val visibleRows = min(candidates.size, 3)
            val totalHeight = if (candidates.isEmpty()) {
                0f
            } else {
                candidates.size * chipHeightPx + (candidates.size - 1) * verticalGapPx
            }
            val desiredHeight = if (visibleRows == 0) {
                0f
            } else {
                visibleRows * chipHeightPx + (visibleRows - 1) * verticalGapPx
            }
            maxScrollPx = max(0f, totalHeight - desiredHeight)
            verticalScrollPx = verticalScrollPx.coerceIn(0f, maxScrollPx)
            val measured = (desiredHeight + paddingTop + paddingBottom).toInt()
            setMeasuredDimension(widthSize, min(measured, heightSize))
            return
        }

        // Compute chip width based on available width (max 5 chips visible)
        val maxVisible = minOf(candidates.size, 5)
        val totalGaps = (maxVisible - 1) * chipGapPx
        chipWidthPx = if (maxVisible > 0) (availableWidth - totalGaps) / maxVisible else 0f

        // Ensure minimum chip width (48dp touch target)
        val minChipWidth = 48f * resources.displayMetrics.density
        if (chipWidthPx < minChipWidth && candidates.size > 0) {
            chipWidthPx = minChipWidth
        }

        maxScrollPx = 0f
        val desiredHeight = if (candidates.isEmpty()) {
            0
        } else {
            (chipHeightPx + paddingTop + paddingBottom).toInt()
        }
        setMeasuredDimension(
            widthSize,
            if (heightSize > 0) min(desiredHeight, heightSize) else desiredHeight,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (orientation == Orientation.VERTICAL) {
            var y = paddingTop - verticalScrollPx
            for ((i, candidate) in candidates.withIndex()) {
                if (y + chipHeightPx >= paddingTop && y <= height - paddingBottom) {
                    drawChip(
                        canvas,
                        candidate,
                        paddingLeft.toFloat(),
                        y,
                        chipWidthPx,
                        chipHeightPx,
                        i == selectedIndex,
                        i == pressedIndex,
                    )
                }
                y += chipHeightPx + verticalGapPx
            }
            return
        }

        var x = paddingLeft.toFloat()
        val y = paddingTop.toFloat()
        for ((i, candidate) in candidates.withIndex()) {
            drawChip(canvas, candidate, x, y, chipWidthPx, chipHeightPx, i == selectedIndex, i == pressedIndex)
            x += chipWidthPx + chipGapPx
        }
    }

    private fun drawChip(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        isSelected: Boolean,
        isPressed: Boolean,
    ) {
        val rect = RectF(x, y, x + width, y + height)
        chipPaint.color = when {
            isPressed -> selectedPaint.color // pressed tint
            isSelected -> selectedPaint.color // selected tint
            else -> chipPaint.color // default surface
        }
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, chipPaint)

        textPaint.textSize = height * 0.45f
        textBounds.setEmpty()
        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val textX = x + width / 2f
        val textY = y + height / 2f + textBounds.height() / 2f
        textPaint.color = if (isPressed || isSelected) 0xFFFFFFFF.toInt() else textPaint.color
        canvas.drawText(text, textX, textY, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.y
                lastY = event.y
                isDragging = false
                val index = findChipAt(event.x, event.y)
                if (index != null && index < candidates.size) {
                    pressedIndex = index
                    invalidate()
                }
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
                        verticalScrollPx =
                            (verticalScrollPx - (event.y - lastY)).coerceIn(0f, maxScrollPx)
                        lastY = event.y
                        invalidate()
                    }
                } else {
                    val index = findChipAt(event.x, event.y)
                    if (pressedIndex != null && index != pressedIndex) {
                        pressedIndex = null
                        invalidate()
                    } else if (pressedIndex == null && index != null) {
                        pressedIndex = index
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
                invalidate()
                if (!wasDragging &&
                    index != null &&
                    findChipAt(event.x, event.y) == index &&
                    index < candidates.size
                ) {
                    selectedIndex = index
                    invalidate()
                    val text = candidates[index]
                    listener?.onCandidateSelected(text)
                    selectedIndex = -1
                    invalidate()
                }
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
        if (orientation == Orientation.VERTICAL) {
            var chipY = paddingTop - verticalScrollPx
            for ((i, _) in candidates.withIndex()) {
                val hitLeft = paddingLeft.toFloat()
                val hitRight = hitLeft + chipWidthPx
                val hitTop = chipY - max(0f, (minTouchTargetPx - chipHeightPx) / 2)
                val hitBottom = chipY + chipHeightPx +
                    max(0f, (minTouchTargetPx - chipHeightPx) / 2)
                if (x >= hitLeft && x <= hitRight && y >= hitTop && y <= hitBottom) {
                    return i
                }
                chipY += chipHeightPx + verticalGapPx
            }
            return null
        }

        var chipX = paddingLeft.toFloat()
        for ((i, _) in candidates.withIndex()) {
            // Expand hit area to minTouchTargetPx for accessibility
            val hitLeft = chipX - max(0f, (minTouchTargetPx - chipWidthPx) / 2)
            val hitRight = chipX + chipWidthPx + max(0f, (minTouchTargetPx - chipWidthPx) / 2)
            val hitTop = paddingTop.toFloat() - max(0f, (minTouchTargetPx - chipHeightPx) / 2)
            val hitBottom = paddingTop.toFloat() + chipHeightPx +
                max(0f, (minTouchTargetPx - chipHeightPx) / 2)
            if (x >= hitLeft && x <= hitRight && y >= hitTop && y <= hitBottom) {
                return i
            }
            chipX += chipWidthPx + chipGapPx
        }
        return null
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = CandidatesView::class.java.name
        info.text = if (candidates.isEmpty()) "No candidates" else "Candidates: ${candidates.joinToString(", ")}"
        info.isClickable = true
        if (candidates.isNotEmpty()) {
            info.addAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.text.add(if (candidates.isEmpty()) "No candidates" else candidates.firstOrNull() ?: "")
    }

    /** Interface for candidate selection callbacks. */
    fun interface OnCandidateSelectedListener {
        fun onCandidateSelected(text: String)
    }
}
