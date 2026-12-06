package com.coderGtm.yantra.terminal

import android.graphics.Color
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.databinding.ItemSuggestionChipBinding
import com.coderGtm.yantra.theme.ResolvedTheme
import java.util.Locale

/**
 * Flat, borderless, ALL-CAPS horizontal suggestion strip styled via curTheme[0] and curTheme[2].
 */
class SuggestionAdapter(
    private var theme: ResolvedTheme,
    private var typeface: Typeface,
    private val onChipClick: (SuggestionChip) -> Unit,
    private val onChipLongClick: () -> Unit,
) : ListAdapter<SuggestionChip, SuggestionAdapter.ChipViewHolder>(DIFF) {

    fun updateAppearance(newTheme: ResolvedTheme, newTypeface: Typeface) {
        val changed = theme != newTheme || typeface != newTypeface
        theme = newTheme
        typeface = newTypeface
        if (changed && itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChipViewHolder {
        val binding = ItemSuggestionChipBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return ChipViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ChipViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ChipViewHolder(
        private val binding: ItemSuggestionChipBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(chip: SuggestionChip) {
            val tv = binding.chipText
            tv.text = chip.displayLabel.uppercase(Locale.ROOT)
            val textColor = if (chip.kind == SuggestionKind.WARNING_HINT) {
                theme.warning
            } else {
                theme.suggestionsText
            }
            tv.setTextColor(textColor)
            tv.setBackgroundColor(Color.TRANSPARENT)

            val style = if (chip.isBoldItalic) Typeface.BOLD_ITALIC else Typeface.BOLD
            tv.setTypeface(typeface, style)

            tv.setOnClickListener { onChipClick(chip) }
            tv.setOnLongClickListener {
                onChipLongClick()
                true
            }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<SuggestionChip>() {
            override fun areItemsTheSame(oldItem: SuggestionChip, newItem: SuggestionChip): Boolean {
                return oldItem.displayLabel == newItem.displayLabel &&
                    oldItem.kind == newItem.kind &&
                    oldItem.packageName == newItem.packageName
            }

            override fun areContentsTheSame(oldItem: SuggestionChip, newItem: SuggestionChip): Boolean {
                return oldItem == newItem
            }
        }
    }
}
