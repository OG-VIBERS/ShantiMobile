package com.shanti.mobile

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Built-in Material You emoji panel toggled from the Row 5 Emoji key.
 */
class EmojiPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private val categories = linkedMapOf(
        "Smileys" to listOf(
            "😀", "😁", "😂", "🤣", "😊", "😍", "🥰", "🤩", "😎", "🤔", "😅", "😇", "😉", "🙃",
            "😌", "😋", "🤗", "🤭", "🤫", "🫡", "🥳", "😭", "😢", "😤", "😴", "🤯", "🙏", "🤝",
        ),
        "Bangla" to listOf(
            "🇧🇩", "🌿", "🌾", "🌧", "☕", "🍵", "📖", "✍", "🎵", "🎨", "🚀", "💡", "🏡", "🌸",
            "🌺", "🌻", "🌼", "🦚", "🐅", "⛵", "🌙", "⭐", "☀", "🌈", "🔥", "✨", "💯", "❤",
        ),
        "Gestures" to listOf(
            "👍", "👎", "👌", "✌", "🤞", "👋", "🙌", "👏", "💪", "🫶", "☝", "👉", "👈", "👆",
            "👇", "✋", "🖐", "🤙", "👊", "✊", "🤜", "🤛", "🙏", "🤲", "💙", "💚", "💜", "💛",
        ),
        "Objects" to listOf(
            "📱", "💻", "⌨", "🎧", "📷", "🎬", "📝", "📌", "📎", "🔔", "⏰", "📅", "🔒", "🔑",
            "⚡", "🛠", "📦", "🎁", "🎉", "🏆", "⚽", "🏏", "🍔", "🍕", "🍰", "🍎", "🚗", "✈",
        ),
    )

    private var activeCategory = "Smileys"
    private val tabContainer: LinearLayout
    private val grid: GridLayout
    private val surfaceContainerColor: Int
    private val cardColor: Int
    private val onSurfaceColor: Int
    private val primaryContainerColor: Int
    private val onPrimaryContainerColor: Int
    private val actionColor: Int

    private var onEmojiSelected: ((String) -> Unit)? = null
    private var onCloseListener: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        val isNight = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

        context.theme.obtainStyledAttributes(
            intArrayOf(
                com.google.android.material.R.attr.colorSurfaceContainer,
                com.google.android.material.R.attr.colorSurfaceContainerHighest,
                com.google.android.material.R.attr.colorOnSurface,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.attr.colorSecondaryContainer,
            ),
        ).use { ta ->
            surfaceContainerColor = ta.getColor(0, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
            val highest = ta.getColor(1, if (isNight) 0xFF36343B.toInt() else 0xFFFFFFFF.toInt())
            cardColor = if (isNight) highest else 0xFFFFFFFF.toInt()
            onSurfaceColor = ta.getColor(2, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            primaryContainerColor = ta.getColor(3, if (isNight) 0xFF4F378B.toInt() else 0xFFEADDFF.toInt())
            onPrimaryContainerColor = ta.getColor(4, if (isNight) 0xFFEADDFF.toInt() else 0xFF21005D.toInt())
            actionColor = ta.getColor(5, if (isNight) 0xFF4A4458.toInt() else 0xFFE8DEF8.toInt())
        }

        setBackgroundColor(surfaceContainerColor)
        setPadding(dp(6), dp(6), dp(6), dp(6))

        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
        }

        val abcBtn = TextView(context).apply {
            text = "ABC"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(onSurfaceColor)
            background = pill(actionColor, dp(12).toFloat())
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { onCloseListener?.invoke() }
        }
        topBar.addView(abcBtn)

        tabContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
        }
        topBar.addView(tabContainer)
        addView(topBar)

        grid = GridLayout(context).apply {
            columnCount = 7
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(6)
            }
            addView(grid)
        }
        addView(scroll)

        renderTabs()
        renderGrid()
    }

    fun setCallbacks(
        onSelect: (String) -> Unit,
        onClose: () -> Unit,
    ) {
        onEmojiSelected = onSelect
        onCloseListener = onClose
    }

    private fun renderTabs() {
        tabContainer.removeAllViews()
        for (name in categories.keys) {
            val active = name == activeCategory
            val tab = TextView(context).apply {
                text = name
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(if (active) onPrimaryContainerColor else onSurfaceColor)
                background = if (active) pill(primaryContainerColor, dp(12).toFloat()) else null
                setPadding(dp(9), dp(5), dp(9), dp(5))
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(4) }
                setOnClickListener {
                    activeCategory = name
                    renderTabs()
                    renderGrid()
                }
            }
            tabContainer.addView(tab)
        }
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val list = categories[activeCategory].orEmpty()
        for (emoji in list) {
            val cell = TextView(context).apply {
                text = emoji
                textSize = 20f
                gravity = Gravity.CENTER
                background = pill(cardColor, dp(8).toFloat())
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(42)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                layoutParams = lp
                setOnClickListener { onEmojiSelected?.invoke(emoji) }
            }
            grid.addView(cell)
        }
    }

    private fun pill(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    private fun dp(value: Int): Int = (value * density).toInt()
}
