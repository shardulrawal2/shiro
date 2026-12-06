package com.coderGtm.yantra.ui.permissions

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.coderGtm.yantra.databinding.ActivityPermissionsBinding
import com.coderGtm.yantra.service.ShiroAccessibilityService

/**
 * SCR-12: Consolidated Permissions & Accessibility Screen Lock Hub.
 */
class PermissionsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPermissionsBinding

    private val runtimePermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshStatus()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPermissionsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.permissionsRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.permRuntimeBtn.setOnClickListener {
            val needed = buildList {
                add(Manifest.permission.READ_CONTACTS)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.CAMERA)
                add(Manifest.permission.CALL_PHONE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }.toTypedArray()
            runtimePermLauncher.launch(needed)
        }

        binding.permAccessibilityBtn.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }

        binding.permUsageAccessBtn.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }

        binding.permDndBtn.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        }

        binding.permDefaultHomeBtn.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    runCatching { startActivity(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                    return@setOnClickListener
                }
            }
            runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        }

        binding.permCloseBtn.setOnClickListener { finish() }
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    @Suppress("DEPRECATION")
    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun isGranted(perm: String): Boolean =
        ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED

    private fun refreshStatus() {
        fun mark(ok: Boolean) = if (ok) "[GRANTED]" else "[MISSING]"
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        val dndOk = nm?.isNotificationPolicyAccessGranted == true
        val lines = buildList {
            add("Contacts (call/text) : ${mark(isGranted(Manifest.permission.READ_CONTACTS))}")
            add("Location (location)  : ${mark(isGranted(Manifest.permission.ACCESS_FINE_LOCATION))}")
            add("Camera (flash)       : ${mark(isGranted(Manifest.permission.CAMERA))}")
            add("Phone (call)         : ${mark(isGranted(Manifest.permission.CALL_PHONE))}")
            add("Usage Stats          : ${mark(hasUsageAccess())}")
            add("Accessibility Lock   : ${mark(ShiroAccessibilityService.isServiceEnabled(this@PermissionsActivity))}")
            add("Zen DND Policy       : ${mark(dndOk)}")
        }
        binding.permissionsSummaryText.text = lines.joinToString("\n")
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, PermissionsActivity::class.java)
    }
}
