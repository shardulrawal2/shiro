package com.coderGtm.yantra.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.commands.core.AppLockGate
import com.coderGtm.yantra.databinding.ActivitySettingsBinding
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.coderGtm.yantra.ui.ai.AiConfigDialogFragment
import com.coderGtm.yantra.ui.backup.BackupDialogFragment
import com.coderGtm.yantra.ui.font.FontPickerDialogFragment
import com.coderGtm.yantra.ui.onboarding.OnboardingActivity
import com.coderGtm.yantra.ui.permissions.PermissionsActivity
import com.coderGtm.yantra.ui.theme.ThemeBrowserDialogFragment
import com.coderGtm.yantra.ui.theme.ThemeDesignerDialogFragment
import com.coderGtm.yantra.ui.wallpaper.WallpaperCropActivity

/**
 * SCR-03: Full Personal Pro Settings Hub.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: YantraPrefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        prefs = (application as YantraApplication).prefs

        listOf(
            binding.settingsShowCwdCheck,
            binding.settingsEinkCheck,
            binding.settingsFullscreenCheck,
            binding.settingsShowShiroCornerCheck,
            binding.settingsRecencySortCheck,
            binding.settingsHideKeyboardCheck,
            binding.settingsAutoScrollCheck,
            binding.settingsAutoExecCheck,
            binding.settingsArrowKeysCheck,
            binding.settingsInitEnabledCheck,
            binding.settingsBiometricCallsCheck,
            binding.settingsPrivacyShieldCheck,
        ).forEach { DialogThemeStyler.styleSwitch(it) }

        binding.settingsUsernameInput.setText(prefs.username)
        binding.settingsFontSizeInput.setText(prefs.fontSize.toString())
        binding.settingsFullscreenCheck.isChecked = prefs.fullScreen
        binding.settingsShowCwdCheck.isChecked = prefs.showCwdInPrompt
        binding.settingsEinkCheck.isChecked = prefs.disableBlinkingCursor
        binding.settingsShowShiroCornerCheck.isChecked = prefs.showShiroCorner
        binding.settingsBiometricCallsCheck.isChecked = prefs.requireBiometricForCalls
        binding.settingsPrivacyShieldCheck.isChecked = prefs.privacyShieldEnabled
        binding.settingsRecencySortCheck.isChecked = prefs.appSortMode == AppRepository.SORT_RECENCY
        binding.settingsHideKeyboardCheck.isChecked = prefs.hideKeyboardOnEnter
        binding.settingsAutoScrollCheck.isChecked = prefs.autoScrollOnOutput
        binding.settingsAutoExecCheck.isChecked = prefs.autoExecuteSecondary
        binding.settingsArrowKeysCheck.isChecked = prefs.showArrowKeys
        binding.settingsSwipeLeftInput.setText(prefs.swipeLeftCmd)
        binding.settingsSwipeRightInput.setText(prefs.swipeRightCmd)
        binding.settingsNewsInput.setText(prefs.newsWebsite)
        binding.settingsInitEnabledCheck.isChecked = prefs.initScriptEnabled
        refreshLiveBadges()

        supportFragmentManager.setFragmentResultListener(ThemeDesignerDialogFragment.RESULT_KEY, this) { _, _ ->
            refreshLiveBadges()
        }
        supportFragmentManager.setFragmentResultListener(FontPickerDialogFragment.RESULT_KEY, this) { _, _ ->
            refreshLiveBadges()
        }

        binding.settingsLocaleBtn.setOnClickListener {
            val locales = listOf("en-US", "en-GB", "ja-JP", "de-DE", "fr-FR", "es-ES", "hi-IN")
            val rows = locales.map { code ->
                DialogThemeStyler.ChooserRow(
                    title = code,
                    badge = if (code.equals(prefs.locale, ignoreCase = true)) "ACTIVE" else null,
                )
            }
            DialogThemeStyler.showActionChooserModal(
                context = this,
                title = "Command & Weather Locale",
                subtitle = "Applied to weather summaries and regional formatting.",
                rows = rows,
                onSelected = { idx ->
                    prefs.locale = locales[idx]
                    refreshLiveBadges()
                },
            )
        }

        binding.settingsCancelBtn.setOnClickListener { finish() }

        binding.settingsSaveBtn.setOnClickListener {
            prefs.username = binding.settingsUsernameInput.text?.toString().orEmpty().trim().ifEmpty { "shiro" }
            prefs.fontSize = binding.settingsFontSizeInput.text?.toString()?.toIntOrNull()?.coerceIn(10, 32) ?: 16
            prefs.fullScreen = binding.settingsFullscreenCheck.isChecked
            prefs.showCwdInPrompt = binding.settingsShowCwdCheck.isChecked
            prefs.disableBlinkingCursor = binding.settingsEinkCheck.isChecked
            prefs.showShiroCorner = binding.settingsShowShiroCornerCheck.isChecked
            prefs.requireBiometricForCalls = binding.settingsBiometricCallsCheck.isChecked
            prefs.privacyShieldEnabled = binding.settingsPrivacyShieldCheck.isChecked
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
            prefs.initScriptEnabled = binding.settingsInitEnabledCheck.isChecked

            val newPin = binding.settingsAppLockPinInput.text?.toString().orEmpty().trim()
            if (newPin.isNotEmpty()) {
                prefs.appLockPswd = AppLockGate.hashPassword(newPin)
                prefs.appLockFailedAttempts = 0
                prefs.appLockLockoutUntilMs = 0L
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

    override fun onResume() {
        super.onResume()
        refreshLiveBadges()
    }

    private fun refreshLiveBadges() {
        val theme = ThemeRegistry.findById(prefs.theme)
        binding.settingsThemeBadge.text = if (theme != null) "#${theme.id} ${theme.name}" else "Custom"
        binding.settingsFontBadge.text = prefs.font
        binding.settingsWallpaperBadge.text = if (prefs.useSystemWallpaper && !prefs.defaultWallpaper) "System" else "Solid"
        binding.settingsAiBadge.text = prefs.aiProvider
        binding.settingsLocaleBadge.text = prefs.locale
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, SettingsActivity::class.java)
    }
}
