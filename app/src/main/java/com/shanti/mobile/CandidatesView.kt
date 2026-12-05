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
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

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
    private var cornerRadiusPx = 0f

    private var selectedIndex: Int = -1
    private var pressedIndex: Int? = null

    /** Reusable text bounds to avoid per-draw allocations. */
    private val textBounds = Rect()

    private var minTouchTargetPx = 0f

    init {
        val density = context.resources.displayMetrics.density
        chipHeightPx = 48f * density // 48dp minimum touch target
        chipGapPx = 8f * density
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

    /** Show candidate suggestions. Clears previous selection. */
    fun showCandidates(candidates: List<String>) {
        this.candidates = candidates
        selectedIndex = -1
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

        // Compute chip width based on available width (max 5 chips visible)
        val availableWidth = widthSize.toFloat() - paddingLeft - paddingRight
        val maxVisible = minOf(candidates.size, 5)
        val totalGaps = (maxVisible - 1) * chipGapPx
        chipWidthPx = if (maxVisible > 0) (availableWidth - totalGaps) / maxVisible else 0f

        // Ensure minimum chip width (48dp touch target)
        val minChipWidth = 48f * resources.displayMetrics.density
        if (chipWidthPx < minChipWidth && candidates.size > 0) {
            chipWidthPx = minChipWidth
        }

        setMeasuredDimension(widthSize, heightSize.coerceAtLeast((chipHeightPx + paddingTop + paddingBottom).toInt()))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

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
                val index = findChipAt(event.x, event.y)
                if (index != null && index < candidates.size) {
                    pressedIndex = index
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val index = findChipAt(event.x, event.y)
                if (pressedIndex != null && index != pressedIndex) {
                    pressedIndex = null
                    invalidate()
                } else if (pressedIndex == null && index != null) {
                    pressedIndex = index
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val index = pressedIndex
                pressedIndex = null
                invalidate()
                if (index != null && findChipAt(event.x, event.y) == index && index < candidates.size) {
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
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findChipAt(x: Float, y: Float): Int? {
        var chipX = paddingLeft.toFloat()
        val density = resources.displayMetrics.density
        val minChipWidth = 48f * density
        for ((i, _) in candidates.withIndex()) {
            // Expand hit area to minTouchTargetPx for accessibility
            val hitLeft = chipX - kotlin.math.max(0f, (minTouchTargetPx - chipWidthPx) / 2)
            val hitRight = chipX + chipWidthPx + kotlin.math.max(0f, (minTouchTargetPx - chipWidthPx) / 2)
            val hitTop = paddingTop.toFloat() - kotlin.math.max(0f, (minTouchTargetPx - chipHeightPx) / 2)
            val hitBottom = paddingTop.toFloat() + chipHeightPx + kotlin.math.max(0f, (minTouchTargetPx - chipHeightPx) / 2)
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
