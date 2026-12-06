package com.coderGtm.yantra.ui.font

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.DialogFontPickerBinding
import com.coderGtm.yantra.databinding.ItemFontEntryBinding
import com.coderGtm.yantra.font.FontManager
import com.coderGtm.yantra.font.FontOption
import com.coderGtm.yantra.font.FontSource
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.ui.DialogThemeStyler
import kotlinx.coroutines.launch

/**
 * SCR-06: Font Picker & Custom Font Importer Modal.
 * Supports bundled Source Code Pro, Google Fonts monospace provider, and SAF .ttf/.otf imports.
 */
class FontPickerDialogFragment : DialogFragment() {

    private var _binding: DialogFontPickerBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: YantraPrefs
    private lateinit var adapter: FontListAdapter

    private val openFontDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                val importResult = FontManager.importCustomFont(requireContext(), uri)
                importResult
                    .onSuccess { importedOption ->
                        prefs.font = importedOption.name
                        showStatus(getString(R.string.font_import_success, importedOption.name), isError = false)
                        reloadFonts()
                        updatePreview(importedOption.name)
                        notifyFontUpdated()
                    }
                    .onFailure { err ->
                        showStatus(
                            err.message ?: getString(R.string.font_import_error),
                            isError = true,
                        )
                    }
            }
        }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
        return super.onCreateDialog(savedInstanceState)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogFontPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = (requireActivity().application as YantraApplication).prefs
        DialogThemeStyler.applyDarkDialogContainer(binding.fontPickerShell)

        adapter = FontListAdapter(
            isActive = { option -> option.name.equals(prefs.font, ignoreCase = true) },
            onSelect = { option ->
                prefs.font = option.name
                updatePreview(option.name)
                adapter.notifyDataSetChanged()
                notifyFontUpdated()
            },
            onDelete = { option ->
                val fileName = option.fileName ?: return@FontListAdapter
                if (FontManager.deleteImportedFont(requireContext(), fileName)) {
                    if (prefs.font.equals(option.name, ignoreCase = true)) {
                        prefs.font = FontManager.DEFAULT_FONT_NAME
                        updatePreview(FontManager.DEFAULT_FONT_NAME)
                        notifyFontUpdated()
                    }
                    reloadFonts()
                }
            },
        )

        binding.fontsRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.fontsRecyclerView.adapter = adapter

        binding.importFontBtn.setOnClickListener {
            openFontDocumentLauncher.launch(
                arrayOf(
                    "font/ttf",
                    "font/otf",
                    "application/x-font-ttf",
                    "application/x-font-opentype",
                    "application/octet-stream",
                ),
            )
        }

        binding.closeFontDialogBtn.setOnClickListener { dismiss() }

        reloadFonts()
        updatePreview(prefs.font)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun reloadFonts() {
        val options = FontManager.listAvailableFonts(requireContext())
        adapter.submitList(options)
    }

    private fun updatePreview(fontName: String) {
        binding.fontPreviewBanner.typeface = FontManager.getDefaultTypeface(requireContext())
        FontManager.resolveTypefaceAsync(requireContext(), fontName) { loadedTypeface ->
            _binding?.fontPreviewBanner?.typeface = loadedTypeface
        }
    }

    private fun showStatus(message: String, isError: Boolean) {
        binding.fontStatusText.visibility = View.VISIBLE
        binding.fontStatusText.text = message
        binding.fontStatusText.setTextColor(if (isError) 0xFFFF5252.toInt() else 0xFF69F0AE.toInt())
    }

    private fun notifyFontUpdated() {
        setFragmentResult(RESULT_KEY, bundleOf(RESULT_UPDATED to true))
    }

    private class FontListAdapter(
        private val isActive: (FontOption) -> Boolean,
        private val onSelect: (FontOption) -> Unit,
        private val onDelete: (FontOption) -> Unit,
    ) : ListAdapter<FontOption, FontListAdapter.FontViewHolder>(DIFF) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FontViewHolder {
            val binding = ItemFontEntryBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            return FontViewHolder(binding)
        }

        override fun onBindViewHolder(holder: FontViewHolder, position: Int) {
            holder.bind(getItem(position))
        }

        inner class FontViewHolder(
            private val itemBinding: ItemFontEntryBinding,
        ) : RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(option: FontOption) {
                val context = itemBinding.root.context
                itemBinding.fontNameText.text = option.name
                itemBinding.fontSourceBadge.text = when (option.source) {
                    FontSource.BUNDLED -> context.getString(R.string.font_bundled_badge)
                    FontSource.GOOGLE_FONTS -> context.getString(R.string.font_google_badge)
                    FontSource.IMPORTED -> context.getString(R.string.font_custom_badge)
                }

                val active = isActive(option)
                itemBinding.activeIndicator.visibility = if (active) View.VISIBLE else View.GONE
                itemBinding.deleteFontBtn.visibility =
                    if (option.source == FontSource.IMPORTED) View.VISIBLE else View.GONE

                itemBinding.root.setOnClickListener { onSelect(option) }
                itemBinding.deleteFontBtn.setOnClickListener { onDelete(option) }
            }
        }

        companion object {
            private val DIFF = object : DiffUtil.ItemCallback<FontOption>() {
                override fun areItemsTheSame(oldItem: FontOption, newItem: FontOption): Boolean {
                    return oldItem.name == newItem.name && oldItem.source == newItem.source
                }

                override fun areContentsTheSame(oldItem: FontOption, newItem: FontOption): Boolean {
                    return oldItem == newItem
                }
            }
        }
    }

    companion object {
        const val TAG = "FontPickerDialog"
        const val RESULT_KEY = "font_picker_result"
        const val RESULT_UPDATED = "font_updated"
    }
}
