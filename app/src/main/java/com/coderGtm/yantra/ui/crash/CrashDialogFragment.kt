package com.coderGtm.yantra.ui.crash

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.crash.LocalCrashHandler
import com.coderGtm.yantra.databinding.DialogCrashBinding
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * SCR-15: Local-Only Crash Log Dialog displaying `pending_crash.json` with a Copy Stack Trace action.
 */
class CrashDialogFragment : DialogFragment() {

    private var _binding: DialogCrashBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogCrashBinding.inflate(layoutInflater)
        val report = LocalCrashHandler.readPendingCrash(requireContext())
        if (report != null) {
            binding.crashSummaryText.text =
                "${report.exceptionClass}: ${report.message}\n(v${report.versionName}, API ${report.sdkInt}, thread ${report.threadName})"
            binding.crashStackTraceText.text = report.stackTrace
        } else {
            binding.crashSummaryText.text = "No pending crash report found."
        }

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Shiro_AlertDialog)
            .setTitle("Local Crash Report (SCR-15)")
            .setView(binding.root)
            .setPositiveButton("Copy Stack Trace") { _, _ ->
                if (report != null) {
                    val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Shiro Crash Trace", report.stackTrace))
                    Toast.makeText(requireContext(), "Stack trace copied.", Toast.LENGTH_SHORT).show()
                }
                LocalCrashHandler.clearPendingCrash(requireContext())
            }
            .setNegativeButton("Dismiss") { _, _ ->
                LocalCrashHandler.clearPendingCrash(requireContext())
            }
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
        const val TAG = "CrashDialogFragment"
    }
}
