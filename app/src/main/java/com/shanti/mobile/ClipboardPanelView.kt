package com.shanti.mobile

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * In-IME clipboard history panel matching the Material You single-window spec.
 *
 * Shows pinned and recent text clips with tap-to-paste, pin toggle, and delete.
 */
class ClipboardPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private val listContainer: LinearLayout
    private val surfaceContainerColor: Int
    private val surfaceContainerHighColor: Int
    private val cardColor: Int
    private val onSurfaceColor: Int
    private val outlineColor: Int
    private val primaryContainerColor: Int
    private val onPrimaryContainerColor: Int
    private val actionColor: Int
    private val onActionColor: Int

    private var onPasteListener: ((String) -> Unit)? = null
    private var onPinListener: ((Long) -> Unit)? = null
    private var onDeleteListener: ((Long) -> Unit)? = null
    private var onCloseListener: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        val isNight = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

        context.theme.obtainStyledAttributes(
            intArrayOf(
                com.google.android.material.R.attr.colorSurfaceContainer,
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                com.google.android.material.R.attr.colorSurfaceContainerHighest,
                com.google.android.material.R.attr.colorOnSurface,
                com.google.android.material.R.attr.colorOutline,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
            ),
        ).use { ta ->
            surfaceContainerColor = ta.getColor(0, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
            surfaceContainerHighColor = ta.getColor(1, if (isNight) 0xFF2B2930.toInt() else 0xFFECE6F0.toInt())
            val highest = ta.getColor(2, if (isNight) 0xFF36343B.toInt() else 0xFFFFFFFF.toInt())
            cardColor = if (isNight) highest else 0xFFFFFFFF.toInt()
            onSurfaceColor = ta.getColor(3, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            outlineColor = ta.getColor(4, 0xFF49454F.toInt())
            primaryContainerColor = ta.getColor(5, if (isNight) 0xFF4F378B.toInt() else 0xFFEADDFF.toInt())
            onPrimaryContainerColor = ta.getColor(6, if (isNight) 0xFFEADDFF.toInt() else 0xFF21005D.toInt())
            actionColor = ta.getColor(7, if (isNight) 0xFF4A4458.toInt() else 0xFFE8DEF8.toInt())
            onActionColor = ta.getColor(8, if (isNight) 0xFFE8DEF8.toInt() else 0xFF1D192B.toInt())
        }

        setBackgroundColor(surfaceContainerColor)
        val pad = dp(8)
        setPadding(pad, dp(6), pad, dp(6))

        // Header row: title + ABC back button
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
        }
        val title = TextView(context).apply {
            text = "Clipboard"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContrastColors.ensureContrast(onSurfaceColor, surfaceContainerColor))
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "ABC"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(ContrastColors.ensureContrast(onActionColor, actionColor))
            background = pillDrawable(actionColor, dp(12).toFloat())
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { onCloseListener?.invoke() }
        }
        header.addView(title)
        header.addView(closeBtn)
        addView(header)

        listContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
            }
            addView(listContainer)
        }
        addView(scroll)
    }

    fun setCallbacks(
        onPaste: (String) -> Unit,
        onPin: (Long) -> Unit,
        onDelete: (Long) -> Unit,
        onClose: () -> Unit,
    ) {
        onPasteListener = onPaste
        onPinListener = onPin
        onDeleteListener = onDelete
        onCloseListener = onClose
    }

    fun render(items: List<ClipItem>) {
        listContainer.removeAllViews()
        if (items.isEmpty()) {
            val empty = TextView(context).apply {
                text = "Copied text will appear here."
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(ContrastColors.ensureContrast(onSurfaceColor, surfaceContainerColor))
                alpha = 0.65f
                setPadding(0, dp(28), 0, dp(28))
            }
            listContainer.addView(empty)
            return
        }

        val cardTextColor = ContrastColors.ensureContrast(onSurfaceColor, cardColor)

        for (item in items) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), outlineColor)
                }
                setPadding(dp(10), dp(8), dp(6), dp(8))
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
            }

            val textView = TextView(context).apply {
                text = item.text
                textSize = 13f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(cardTextColor)
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onPasteListener?.invoke(item.text) }
            }

            val pinBg = if (item.pinned) primaryContainerColor else surfaceContainerHighColor
            val pinFg = ContrastColors.ensureContrast(
                if (item.pinned) onPrimaryContainerColor else onSurfaceColor,
                pinBg,
            )
            val pinBtn = TextView(context).apply {
                text = if (item.pinned) "Pinned" else "Pin"
                textSize = 11f
                setTextColor(pinFg)
                background = pillDrawable(pinBg, dp(10).toFloat())
                setPadding(dp(8), dp(4), dp(8), dp(4))
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(6) }
                setOnClickListener { onPinListener?.invoke(item.id) }
            }

            val delBtn = TextView(context).apply {
                text = "✕"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(cardTextColor)
                alpha = 0.75f
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setOnClickListener { onDeleteListener?.invoke(item.id) }
            }

            row.addView(textView)
            row.addView(pinBtn)
            row.addView(delBtn)
            listContainer.addView(row)
        }
    }

    private fun pillDrawable(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    private fun dp(value: Int): Int = (value * density).toInt()
}
