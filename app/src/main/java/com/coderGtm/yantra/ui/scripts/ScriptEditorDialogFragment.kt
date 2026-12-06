package com.coderGtm.yantra.ui.scripts

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.MainActivity
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.databinding.DialogScriptEditorBinding
import com.coderGtm.yantra.lua.InitRunner
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SCR-10: Sandboxed Lua Script & Init Editor backed by Room `user_scripts`.
 */
class ScriptEditorDialogFragment : DialogFragment() {

    private var _binding: DialogScriptEditorBinding? = null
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
        _binding = DialogScriptEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val initialName = arguments?.getString(ARG_SCRIPT_NAME).orEmpty().trim()
        val app = requireActivity().application as YantraApplication
        val dao = app.database.userScriptDao()
        val resolved = ThemeRegistry.resolveActivePalette(app.prefs)

        DialogThemeStyler.stylePrimaryCta(binding.scriptSaveRunBtn, resolved.promptAccent)
        DialogThemeStyler.styleSecondaryPill(binding.scriptSaveOnlyBtn)
        DialogThemeStyler.styleSecondaryPill(binding.scriptCloseBtn)

        if (initialName.isNotEmpty()) {
            binding.scriptNameInput.setText(initialName)
            lifecycleScope.launch {
                val existing = withContext(Dispatchers.IO) { dao.getByName(initialName) }
                if (existing != null && _binding != null) {
                    binding.scriptSourceInput.setText(existing.sourceCode)
                }
            }
        }

        binding.scriptSaveRunBtn.setOnClickListener {
            saveScript(dao, runAfterSave = true)
        }
        binding.scriptSaveOnlyBtn.setOnClickListener {
            saveScript(dao, runAfterSave = false)
        }
        binding.scriptCloseBtn.setOnClickListener { dismiss() }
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
            withContext(Dispatchers.Main) {
                Toast.makeText(context ?: return@withContext, "Saved '$cleanName'.", Toast.LENGTH_SHORT).show()
                if (runAfterSave) {
                    hostActivity?.executeNestedFromUi("run $cleanName")
                }
                dismissAllowingStateLoss()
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
