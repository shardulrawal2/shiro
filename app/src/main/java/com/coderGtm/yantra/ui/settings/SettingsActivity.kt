package com.coderGtm.yantra.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.commands.core.AppLockGate
import com.coderGtm.yantra.databinding.ActivitySettingsBinding
import com.coderGtm.yantra.ui.ai.AiConfigDialogFragment
import com.coderGtm.yantra.ui.backup.BackupDialogFragment
import com.coderGtm.yantra.ui.font.FontPickerDialogFragment
import com.coderGtm.yantra.ui.onboarding.OnboardingActivity
import com.coderGtm.yantra.ui.permissions.PermissionsActivity
import com.coderGtm.yantra.ui.theme.ThemeBrowserDialogFragment
import com.coderGtm.yantra.ui.wallpaper.WallpaperCropActivity

/**
 * SCR-03: Full Personal Pro Settings Hub.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val prefs = (application as YantraApplication).prefs
        binding.settingsUsernameInput.setText(prefs.username)
        binding.settingsFontSizeInput.setText(prefs.fontSize.toString())
        binding.settingsFullscreenCheck.isChecked = prefs.fullScreen
        binding.settingsShowCwdCheck.isChecked = prefs.showCwdInPrompt
        binding.settingsEinkCheck.isChecked = prefs.disableBlinkingCursor
        binding.settingsRecencySortCheck.isChecked = prefs.appSortMode == AppRepository.SORT_RECENCY
        binding.settingsHideKeyboardCheck.isChecked = prefs.hideKeyboardOnEnter
        binding.settingsAutoScrollCheck.isChecked = prefs.autoScrollOnOutput
        binding.settingsAutoExecCheck.isChecked = prefs.autoExecuteSecondary
        binding.settingsArrowKeysCheck.isChecked = prefs.showArrowKeys
        binding.settingsSwipeLeftInput.setText(prefs.swipeLeftCmd)
        binding.settingsSwipeRightInput.setText(prefs.swipeRightCmd)
        binding.settingsNewsInput.setText(prefs.newsWebsite)
        binding.settingsTermuxPathInput.setText(prefs.termuxCmdPath)
        binding.settingsInitEnabledCheck.isChecked = prefs.initScriptEnabled

        binding.settingsSaveBtn.setOnClickListener {
            prefs.username = binding.settingsUsernameInput.text?.toString().orEmpty().trim().ifEmpty { "shiro" }
            prefs.fontSize = binding.settingsFontSizeInput.text?.toString()?.toIntOrNull()?.coerceIn(10, 32) ?: 16
            prefs.fullScreen = binding.settingsFullscreenCheck.isChecked
            prefs.showCwdInPrompt = binding.settingsShowCwdCheck.isChecked
            prefs.disableBlinkingCursor = binding.settingsEinkCheck.isChecked
            prefs.appSortMode = if (binding.settingsRecencySortCheck.isChecked) {
                AppRepository.SORT_RECENCY
            } else {
                AppRepository.SORT_ALPHABETICAL
            }
            prefs.hideKeyboardOnEnter = binding.settingsHideKeyboardCheck.isChecked
            prefs.autoScrollOnOutput = binding.settingsAutoScrollCheck.isChecked
            prefs.autoExecuteSecondary = binding.settingsAutoExecCheck.isChecked
            prefs.showArrowKeys = binding.settingsArrowKeysCheck.isChecked
            prefs.swipeLeftCmd = binding.settingsSwipeLeftInput.text?.toString().orEmpty().trim()
            prefs.swipeRightCmd = binding.settingsSwipeRightInput.text?.toString().orEmpty().trim()
            prefs.newsWebsite = binding.settingsNewsInput.text?.toString().orEmpty().trim()
                .ifEmpty { "https://news.google.com/" }
            prefs.termuxCmdPath = binding.settingsTermuxPathInput.text?.toString().orEmpty().trim()
                .ifEmpty { "/data/data/com.termux/files/usr/bin/" }
            prefs.initScriptEnabled = binding.settingsInitEnabledCheck.isChecked

            val newPin = binding.settingsAppLockPinInput.text?.toString().orEmpty().trim()
            if (newPin.isNotEmpty()) {
                prefs.appLockPswd = AppLockGate.hashPassword(newPin)
            }
            Toast.makeText(this, "Shiro settings saved.", Toast.LENGTH_SHORT).show()
            finish()
        }

        binding.settingsThemesBtn.setOnClickListener {
            ThemeBrowserDialogFragment().show(supportFragmentManager, ThemeBrowserDialogFragment.TAG)
        }
        binding.settingsFontsBtn.setOnClickListener {
            FontPickerDialogFragment().show(supportFragmentManager, FontPickerDialogFragment.TAG)
        }
        binding.settingsWallpaperBtn.setOnClickListener {
            startActivity(WallpaperCropActivity.createIntent(this, "menu"))
        }
        binding.settingsPermissionsBtn.setOnClickListener {
            startActivity(PermissionsActivity.createIntent(this))
        }
        binding.settingsBackupBtn.setOnClickListener {
            BackupDialogFragment().show(supportFragmentManager, BackupDialogFragment.TAG)
        }
        binding.settingsAiBtn.setOnClickListener {
            AiConfigDialogFragment().show(supportFragmentManager, AiConfigDialogFragment.TAG)
        }
        binding.settingsOnboardingBtn.setOnClickListener {
            startActivity(OnboardingActivity.createIntent(this))
        }
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, SettingsActivity::class.java)
    }
}
