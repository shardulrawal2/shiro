package com.coderGtm.yantra.ui

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Centralized Shiro Design System theme/typography engine enforcing:
 * - Deep ink black canvas (#080A0F), clean modal surface (#10141C), card (#161C27) & hairline (#232B3A)
 * - Inter typography for UI chrome + Source Code Pro tabular numerals for terminal badges & counters
 * - Custom pill/card chooser modals replacing all stock AlertDialogs.
 */
object DialogThemeStyler {
    const val BG_CANVAS = 0xFF080A0F.toInt()
    const val SURFACE_COLOR = 0xFF10141C.toInt()
    const val CARD_COLOR = 0xFF161C27.toInt()
    const val ELEVATED_COLOR = 0xFF1E2636.toInt()
    const val PRIMARY_TEXT_COLOR = 0xFFF8FAFC.toInt()
    const val ROW_TITLE_COLOR = 0xFFF1F5F9.toInt()
    const val SECONDARY_TEXT_COLOR = 0xFF8B95A5.toInt()
    const val MICRO_TEXT_COLOR = 0xFF7C889B.toInt()
    const val ACCENT_COLOR = 0xFF4FC3F7.toInt()
    const val SUCCESS_COLOR = 0xFF00E676.toInt()
    const val DIVIDER_COLOR = 0xFF232B3A.toInt()

    data class ChooserRow(
        val title: String,
        val subtitle: String? = null,
        val badge: String? = null,
        val iconDrawable: Drawable? = null,
        val isMonoSubtitle: Boolean = false,
    )

    fun interRegular(ctx: Context): Typeface =
        runCatching { ResourcesCompat.getFont(ctx, R.font.inter_regular) }.getOrNull() ?: Typeface.SANS_SERIF

    fun interMedium(ctx: Context): Typeface =
        runCatching { ResourcesCompat.getFont(ctx, R.font.inter_medium) }.getOrNull() ?: Typeface.SANS_SERIF

    fun interSemiBold(ctx: Context): Typeface =
        runCatching { ResourcesCompat.getFont(ctx, R.font.inter_semibold) }.getOrNull() ?: Typeface.DEFAULT_BOLD

    fun monoFont(ctx: Context): Typeface =
        runCatching { ResourcesCompat.getFont(ctx, R.font.source_code_pro) }.getOrNull() ?: Typeface.MONOSPACE

    fun pickContrastAccent(candidateColor: Int?): Int {
        if (candidateColor == null) return ACCENT_COLOR
        val contrast = ColorUtils.calculateContrast(candidateColor, SURFACE_COLOR)
        return if (contrast >= 4.5) candidateColor else ACCENT_COLOR
    }

    fun computeOnAccentColor(accentColor: Int): Int {
        val lum = ColorUtils.calculateLuminance(accentColor)
        return if (lum > 0.38) BG_CANVAS else PRIMARY_TEXT_COLOR
    }

    fun applyDarkDialogContainer(root: View, accentColor: Int = ACCENT_COLOR) {
        val density = root.resources.displayMetrics.density
        root.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(SURFACE_COLOR)
            setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
        }
        applyHierarchyStyling(root, pickContrastAccent(accentColor))
    }

    fun applyCardSurface(view: View) {
        val density = view.resources.displayMetrics.density
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(CARD_COLOR)
            setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
        }
    }

    fun stylePrimaryCta(button: MaterialButton, accentColor: Int = ACCENT_COLOR) {
        val ctaBg = pickContrastAccent(accentColor)
        button.backgroundTintList = ColorStateList.valueOf(ctaBg)
        button.setTextColor(computeOnAccentColor(ctaBg))
        button.cornerRadius = (12f * button.resources.displayMetrics.density).toInt()
        button.typeface = interSemiBold(button.context)
    }

    fun styleSecondaryPill(button: MaterialButton) {
        button.backgroundTintList = ColorStateList.valueOf(ELEVATED_COLOR)
        button.strokeColor = ColorStateList.valueOf(DIVIDER_COLOR)
        button.strokeWidth = (1f * button.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        button.setTextColor(ROW_TITLE_COLOR)
        button.cornerRadius = (999f * button.resources.displayMetrics.density).toInt()
        button.typeface = interMedium(button.context)
    }

    fun styleAlertDialog(dialog: AlertDialog, accentColor: Int = ACCENT_COLOR) {
        val effectiveAccent = pickContrastAccent(accentColor)
        dialog.window?.let { window ->
            val density = dialog.context.resources.displayMetrics.density
            window.setBackgroundDrawable(
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 24f * density
                    setColor(SURFACE_COLOR)
                    setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
                },
            )
        }
        dialog.findViewById<View>(android.R.id.content)?.let { applyHierarchyStyling(it, effectiveAccent) }
        listOf(
            AlertDialog.BUTTON_POSITIVE,
            AlertDialog.BUTTON_NEGATIVE,
            AlertDialog.BUTTON_NEUTRAL,
        ).forEach { which ->
            dialog.getButton(which)?.apply {
                typeface = interSemiBold(context)
                setTextColor(if (which == AlertDialog.BUTTON_NEGATIVE) SECONDARY_TEXT_COLOR else effectiveAccent)
            }
        }
    }

    fun styleElevatedInput(editText: EditText) {
        val density = editText.resources.displayMetrics.density
        editText.setTextColor(ROW_TITLE_COLOR)
        editText.setHintTextColor(SECONDARY_TEXT_COLOR)
        editText.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * density
            setColor(CARD_COLOR)
            setStroke((1f * density).toInt().coerceAtLeast(1), DIVIDER_COLOR)
        }
        val hPad = (14f * density).toInt()
        val vPad = (11f * density).toInt()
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

    /**
     * Replaces stock Android AlertDialog.setItems() menus & contact/app disambiguation choosers
     * with a crisp, Inter-styled Shiro modal card shell.
     */
    fun showActionChooserModal(
        context: Context,
        title: String,
        subtitle: String? = null,
        rows: List<ChooserRow>,
        accentColor: Int = ACCENT_COLOR,
        cancelLabel: String = context.getString(R.string.close),
        onSelected: (Int) -> Unit,
        onCancelled: (() -> Unit)? = null,
    ): Dialog {
        val dialog = Dialog(context, R.style.Theme_Yantra_Dialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_shiro_chooser, null)
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val titleTv = root.findViewById<TextView>(R.id.chooserTitleText)
        val subTv = root.findViewById<TextView>(R.id.chooserSubtitleText)
        val rv = root.findViewById<RecyclerView>(R.id.chooserRecyclerView)
        val cancelBtn = root.findViewById<MaterialButton>(R.id.chooserCancelBtn)

        titleTv.text = title
        titleTv.setTextColor(PRIMARY_TEXT_COLOR)
        if (!subtitle.isNullOrBlank()) {
            subTv.visibility = View.VISIBLE
            subTv.text = subtitle
        }
        cancelBtn.text = cancelLabel
        styleSecondaryPill(cancelBtn)

        var chosen = false
        val effectiveAccent = pickContrastAccent(accentColor)
        rv.layoutManager = LinearLayoutManager(context)
        rv.adapter = ChooserAdapter(rows, effectiveAccent) { idx ->
            chosen = true
            dialog.dismiss()
            onSelected(idx)
        }

        cancelBtn.setOnClickListener {
            dialog.dismiss()
            if (!chosen) onCancelled?.invoke()
        }
        dialog.setOnCancelListener {
            if (!chosen) onCancelled?.invoke()
        }
        dialog.show()
        return dialog
    }

    private class ChooserAdapter(
        private val items: List<ChooserRow>,
        private val accentColor: Int,
        private val onClick: (Int) -> Unit,
    ) : RecyclerView.Adapter<ChooserAdapter.RowVH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowVH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_shiro_chooser_row, parent, false)
            return RowVH(v)
        }

        override fun onBindViewHolder(holder: RowVH, position: Int) {
            holder.bind(items[position], position == items.lastIndex, position)
        }

        override fun getItemCount(): Int = items.size

        inner class RowVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val icon = itemView.findViewById<ImageView>(R.id.chooserRowIcon)
            private val title = itemView.findViewById<TextView>(R.id.chooserRowTitle)
            private val sub = itemView.findViewById<TextView>(R.id.chooserRowSubtitle)
            private val badge = itemView.findViewById<TextView>(R.id.chooserRowBadge)
            private val divider = itemView.findViewById<View>(R.id.chooserRowDivider)

            fun bind(item: ChooserRow, isLast: Boolean, pos: Int) {
                title.text = item.title
                if (item.iconDrawable != null) {
                    icon.visibility = View.VISIBLE
                    icon.setImageDrawable(item.iconDrawable)
                } else {
                    icon.visibility = View.GONE
                }
                if (!item.subtitle.isNullOrBlank()) {
                    sub.visibility = View.VISIBLE
                    sub.text = item.subtitle
                    sub.typeface = if (item.isMonoSubtitle) monoFont(itemView.context) else interRegular(itemView.context)
                } else {
                    sub.visibility = View.GONE
                }
                if (!item.badge.isNullOrBlank()) {
                    badge.visibility = View.VISIBLE
                    badge.text = item.badge
                    badge.setTextColor(accentColor)
                } else {
                    badge.visibility = View.GONE
                }
                divider.visibility = if (isLast) View.GONE else View.VISIBLE
                itemView.setOnClickListener { onClick(pos) }
            }
        }
    }

    private fun applyHierarchyStyling(view: View, accentColor: Int = ACCENT_COLOR) {
        when (view) {
            is MaterialSwitch -> styleSwitch(view, accentColor)
            is MaterialButton -> {
                if (view.backgroundTintList == null || view.backgroundTintList?.defaultColor == Color.TRANSPARENT) {
                    view.setTextColor(accentColor)
                }
            }
            is Button -> view.setTextColor(accentColor)
            is EditText -> styleElevatedInput(view)
            is TextView -> {
                if (view.currentTextColor == 0 || view.currentTextColor == Color.BLACK) {
                    view.setTextColor(ROW_TITLE_COLOR)
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyHierarchyStyling(view.getChildAt(i), accentColor)
            }
        }
    }
}
