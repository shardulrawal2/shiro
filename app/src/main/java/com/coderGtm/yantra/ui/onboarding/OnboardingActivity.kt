package com.coderGtm.yantra.ui.onboarding

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.ActivityOnboardingBinding
import com.coderGtm.yantra.ui.permissions.PermissionsActivity

/**
 * SCR-02: Personal Pro Onboarding & Default Home Launcher (ROLE_HOME) Wizard.
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            // Best-effort RoleManager result; user may also toggle later in Settings.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val prefs = (application as YantraApplication).prefs
        binding.onboardingUsernameInput.setText(prefs.username)

        binding.onboardingDefaultHomeBtn.setOnClickListener {
            requestDefaultHomeLauncher()
        }

        binding.onboardingPermissionsBtn.setOnClickListener {
            startActivity(PermissionsActivity.createIntent(this))
        }

        binding.onboardingFinishBtn.setOnClickListener {
            val chosenName = binding.onboardingUsernameInput.text?.toString().orEmpty()
                .trim()
                .ifEmpty { "shiro" }
            prefs.username = chosenName
            prefs.onboardingCompleted = true
            setResult(RESULT_OK)
            finish()
        }
    }

    private fun requestDefaultHomeLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        runCatching {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, OnboardingActivity::class.java)
    }
}
