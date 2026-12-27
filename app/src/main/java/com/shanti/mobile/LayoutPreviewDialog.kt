package com.shanti.mobile

import android.app.Dialog
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.ToggleButton
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import kotlin.math.roundToInt

/**
 * Read-only layout preview used from settings.
 *
 * Renders the selected layout in a [KeyboardView] with preview mode enabled so
 * taps never type, and exposes Normal/AltGr and Shift toggles to inspect every
 * output column of a fixed layout.
 */
class LayoutPreviewDialog : DialogFragment() {

    companion object {
        private const val ARG_LAYOUT_ID = "layout_id"

        fun newInstance(layoutId: String): LayoutPreviewDialog {
            return LayoutPreviewDialog().apply {
                arguments = Bundle().apply { putString(ARG_LAYOUT_ID, layoutId) }
            }
        }
    }

    private var altGr = false
    private var shifted = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val manager = LayoutManager.init(context)
        val layoutId = arguments?.getString(ARG_LAYOUT_ID) ?: manager.currentLayout

        val density = resources.displayMetrics.density
        val keyboard = KeyboardView(context, null).apply {
            setPreviewMode(true)
            setLayout(manager.buildKeyboardLayout(layoutId))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (260 * density).roundToInt(),
            )
        }

        val normalButton = RadioButton(context).apply {
            id = View.generateViewId()
            text = context.getString(R.string.layout_preview_normal)
        }
        val altGrButton = RadioButton(context).apply {
            id = View.generateViewId()
            text = context.getString(R.string.layout_preview_altgr)
        }
        val modeGroup = RadioGroup(context).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(normalButton, toggleParams())
            addView(altGrButton, toggleParams())
            check(normalButton.id)
            setOnCheckedChangeListener { _, checkedId ->
                altGr = checkedId == altGrButton.id
                keyboard.setAltGr(altGr)
            }
        }

        val shiftButton = ToggleButton(context).apply {
            textOn = context.getString(R.string.layout_preview_shift_on)
            textOff = context.getString(R.string.layout_preview_shift_off)
            isChecked = shifted
            setOnCheckedChangeListener { _, checked ->
                shifted = checked
                keyboard.setShifted(shifted)
            }
        }

        val padH = (16 * density).roundToInt()
        val padV = (8 * density).roundToInt()
        val creditsFooter = TextView(context).apply {
            text = LayoutCredits.formatPreviewFooter(layoutId, manager.displayName(layoutId))
            textSize = 12f
            setPadding(padH, padV, padH, padV)
            Linkify.addLinks(this, Linkify.WEB_URLS)
            movementMethod = LinkMovementMethod.getInstance()
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(keyboard)
            addView(modeGroup)
            addView(shiftButton, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            addView(creditsFooter, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }

        return AlertDialog.Builder(context)
            .setTitle(manager.displayName(layoutId))
            .setView(content)
            .setPositiveButton(android.R.string.ok, null)
            .create()
    }

    private fun toggleParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
}
