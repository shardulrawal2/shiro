package com.coderGtm.yantra.ui.ai

import android.app.Dialog
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.ai.AiClient
import com.coderGtm.yantra.ai.AiProvider
import com.coderGtm.yantra.databinding.DialogAiConfigBinding
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * SCR-11: BYOK AI Provider, Model & Android Keystore API Key Manager.
 */
class AiConfigDialogFragment : DialogFragment() {

    private var _binding: DialogAiConfigBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogAiConfigBinding.inflate(layoutInflater)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val keyStore = app.aiKeyStore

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
                "Key saved securely in Keystore for ${provider.displayName}."
            } else {
                "No key stored yet for ${provider.displayName}."
            }
            binding.aiKeyStatusText.setTextColor(if (saved) 0xFF00E676.toInt() else 0xFFFFB74D.toInt())
        }

        updateKeyStatus(providers[initialIndex])
        binding.aiProviderSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                updateKeyStatus(providers[pos])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Shiro_AlertDialog)
            .setTitle("BYOK AI Config (SCR-11)")
            .setView(binding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val selected = providers[binding.aiProviderSpinner.selectedItemPosition.coerceIn(0, providers.lastIndex)]
                val baseUrl = binding.aiBaseUrlInput.text?.toString().orEmpty().trim()
                if (baseUrl.isNotEmpty() && !AiClient.isValidCustomEndpoint(baseUrl)) {
                    Toast.makeText(
                        requireContext(),
                        "Custom endpoint must use https:// or localhost.",
                        Toast.LENGTH_LONG,
                    ).show()
                    return@setPositiveButton
                }
                prefs.aiProvider = selected.id
                prefs.aiModel = binding.aiModelInput.text?.toString().orEmpty().trim()
                prefs.aiBaseUrl = baseUrl
                val rawKey = binding.aiApiKeyInput.text?.toString().orEmpty().trim()
                if (rawKey.isNotEmpty()) {
                    runCatching { keyStore.setApiKey(selected.id, rawKey) }
                        .onFailure {
                            Toast.makeText(
                                requireContext(),
                                "Keystore unavailable: ${it.message}",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                }
                Toast.makeText(requireContext(), "Saved AI config (${selected.displayName}).", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Clear Key") { _, _ ->
                val selected = providers[binding.aiProviderSpinner.selectedItemPosition.coerceIn(0, providers.lastIndex)]
                keyStore.clearApiKey(selected.id)
                Toast.makeText(requireContext(), "Cleared ${selected.displayName} key.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.close, null)
            .create()

        dialog.setOnShowListener {
            DialogThemeStyler.styleAlertDialog(dialog, 0xFFFFFFFF.toInt())
        }
        return dialog
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "AiConfigDialogFragment"
    }
}
