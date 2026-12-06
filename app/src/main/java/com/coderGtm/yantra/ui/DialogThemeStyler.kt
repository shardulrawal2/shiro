package com.coderGtm.yantra.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Enforces an explicit high-contrast dark surface palette across all menus, AlertDialogs,
 * and DialogFragments so text, inputs, switches, and borders remain 100% legible.
 */
object DialogThemeStyler {
    const val SURFACE_COLOR = 0xFF121212.toInt()
    const val ELEVATED_COLOR = 0xFF1E1E1E.toInt()
    const val PRIMARY_TEXT_COLOR = 0xFFFFFFFF.toInt()
    const val SECONDARY_TEXT_COLOR = 0xFFB0BEC5.toInt()
    const val ACCENT_COLOR = 0xFF00E676.toInt()
    const val DIVIDER_COLOR = 0xFF2A2A2A.toInt()

    fun pickContrastAccent(candidateColor: Int?): Int {
        if (candidateColor == null) return ACCENT_COLOR
        val contrast = ColorUtils.calculateContrast(candidateColor, SURFACE_COLOR)
        return if (contrast >= 4.5) candidateColor else ACCENT_COLOR
    }

    fun applyDarkDialogContainer(root: View) {
        val density = root.resources.displayMetrics.density
        root.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
            setColor(SURFACE_COLOR)
            setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
        }
        applyHierarchyStyling(root)
    }

    fun styleAlertDialog(dialog: AlertDialog, accentColor: Int = ACCENT_COLOR) {
        val effectiveAccent = pickContrastAccent(accentColor)
        dialog.window?.let { window ->
            val density = dialog.context.resources.displayMetrics.density
            window.setBackgroundDrawable(
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(SURFACE_COLOR)
                    setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
                },
            )
        }
        dialog.findViewById<View>(android.R.id.content)?.let { applyHierarchyStyling(it) }
        listOf(
            AlertDialog.BUTTON_POSITIVE,
            AlertDialog.BUTTON_NEGATIVE,
            AlertDialog.BUTTON_NEUTRAL,
        ).forEach { which ->
            dialog.getButton(which)?.setTextColor(
                if (which == AlertDialog.BUTTON_NEGATIVE) SECONDARY_TEXT_COLOR else effectiveAccent,
            )
        }
    }

    fun styleElevatedInput(editText: EditText) {
        val density = editText.resources.displayMetrics.density
        editText.setTextColor(PRIMARY_TEXT_COLOR)
        editText.setHintTextColor(SECONDARY_TEXT_COLOR)
        editText.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 8f * density
            setColor(ELEVATED_COLOR)
            setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
        }
        val hPad = (10f * density).toInt()
        val vPad = (8f * density).toInt()
        editText.setPadding(hPad, vPad, hPad, vPad)
    }

    fun styleSwitch(switchView: MaterialSwitch, accentColor: Int = ACCENT_COLOR) {
        val effectiveAccent = pickContrastAccent(accentColor)
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked),
        )
        switchView.thumbTintList = ColorStateList(
            states,
            intArrayOf(PRIMARY_TEXT_COLOR, SECONDARY_TEXT_COLOR),
        )
        switchView.trackTintList = ColorStateList(
            states,
            intArrayOf(effectiveAccent, DIVIDER_COLOR),
        )
    }

    private fun applyHierarchyStyling(view: View) {
        when (view) {
            is MaterialSwitch -> styleSwitch(view)
            is MaterialButton -> {
                if (view.backgroundTintList == null || view.backgroundTintList?.defaultColor == Color.TRANSPARENT) {
                    view.setTextColor(ACCENT_COLOR)
                }
            }
            is Button -> view.setTextColor(ACCENT_COLOR)
            is EditText -> styleElevatedInput(view)
            is TextView -> {
                if (view.currentTextColor == 0 || view.currentTextColor == Color.BLACK) {
                    view.setTextColor(PRIMARY_TEXT_COLOR)
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyHierarchyStyling(view.getChildAt(i))
            }
        }
    }
}
