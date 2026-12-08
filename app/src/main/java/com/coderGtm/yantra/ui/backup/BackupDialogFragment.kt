package com.coderGtm.yantra.ui.backup

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.BuildConfig
import com.coderGtm.yantra.MainActivity
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.backup.ShiroBackupManager
import com.coderGtm.yantra.databinding.DialogBackupBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SCR-13: Encrypted `.shirobak` Backup & Restore Dialog.
 */
class BackupDialogFragment : DialogFragment() {

    private var _binding: DialogBackupBinding? = null
    private val binding get() = _binding!!

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri == null || _binding == null) return@registerForActivityResult
            val password = binding.backupPasswordInput.text?.toString().orEmpty()
            val app = requireActivity().application as YantraApplication
            lifecycleScope.launch {
                val res = runCatching {
                    val bytes = ShiroBackupManager.exportEncrypted(app.prefs, app.database, password)
                    withContext(Dispatchers.IO) {
                        requireContext().contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(bytes)
                            out.flush()
                        } ?: error("Unable to open destination file.")
                    }
                }
                res.onSuccess {
                    Toast.makeText(requireContext(), "Encrypted .shirobak backup saved.", Toast.LENGTH_SHORT).show()
                    dismissAllowingStateLoss()
                }.onFailure { err ->
                    Toast.makeText(requireContext(), "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null || _binding == null) return@registerForActivityResult
            val password = binding.backupPasswordInput.text?.toString().orEmpty()
            val app = requireActivity().application as YantraApplication
            lifecycleScope.launch {
                val res = runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        requireContext().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Unable to read backup file.")
                    }
                    ShiroBackupManager.importEncrypted(bytes, password, app.prefs, app.database)
                }
                res.onSuccess { summary ->
                    (activity as? MainActivity)?.applyAppearance()
                    Toast.makeText(
                        requireContext(),
                        "Restored ${summary.aliasesCount} aliases, ${summary.notesCount} notes, ${summary.scriptsCount} scripts.",
                        Toast.LENGTH_LONG,
                    ).show()
                    dismissAllowingStateLoss()
                }.onFailure { err ->
                    Toast.makeText(requireContext(), "Restore failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogBackupBinding.inflate(inflater, container, false)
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
        val prefs = (requireActivity().application as YantraApplication).prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)
        DialogThemeStyler.stylePrimaryCta(binding.backupExportBtn, resolved.promptAccent)
        DialogThemeStyler.styleSecondaryPill(binding.backupImportBtn)
        DialogThemeStyler.styleSecondaryPill(binding.backupCloseBtn)

        if (BuildConfig.BACKUP_PASSWORD.isNotEmpty()) {
            binding.backupPasswordInput.setText(BuildConfig.BACKUP_PASSWORD)
        }

        binding.backupExportBtn.setOnClickListener {
            val pw = binding.backupPasswordInput.text?.toString().orEmpty()
            if (pw.length < 4) {
                Toast.makeText(requireContext(), "Enter a password (min 4 characters).", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            createBackupLauncher.launch("shiro_backup_${System.currentTimeMillis()}.shirobak")
        }

        binding.backupImportBtn.setOnClickListener {
            val pw = binding.backupPasswordInput.text?.toString().orEmpty()
            if (pw.isEmpty()) {
                Toast.makeText(requireContext(), "Enter your backup password first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            openBackupLauncher.launch(arrayOf("*/*"))
        }

        binding.backupCloseBtn.setOnClickListener { dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "BackupDialogFragment"
    }
}
