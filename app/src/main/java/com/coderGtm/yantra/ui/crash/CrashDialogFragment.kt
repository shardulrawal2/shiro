package com.coderGtm.yantra.ui.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.crash.LocalCrashHandler
import com.coderGtm.yantra.databinding.DialogCrashBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler

/**
 * SCR-15: Local-Only Crash Log Dialog displaying `pending_crash.json` with a Copy Stack Trace action.
 */
class CrashDialogFragment : DialogFragment() {

    private var _binding: DialogCrashBinding? = null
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
        _binding = DialogCrashBinding.inflate(inflater, container, false)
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
        DialogThemeStyler.stylePrimaryCta(binding.crashCopyBtn, resolved.promptAccent)
        DialogThemeStyler.styleSecondaryPill(binding.crashDismissBtn)

        val report = LocalCrashHandler.readPendingCrash(requireContext())
        if (report != null) {
            binding.crashSummaryText.text =
                "${report.exceptionClass}: ${report.message}\n(v${report.versionName}, API ${report.sdkInt}, thread ${report.threadName})"
            binding.crashStackTraceText.text = report.stackTrace
        } else {
            binding.crashSummaryText.text = "No pending crash report found."
        }

        binding.crashCopyBtn.setOnClickListener {
            if (report != null) {
                val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Shiro Crash Trace", report.stackTrace))
                Toast.makeText(requireContext(), "Stack trace copied.", Toast.LENGTH_SHORT).show()
            }
            LocalCrashHandler.clearPendingCrash(requireContext())
            dismiss()
        }
        binding.crashDismissBtn.setOnClickListener {
            LocalCrashHandler.clearPendingCrash(requireContext())
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "CrashDialogFragment"
    }
}
