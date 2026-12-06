package com.coderGtm.yantra.ui.scripts

import android.app.Dialog
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.MainActivity
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.databinding.DialogScriptEditorBinding
import com.coderGtm.yantra.lua.InitRunner
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SCR-10: Sandboxed Lua Script & Init Editor backed by Room `user_scripts`.
 */
class ScriptEditorDialogFragment : DialogFragment() {

    private var _binding: DialogScriptEditorBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogScriptEditorBinding.inflate(layoutInflater)
        val initialName = arguments?.getString(ARG_SCRIPT_NAME).orEmpty().trim()
        val app = requireActivity().application as YantraApplication
        val dao = app.database.userScriptDao()

        if (initialName.isNotEmpty()) {
            binding.scriptNameInput.setText(initialName)
            lifecycleScope.launch {
                val existing = withContext(Dispatchers.IO) { dao.getByName(initialName) }
                if (existing != null && _binding != null) {
                    binding.scriptSourceInput.setText(existing.sourceCode)
                }
            }
        }

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Shiro_AlertDialog)
            .setTitle("Lua Script Editor (SCR-10)")
            .setView(binding.root)
            .setPositiveButton("Save & Run") { _, _ ->
                saveScript(dao, runAfterSave = true)
            }
            .setNeutralButton(R.string.save) { _, _ ->
                saveScript(dao, runAfterSave = false)
            }
            .setNegativeButton(R.string.close, null)
            .create()

        dialog.setOnShowListener {
            DialogThemeStyler.styleAlertDialog(dialog, 0xFFFFFFFF.toInt())
        }
        return dialog
    }

    private fun saveScript(dao: com.coderGtm.yantra.data.db.UserScriptDao, runAfterSave: Boolean) {
        val cleanName = binding.scriptNameInput.text?.toString().orEmpty()
            .trim()
            .replace(" ", "_")
        val source = binding.scriptSourceInput.text?.toString().orEmpty()
        if (cleanName.isEmpty()) {
            Toast.makeText(requireContext(), "Script name is required.", Toast.LENGTH_SHORT).show()
            return
        }
        val appScope = (requireActivity().application as YantraApplication).appScope
        val hostActivity = activity as? MainActivity
        val now = System.currentTimeMillis()
        appScope.launch {
            val existing = dao.getByName(cleanName)
            val type = if (cleanName.equals(InitRunner.INIT_SCRIPT_NAME, ignoreCase = true)) {
                InitRunner.TYPE_INIT
            } else {
                InitRunner.TYPE_USER
            }
            dao.upsert(
                UserScriptEntity(
                    scriptName = cleanName,
                    scriptType = type,
                    sourceCode = source,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                ),
            )
            if (runAfterSave && hostActivity != null) {
                withContext(Dispatchers.Main) {
                    hostActivity.executeNestedFromUi("run $cleanName")
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "ScriptEditorDialogFragment"
        private const val ARG_SCRIPT_NAME = "script_name"

        fun newInstance(scriptName: String? = null): ScriptEditorDialogFragment {
            return ScriptEditorDialogFragment().apply {
                arguments = Bundle().apply {
                    if (!scriptName.isNullOrBlank()) {
                        putString(ARG_SCRIPT_NAME, scriptName)
                    }
                }
            }
        }
    }
}
