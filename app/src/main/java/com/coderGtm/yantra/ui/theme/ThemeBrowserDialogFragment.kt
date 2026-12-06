package com.coderGtm.yantra.ui.theme

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.DialogThemeBrowserBinding
import com.coderGtm.yantra.databinding.ItemThemePreviewCardBinding
import com.coderGtm.yantra.theme.ThemePalette
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.button.MaterialButton

/**
 * Visual Design-Movement & Classic Theme Gallery (SCR-04) with 2-column live swatches,
 * category filter pills, active ring + checkmark badge, and 8-Slot Studio launch.
 */
class ThemeBrowserDialogFragment : DialogFragment() {

    private var _binding: DialogThemeBrowserBinding? = null
    private val binding get() = _binding!!

    private var selectedFilter = FILTER_ALL
    private val filterButtons = mutableMapOf<String, MaterialButton>()
    private lateinit var adapter: PreviewAdapter

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
        return super.onCreateDialog(savedInstanceState)
    }

    override fun onStart() {
        super.onStart()
        val maxHeight = (resources.displayMetrics.heightPixels * 0.86f).toInt().coerceAtLeast(480)
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogThemeBrowserBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        DialogThemeStyler.applyDarkDialogContainer(binding.themeBrowserShell)
        val prefs = (requireActivity().application as YantraApplication).prefs
        val activeId = prefs.theme

        adapter = PreviewAdapter(
            activeThemeId = activeId,
            onSelect = { chosen ->
                prefs.theme = chosen.id
                setFragmentResult(
                    ThemeDesignerDialogFragment.RESULT_KEY,
                    bundleOf(ThemeDesignerDialogFragment.RESULT_UPDATED to true),
                )
                dismiss()
            },
        )

        binding.themeBrowserRecycler.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.themeBrowserRecycler.adapter = adapter

        buildFilterPills()
        applyFilter(FILTER_ALL)

        binding.themeCustomDesignerBtn.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            ThemeDesignerDialogFragment().show(fm, ThemeDesignerDialogFragment.TAG)
        }
        binding.themeBrowserCloseBtn.setOnClickListener { dismiss() }
    }

    private fun buildFilterPills() {
        val row = binding.themeFilterChipRow
        row.removeAllViews()
        filterButtons.clear()
        val density = resources.displayMetrics.density
        FILTERS.forEach { label ->
            val btn = MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = label
                textSize = 12f
                isAllCaps = false
                minHeight = 0
                minimumHeight = (34f * density).toInt()
                minWidth = 0
                minimumWidth = (52f * density).toInt()
                setPadding((14f * density).toInt(), (6f * density).toInt(), (14f * density).toInt(), (6f * density).toInt())
                cornerRadius = (999f * density).toInt()
                typeface = DialogThemeStyler.interMedium(context)
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginEnd = (8f * density).toInt()
                }
                setOnClickListener { applyFilter(label) }
            }
            filterButtons[label] = btn
            row.addView(btn)
        }
    }

    private fun applyFilter(filter: String) {
        selectedFilter = filter
        val density = resources.displayMetrics.density
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        filterButtons.forEach { (label, btn) ->
            val selected = label == selectedFilter
            if (selected) {
                btn.backgroundTintList = ColorStateList.valueOf(DialogThemeStyler.ACCENT_COLOR)
                btn.strokeWidth = 0
                btn.setTextColor(DialogThemeStyler.BG_CANVAS)
            } else {
                btn.backgroundTintList = ColorStateList.valueOf(DialogThemeStyler.ELEVATED_COLOR)
                btn.strokeWidth = strokePx
                btn.strokeColor = ColorStateList.valueOf(DialogThemeStyler.DIVIDER_COLOR)
                btn.setTextColor(DialogThemeStyler.ROW_TITLE_COLOR)
            }
        }

        val filtered = when (filter) {
            FILTER_DESIGN -> ThemeRegistry.PRESETS.filter { it.category.startsWith("Design", ignoreCase = true) }
            FILTER_RETRO -> ThemeRegistry.PRESETS.filter { it.category.startsWith("Retro", ignoreCase = true) }
            FILTER_CLASSIC -> ThemeRegistry.PRESETS.filter {
                it.category.startsWith("Signature", ignoreCase = true) ||
                    it.category.startsWith("Classic", ignoreCase = true)
            }
            FILTER_COLOR -> ThemeRegistry.PRESETS.filter { it.category.startsWith("Color", ignoreCase = true) }
            else -> ThemeRegistry.PRESETS
        }
        binding.themeCountBadge.text = filtered.size.toString()
        adapter.submit(filtered)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        filterButtons.clear()
        _binding = null
    }

    private class PreviewAdapter(
        private val activeThemeId: Int,
        private val onSelect: (ThemePalette) -> Unit,
    ) : RecyclerView.Adapter<PreviewAdapter.CardHolder>() {

        private var items: List<ThemePalette> = emptyList()

        fun submit(newItems: List<ThemePalette>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
            val b = ItemThemePreviewCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return CardHolder(b)
        }

        override fun onBindViewHolder(holder: CardHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class CardHolder(
            private val b: ItemThemePreviewCardBinding,
        ) : RecyclerView.ViewHolder(b.root) {

            fun bind(palette: ThemePalette) {
                val density = b.root.resources.displayMetrics.density
                val colors = ThemeRegistry.parseAndValidatePalette(palette.slots, validateWithAndroidColor = true)
                val bg = colors[ThemeRegistry.SLOT_BACKGROUND]
                val isSelected = palette.id == activeThemeId
                val ringColor = if (isSelected) DialogThemeStyler.ACCENT_COLOR else DialogThemeStyler.DIVIDER_COLOR

                b.previewCardRoot.background = GradientDrawable().apply {
                    setColor(bg)
                    cornerRadius = 16f * density
                    setStroke(
                        ((if (isSelected) 2.5f else 1f) * density).toInt().coerceAtLeast(1),
                        ringColor,
                    )
                }

                b.previewCardTitle.text = palette.name
                b.previewCardTitle.setTextColor(colors[ThemeRegistry.SLOT_PROMPT_ACCENT])
                b.previewCardCategory.text = "#${palette.id} • ${shortCategory(palette.category)}"
                b.previewCardCategory.setTextColor(colors[ThemeRegistry.SLOT_COMMAND_ECHO])

                if (isSelected) {
                    b.previewCardActiveBadge.visibility = View.VISIBLE
                    b.previewCardActiveBadge.background = GradientDrawable().apply {
                        cornerRadius = 999f * density
                        setColor(DialogThemeStyler.ACCENT_COLOR)
                    }
                    b.previewCardActiveBadge.setTextColor(DialogThemeStyler.BG_CANVAS)
                } else {
                    b.previewCardActiveBadge.visibility = View.GONE
                }

                tintDot(b.swatchDotPrompt, colors[ThemeRegistry.SLOT_PROMPT_ACCENT], density)
                tintDot(b.swatchDotSuccess, colors[ThemeRegistry.SLOT_SUCCESS], density)
                tintDot(b.swatchDotError, colors[ThemeRegistry.SLOT_ERROR], density)
                tintDot(b.swatchDotWarning, colors[ThemeRegistry.SLOT_WARNING], density)

                b.previewCardCmd.setTextColor(colors[ThemeRegistry.SLOT_PROMPT_ACCENT])
                b.previewCardStdout.setTextColor(colors[ThemeRegistry.SLOT_STDOUT])
                b.previewCardSuccess.setTextColor(colors[ThemeRegistry.SLOT_SUCCESS])
                b.previewCardError.setTextColor(colors[ThemeRegistry.SLOT_ERROR])
                b.previewCardWarning.setTextColor(colors[ThemeRegistry.SLOT_WARNING])

                b.previewCardRoot.setOnClickListener { onSelect(palette) }
            }

            private fun tintDot(dot: View, color: Int, density: Float) {
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke((0.75f * density).toInt().coerceAtLeast(1), 0x44FFFFFF)
                }
            }

            private fun shortCategory(cat: String): String = when {
                cat.startsWith("Design") -> "Design"
                cat.startsWith("Retro") -> "Retro"
                cat.startsWith("Signature") -> "Classic"
                cat.startsWith("Color") -> "Color"
                else -> cat
            }
        }
    }

    companion object {
        const val TAG = "ThemeBrowserDialogFragment"
        private const val FILTER_ALL = "All"
        private const val FILTER_DESIGN = "Design"
        private const val FILTER_RETRO = "Retro"
        private const val FILTER_CLASSIC = "Classic"
        private const val FILTER_COLOR = "Color"
        private val FILTERS = listOf(FILTER_ALL, FILTER_DESIGN, FILTER_RETRO, FILTER_CLASSIC, FILTER_COLOR)
    }
}
