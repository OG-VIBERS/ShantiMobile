package com.shanti.mobile

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Gboard-style Material You emoji panel (Unicode 15.0 / 15.1 / 16.0).
 *
 * Layout:
 * - Compact category title at top
 * - Scrollable 8-column flat emoji grid (clean Gboard density)
 * - Bottom bar: `ABC` return pill, scrollable category icon tabs, and `⌫` Backspace
 */
class EmojiPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private val recents = RecentEmojis(maxItems = 28)
    private var activeCategoryId = "smileys"

    private val categoryTitle: TextView
    private val tabContainer: LinearLayout
    private val grid: GridLayout
    private val emptyHint: TextView

    private val surfaceContainerColor: Int
    private val onSurfaceColor: Int
    private val primaryContainerColor: Int
    private val onPrimaryContainerColor: Int
    private val actionColor: Int
    private val onActionColor: Int

    private var onEmojiSelected: ((String) -> Unit)? = null
    private var onBackspaceListener: (() -> Unit)? = null
    private var onCloseListener: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        val isNight = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

        context.theme.obtainStyledAttributes(
            intArrayOf(
                com.google.android.material.R.attr.colorSurfaceContainer,
                com.google.android.material.R.attr.colorOnSurface,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
            ),
        ).use { ta ->
            surfaceContainerColor = ta.getColor(0, if (isNight) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt())
            onSurfaceColor = ta.getColor(1, if (isNight) 0xFFE6E0E9.toInt() else 0xFF1D1B20.toInt())
            primaryContainerColor = ta.getColor(2, if (isNight) 0xFF4F378B.toInt() else 0xFFEADDFF.toInt())
            onPrimaryContainerColor = ta.getColor(3, if (isNight) 0xFFEADDFF.toInt() else 0xFF21005D.toInt())
            actionColor = ta.getColor(4, if (isNight) 0xFF4A4458.toInt() else 0xFFE8DEF8.toInt())
            onActionColor = ta.getColor(5, if (isNight) 0xFFE8DEF8.toInt() else 0xFF1D192B.toInt())
        }

        val resolvedOnSurface = ContrastColors.ensureContrast(onSurfaceColor, surfaceContainerColor)
        val resolvedOnAction = ContrastColors.ensureContrast(onActionColor, actionColor)

        setBackgroundColor(surfaceContainerColor)
        setPadding(dp(4), dp(4), dp(4), dp(2))

        categoryTitle = TextView(context).apply {
            textSize = 11f
            setTextColor(resolvedOnSurface)
            alpha = 0.72f
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        addView(categoryTitle)

        emptyHint = TextView(context).apply {
            text = "Recently used emojis appear here."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(resolvedOnSurface)
            alpha = 0.65f
            visibility = GONE
            setPadding(0, dp(32), 0, dp(32))
        }

        grid = GridLayout(context).apply {
            columnCount = 8
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        val gridHost = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(emptyHint)
            addView(grid)
        }

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(gridHost)
        }
        addView(scroll)

        // Gboard-style bottom navigation strip: ABC | category icons | Backspace
        val bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply {
                topMargin = dp(2)
            }
        }

        val abcBtn = TextView(context).apply {
            text = "ABC"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(resolvedOnAction)
            background = pill(actionColor, dp(14).toFloat())
            setPadding(dp(11), dp(6), dp(11), dp(6))
            setOnClickListener { onCloseListener?.invoke() }
        }
        bottomBar.addView(abcBtn)

        tabContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            addView(tabContainer)
        }
        bottomBar.addView(tabScroll)

        val delBtn = TextView(context).apply {
            text = "⌫"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(resolvedOnAction)
            background = pill(actionColor, dp(14).toFloat())
            setPadding(dp(11), dp(4), dp(11), dp(4))
            setOnClickListener { onBackspaceListener?.invoke() }
        }
        bottomBar.addView(delBtn)

        addView(bottomBar)

        renderTabs()
        renderGrid()
    }

    fun setCallbacks(
        onSelect: (String) -> Unit,
        onBackspace: () -> Unit,
        onClose: () -> Unit,
    ) {
        onEmojiSelected = onSelect
        onBackspaceListener = onBackspace
        onCloseListener = onClose
    }

    private fun renderTabs() {
        tabContainer.removeAllViews()
        for (cat in EmojiCatalog.categories) {
            val active = cat.id == activeCategoryId
            val tab = TextView(context).apply {
                text = cat.icon
                textSize = 15f
                gravity = Gravity.CENTER
                contentDescription = cat.label
                setTextColor(
                    if (active) {
                        ContrastColors.ensureContrast(onPrimaryContainerColor, primaryContainerColor)
                    } else {
                        ContrastColors.ensureContrast(onSurfaceColor, surfaceContainerColor)
                    },
                )
                background = if (active) pill(primaryContainerColor, dp(12).toFloat()) else null
                setPadding(dp(8), dp(4), dp(8), dp(4))
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(2) }
                setOnClickListener {
                    activeCategoryId = cat.id
                    renderTabs()
                    renderGrid()
                }
            }
            tabContainer.addView(tab)
        }
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val cat = EmojiCatalog.categories.firstOrNull { it.id == activeCategoryId }
            ?: EmojiCatalog.categories[1]
        categoryTitle.text = cat.label

        val glyphs = if (cat.id == "recent") {
            recents.list()
        } else {
            cat.entries.map { it.glyph }
        }

        emptyHint.visibility = if (glyphs.isEmpty()) VISIBLE else GONE
        for (glyph in glyphs) {
            val cell = TextView(context).apply {
                text = glyph
                textSize = 21f
                gravity = Gravity.CENTER
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(38)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                layoutParams = lp
                setOnClickListener {
                    recents.record(glyph)
                    onEmojiSelected?.invoke(glyph)
                }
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
