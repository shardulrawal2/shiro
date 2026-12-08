package com.coderGtm.yantra.ui.ai

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.ai.AiClient
import com.coderGtm.yantra.ai.AiProvider
import com.coderGtm.yantra.databinding.DialogAiConfigBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler

/**
 * SCR-11: BYOK AI Provider, Model & Android Keystore API Key Manager.
 */
class AiConfigDialogFragment : DialogFragment() {

    private var _binding: DialogAiConfigBinding? = null
    private val binding get() = _binding!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogAiConfigBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val keyStore = app.aiKeyStore
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        DialogThemeStyler.stylePrimaryCta(binding.aiSaveBtn, resolved.promptAccent)
        DialogThemeStyler.styleSecondaryPill(binding.aiClearKeyBtn)
        DialogThemeStyler.styleSecondaryPill(binding.aiCloseBtn)

        val providers = AiProvider.entries
        val spinnerAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            providers.map { "${it.displayName} (${it.defaultModel})" },
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.aiProviderSpinner.adapter = spinnerAdapter

        val initialIndex = providers.indexOfFirst { it.id == prefs.aiProvider }.coerceAtLeast(0)
        binding.aiProviderSpinner.setSelection(initialIndex)
        binding.aiModelInput.setText(prefs.aiModel)
        binding.aiBaseUrlInput.setText(prefs.aiBaseUrl)

        fun updateKeyStatus(provider: AiProvider) {
            val saved = keyStore.hasApiKey(provider.id)
            binding.aiKeyStatusText.text = if (saved) {
                "Key stored securely in Android Keystore for ${provider.displayName}."
            } else {
                "No API key stored yet for ${provider.displayName}."
            }
            binding.aiKeyStatusText.setTextColor(if (saved) 0xFF00E676.toInt() else 0xFFFFB74D.toInt())
        }

        updateKeyStatus(providers[initialIndex])
        binding.aiProviderSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                updateKeyStatus(providers[pos])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.aiSaveBtn.setOnClickListener {
            val selected = providers[binding.aiProviderSpinner.selectedItemPosition.coerceIn(0, providers.lastIndex)]
            val baseUrl = binding.aiBaseUrlInput.text?.toString().orEmpty().trim()
            if (baseUrl.isNotEmpty() && !AiClient.isValidCustomEndpoint(baseUrl)) {
                Toast.makeText(requireContext(), "Custom endpoint must use https:// or localhost.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            prefs.aiProvider = selected.id
            prefs.aiModel = binding.aiModelInput.text?.toString().orEmpty().trim()
            prefs.aiBaseUrl = baseUrl
            val rawKey = binding.aiApiKeyInput.text?.toString().orEmpty().trim()
            if (rawKey.isNotEmpty()) {
                runCatching { keyStore.setApiKey(selected.id, rawKey) }
                    .onFailure {
                        Toast.makeText(requireContext(), "Keystore unavailable: ${it.message}", Toast.LENGTH_LONG).show()
                    }
            }
            Toast.makeText(requireContext(), "Saved AI config (${selected.displayName}).", Toast.LENGTH_SHORT).show()
            dismiss()
        }

        binding.aiClearKeyBtn.setOnClickListener {
            val selected = providers[binding.aiProviderSpinner.selectedItemPosition.coerceIn(0, providers.lastIndex)]
            keyStore.clearApiKey(selected.id)
            updateKeyStatus(selected)
            Toast.makeText(requireContext(), "Cleared ${selected.displayName} key.", Toast.LENGTH_SHORT).show()
        }
        binding.aiCloseBtn.setOnClickListener { dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "AiConfigDialogFragment"
    }
}
