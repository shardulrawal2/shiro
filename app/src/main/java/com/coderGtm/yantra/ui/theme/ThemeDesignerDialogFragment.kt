package com.coderGtm.yantra.ui.theme

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.DialogThemeDesignerBinding
import com.coderGtm.yantra.databinding.ItemThemeSlotBinding
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.skydoves.colorpickerview.ColorPickerDialog
import com.skydoves.colorpickerview.listeners.ColorEnvelopeListener

/**
 * SCR-04: Custom Theme Designer & Color Picker Modal.
 * Edits all 8 curTheme[0..7] slots via visual ColorPickerDialog or 6/8-digit hex input.
 */
class ThemeDesignerDialogFragment : DialogFragment() {

    private var _binding: DialogThemeDesignerBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: YantraPrefs
    private val workingSlots = MutableList(ThemeRegistry.SLOT_COUNT) { "#000000" }
    private val slotBindings = mutableListOf<ItemThemeSlotBinding>()
    private var suppressWatcher = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
        return super.onCreateDialog(savedInstanceState)
    }

    override fun onStart() {
        super.onStart()
        val maxHeight = (resources.displayMetrics.heightPixels * 0.88f).toInt().coerceAtLeast(520)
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
        _binding = DialogThemeDesignerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = (requireActivity().application as YantraApplication).prefs
        DialogThemeStyler.applyDarkDialogContainer(binding.themeDesignerShell)
        loadInitialSlots()
        buildSlotRows()
        refreshLivePreview()

        binding.resetBtn.setOnClickListener {
            val basePalette = ThemeRegistry.findById(prefs.theme) ?: ThemeRegistry.DEFAULT_THEME
            applySlotsToEditors(basePalette.slots)
        }

        binding.cancelBtn.setOnClickListener { dismiss() }

        binding.saveApplyBtn.setOnClickListener {
            val normalized = validateAllSlots() ?: return@setOnClickListener
            prefs.setCustomThemeSlots(normalized)
            prefs.theme = ThemeRegistry.CUSTOM_THEME_ID
            setFragmentResult(RESULT_KEY, bundleOf(RESULT_UPDATED to true))
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        slotBindings.clear()
        _binding = null
    }

    private fun loadInitialSlots() {
        val active = ThemeRegistry.resolveActivePalette(prefs)
        active.palette.slots.forEachIndexed { index, hex ->
            workingSlots[index] = hex
        }
    }

    private fun buildSlotRows() {
        val inflater = LayoutInflater.from(requireContext())
        binding.slotsContainer.removeAllViews()
        slotBindings.clear()

        for (index in 0 until ThemeRegistry.SLOT_COUNT) {
            val rowBinding = ItemThemeSlotBinding.inflate(inflater, binding.slotsContainer, false)
            slotBindings.add(rowBinding)

            rowBinding.slotLabel.text = "Slot [$index] ${ThemeRegistry.SLOT_LABELS[index]}"
            setRowHexText(rowBinding, workingSlots[index])
            updateRowSwatch(rowBinding, workingSlots[index])

            rowBinding.hexInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (suppressWatcher) return
                    val raw = s?.toString().orEmpty()
                    val normalized = ThemeRegistry.normalizeHexColor(raw)
                    if (normalized == null) {
                        rowBinding.hexInput.error = getString(R.string.invalid_hex_error)
                    } else {
                        rowBinding.hexInput.error = null
                        workingSlots[index] = normalized
                        updateRowSwatch(rowBinding, normalized)
                        refreshLivePreview()
                    }
                }
            })

            val openPicker = View.OnClickListener {
                openColorPicker(index, rowBinding)
            }
            rowBinding.pickColorBtn.setOnClickListener(openPicker)
            rowBinding.colorSwatch.setOnClickListener(openPicker)

            binding.slotsContainer.addView(rowBinding.root)
        }
    }

    private fun openColorPicker(slotIndex: Int, rowBinding: ItemThemeSlotBinding) {
        val themedContext = ContextThemeWrapper(requireContext(), R.style.Theme_Yantra_Dialog)
        val pickerDialog = ColorPickerDialog.Builder(themedContext)
            .setTitle(ThemeRegistry.SLOT_LABELS[slotIndex])
            .setPreferenceName("yantra_theme_slot_$slotIndex")
            .setPositiveButton(
                getString(android.R.string.ok),
                ColorEnvelopeListener { envelope, _ ->
                    val hasAlpha = (envelope.color ushr 24) != 0xFF
                    val formatted = ThemeRegistry.formatArgbHex(envelope.color, includeAlpha = hasAlpha)
                    workingSlots[slotIndex] = formatted
                    setRowHexText(rowBinding, formatted)
                    rowBinding.hexInput.error = null
                    updateRowSwatch(rowBinding, formatted)
                    refreshLivePreview()
                },
            )
            .setNegativeButton(getString(R.string.close)) { dialogInterface, _ ->
                dialogInterface.dismiss()
            }
            .attachAlphaSlideBar(true)
            .attachBrightnessSlideBar(true)
            .setBottomSpace(12)
            .create()
        pickerDialog.show()
        DialogThemeStyler.styleAlertDialog(pickerDialog)
    }

    private fun applySlotsToEditors(slots: List<String>) {
        slots.forEachIndexed { index, hex ->
            workingSlots[index] = hex
            val row = slotBindings.getOrNull(index) ?: return@forEachIndexed
            setRowHexText(row, hex)
            row.hexInput.error = null
            updateRowSwatch(row, hex)
        }
        refreshLivePreview()
    }

    private fun setRowHexText(rowBinding: ItemThemeSlotBinding, hex: String) {
        suppressWatcher = true
        rowBinding.hexInput.setText(hex)
        rowBinding.hexInput.setSelection(hex.length)
        suppressWatcher = false
    }

    private fun updateRowSwatch(rowBinding: ItemThemeSlotBinding, hex: String) {
        val normalized = ThemeRegistry.normalizeHexColor(hex) ?: return
        val density = rowBinding.root.resources.displayMetrics.density
        rowBinding.colorSwatch.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(ThemeRegistry.parseHexColorToArgb(normalized))
            setStroke((1f * density).toInt().coerceAtLeast(1), DialogThemeStyler.DIVIDER_COLOR)
        }
    }

    private fun refreshLivePreview() {
        val parsed = IntArray(ThemeRegistry.SLOT_COUNT) { idx ->
            val normalized = ThemeRegistry.normalizeHexColor(workingSlots[idx])
            if (normalized != null) {
                ThemeRegistry.parseHexColorToArgb(normalized)
            } else {
                ThemeRegistry.parseHexColorToArgb(ThemeRegistry.DEFAULT_THEME.slots[idx])
            }
        }
        val density = binding.livePreviewCard.resources.displayMetrics.density
        binding.livePreviewCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(parsed[ThemeRegistry.SLOT_BACKGROUND])
            setStroke((1f * density).toInt().coerceAtLeast(1), DialogThemeStyler.DIVIDER_COLOR)
        }
        binding.previewCommand.setTextColor(parsed[ThemeRegistry.SLOT_COMMAND_ECHO])
        binding.previewSuggestionChip.setTextColor(parsed[ThemeRegistry.SLOT_SUGGESTIONS])
        binding.previewPrompt.setTextColor(parsed[ThemeRegistry.SLOT_PROMPT_ACCENT])
        binding.previewStdout.setTextColor(parsed[ThemeRegistry.SLOT_STDOUT])
        binding.previewError.setTextColor(parsed[ThemeRegistry.SLOT_ERROR])
        binding.previewSuccess.setTextColor(parsed[ThemeRegistry.SLOT_SUCCESS])
        binding.previewHeader.setTextColor(parsed[ThemeRegistry.SLOT_WARNING])
    }

    private fun validateAllSlots(): List<String>? {
        val result = mutableListOf<String>()
        var allValid = true
        slotBindings.forEachIndexed { index, rowBinding ->
            val raw = rowBinding.hexInput.text?.toString().orEmpty()
            val normalized = ThemeRegistry.normalizeHexColor(raw)
            if (normalized == null) {
                rowBinding.hexInput.error = getString(R.string.invalid_hex_error)
                allValid = false
            } else {
                rowBinding.hexInput.error = null
                result.add(normalized)
                workingSlots[index] = normalized
            }
        }
        return if (allValid && result.size == ThemeRegistry.SLOT_COUNT) result else null
    }

    companion object {
        const val TAG = "ThemeDesignerDialog"
        const val RESULT_KEY = "theme_designer_result"
        const val RESULT_UPDATED = "theme_updated"
    }
}
