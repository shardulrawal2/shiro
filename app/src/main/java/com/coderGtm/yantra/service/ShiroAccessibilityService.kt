package com.coderGtm.yantra.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Minimalist Shiro Accessibility Service used solely to lock the screen on double-tap or `lock`
 * on Android 9+ without requiring Device Admin. Retrieves zero window content.
 */
class ShiroAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun lockScreenNow(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }
        return false
    }

    companion object {
        @Volatile
        private var instance: ShiroAccessibilityService? = null

        fun requestScreenLock(): Boolean = instance?.lockScreenNow() == true

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val target = ComponentName(context, ShiroAccessibilityService::class.java).flattenToString()
            val shortTarget = ComponentName(context, ShiroAccessibilityService::class.java).flattenToShortString()
            return enabled.split(':').any { entry ->
                entry.equals(target, ignoreCase = true) || entry.equals(shortTarget, ignoreCase = true)
            }
        }
    }
}
