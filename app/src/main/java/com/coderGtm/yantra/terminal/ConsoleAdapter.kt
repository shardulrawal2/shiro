package com.coderGtm.yantra.terminal

import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.databinding.ItemConsoleBannerBinding
import com.coderGtm.yantra.databinding.ItemConsoleLineBinding
import com.coderGtm.yantra.theme.ResolvedTheme
import io.noties.markwon.Markwon

/**
 * DiffUtil-backed console log adapter mapping output modes 1..7 to curTheme[1..7]
 * plus a cold-start [ConsoleLineType.SHIRO_BANNER] header that scrolls & clears naturally.
 */
class ConsoleAdapter(
    private var theme: ResolvedTheme,
    private var typeface: Typeface,
    private var fontSizeSp: Float,
    var staticMode: Boolean = false,
    var onBannerPuppyClick: (() -> Unit)? = null,
) : ListAdapter<ConsoleLine, RecyclerView.ViewHolder>(DIFF) {

    fun updateAppearance(
        newTheme: ResolvedTheme,
        newTypeface: Typeface,
        newFontSizeSp: Float,
        newStaticMode: Boolean = staticMode,
    ) {
        val changed = theme != newTheme || typeface != newTypeface || fontSizeSp != newFontSizeSp || staticMode != newStaticMode
        theme = newTheme
        typeface = newTypeface
        fontSizeSp = newFontSizeSp
        staticMode = newStaticMode
        if (changed && itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position).type) {
            ConsoleLineType.SHIRO_BANNER -> VIEW_TYPE_BANNER
            ConsoleLineType.TEXT -> VIEW_TYPE_TEXT
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_BANNER) {
            BannerViewHolder(ItemConsoleBannerBinding.inflate(inflater, parent, false))
        } else {
            LineViewHolder(ItemConsoleLineBinding.inflate(inflater, parent, false))
        }
    }

    @Volatile
    private var markwon: Markwon? = null

    private fun getOrCreateMarkwon(parentContext: android.content.Context): Markwon {
        return markwon ?: Markwon.create(parentContext.applicationContext).also { markwon = it }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is BannerViewHolder -> holder.bind(item)
            is LineViewHolder -> holder.bind(item)
        }
    }

    inner class BannerViewHolder(
        private val binding: ItemConsoleBannerBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(line: ConsoleLine) {
            binding.bannerShiroPuppy.staticMode = staticMode
            binding.bannerShiroPuppy.onPuppyTapped = { onBannerPuppyClick?.invoke() }

            binding.bannerTitleText.text = line.text
            binding.bannerTitleText.setTypeface(typeface, Typeface.BOLD)
            binding.bannerTitleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, (fontSizeSp + 1f).coerceAtMost(24f))
            binding.bannerTitleText.setTextColor(theme.promptAccent)

            binding.bannerSubtitleText.text = line.secondaryText
            binding.bannerSubtitleText.setTypeface(typeface, Typeface.ITALIC)
            binding.bannerSubtitleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, (fontSizeSp - 2f).coerceAtLeast(11f))
            binding.bannerSubtitleText.setTextColor(theme.stdout)
        }
    }

    inner class LineViewHolder(
        private val binding: ItemConsoleLineBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(line: ConsoleLine) {
            if (line.isMarkdown) {
                getOrCreateMarkwon(binding.root.context).setMarkdown(binding.consoleLineText, line.text)
            } else {
                binding.consoleLineText.text = line.text
            }
            val style = if (line.isItalic) Typeface.ITALIC else Typeface.NORMAL
            binding.consoleLineText.setTypeface(typeface, style)
            binding.consoleLineText.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
            val color = theme.colors.getOrElse(line.mode) { theme.stdout }
            binding.consoleLineText.setTextColor(color)
        }
    }

    companion object {
        private const val VIEW_TYPE_TEXT = 0
        private const val VIEW_TYPE_BANNER = 1

        private val DIFF = object : DiffUtil.ItemCallback<ConsoleLine>() {
            override fun areItemsTheSame(oldItem: ConsoleLine, newItem: ConsoleLine): Boolean {
                return oldItem.id == newItem.id
            }

            override fun areContentsTheSame(oldItem: ConsoleLine, newItem: ConsoleLine): Boolean {
                return oldItem == newItem
            }
        }
    }
}
