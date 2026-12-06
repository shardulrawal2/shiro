package com.coderGtm.yantra.ui.theme

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.DialogThemeBrowserBinding
import com.coderGtm.yantra.databinding.ItemThemePreviewCardBinding
import com.coderGtm.yantra.theme.ThemePalette
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler

/**
 * Visual Design-Movement & Classic Theme Browser (SCR-04) showing live mini-terminal swatches
 * grouped by style, plus one-tap Custom 8-Slot Designer launch (`theme -1`).
 */
class ThemeBrowserDialogFragment : DialogFragment() {

    private var _binding: DialogThemeBrowserBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        setStyle(STYLE_NORMAL, R.style.Theme_Yantra_Dialog)
        return super.onCreateDialog(savedInstanceState)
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
        DialogThemeStyler.applyDarkDialogContainer(binding.root)
        val prefs = (requireActivity().application as YantraApplication).prefs
        val activeId = prefs.theme

        binding.themeBrowserRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.themeBrowserRecycler.adapter = PreviewAdapter(
            items = ThemeRegistry.PRESETS,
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

        binding.themeCustomDesignerBtn.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            ThemeDesignerDialogFragment().show(fm, ThemeDesignerDialogFragment.TAG)
        }
        binding.themeBrowserCloseBtn.setOnClickListener { dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class PreviewAdapter(
        private val items: List<ThemePalette>,
        private val activeThemeId: Int,
        private val onSelect: (ThemePalette) -> Unit,
    ) : RecyclerView.Adapter<PreviewAdapter.CardHolder>() {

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
                val colors = ThemeRegistry.parseAndValidatePalette(palette.slots, validateWithAndroidColor = true)
                val bg = colors[ThemeRegistry.SLOT_BACKGROUND]
                val isSelected = palette.id == activeThemeId
                val borderColor = if (isSelected) colors[ThemeRegistry.SLOT_SUCCESS] else Color.GRAY

                b.previewCardRoot.background = GradientDrawable().apply {
                    setColor(bg)
                    cornerRadius = 18f
                    setStroke(if (isSelected) 4 else 2, borderColor)
                }

                val activeBadge = if (isSelected) " [ACTIVE]" else ""
                b.previewCardTitle.text = "[${palette.id}] ${palette.name}$activeBadge"
                b.previewCardTitle.setTextColor(colors[ThemeRegistry.SLOT_PROMPT_ACCENT])
                b.previewCardCategory.text = palette.category
                b.previewCardCategory.setTextColor(colors[ThemeRegistry.SLOT_COMMAND_ECHO])

                b.previewCardCmd.setTextColor(colors[ThemeRegistry.SLOT_PROMPT_ACCENT])
                b.previewCardStdout.setTextColor(colors[ThemeRegistry.SLOT_STDOUT])
                b.previewCardSuccess.setTextColor(colors[ThemeRegistry.SLOT_SUCCESS])
                b.previewCardError.setTextColor(colors[ThemeRegistry.SLOT_ERROR])
                b.previewCardWarning.setTextColor(colors[ThemeRegistry.SLOT_WARNING])

                b.previewCardRoot.setOnClickListener { onSelect(palette) }
            }
        }
    }

    companion object {
        const val TAG = "ThemeBrowserDialogFragment"
    }
}
