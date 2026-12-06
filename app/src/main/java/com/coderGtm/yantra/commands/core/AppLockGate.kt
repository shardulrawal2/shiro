package com.coderGtm.yantra.commands.core

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.coderGtm.yantra.R
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.text.InputType
import android.widget.EditText
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Gates locked applications via BiometricPrompt (BIOMETRIC_STRONG | DEVICE_CREDENTIAL)
 * with salted SHA-256 appLockPswd password verification fallback.
 */
object AppLockGate {

    fun isLockConfigured(prefs: YantraPrefs): Boolean = prefs.appLockPswd.isNotBlank()

    fun hashPassword(plainPassword: String): String {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val digestHex = sha256Hex("$saltHex:$plainPassword")
        return "$saltHex:$digestHex"
    }

    fun verifyPassword(plainPassword: String, stored: String): Boolean {
        if (stored.isBlank()) return true
        val parts = stored.split(':')
        return if (parts.size == 2) {
            val expected = sha256Hex("${parts[0]}:$plainPassword")
            MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8),
                parts[1].toByteArray(Charsets.UTF_8),
            )
        } else {
            val expected = sha256Hex(plainPassword)
            MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8),
                stored.toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun requestUnlock(
        activity: FragmentActivity,
        prefs: YantraPrefs,
        appLabel: String,
        onAuthorized: () -> Unit,
        onDenied: () -> Unit,
    ) {
        if (!isLockConfigured(prefs)) {
            onAuthorized()
            return
        }

        val authenticators =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canBiometric = BiometricManager.from(activity).canAuthenticate(authenticators)
        if (canBiometric == BiometricManager.BIOMETRIC_SUCCESS) {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onAuthorized()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                            promptPasswordDialog(activity, prefs, appLabel, onAuthorized, onDenied)
                        } else {
                            onDenied()
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // BiometricPrompt stays open for retry.
                    }
                },
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock $appLabel")
                .setSubtitle("Shiro App Lock verification")
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(info)
        } else {
            promptPasswordDialog(activity, prefs, appLabel, onAuthorized, onDenied)
        }
    }

    private fun promptPasswordDialog(
        activity: FragmentActivity,
        prefs: YantraPrefs,
        appLabel: String,
        onAuthorized: () -> Unit,
        onDenied: () -> Unit,
    ) {
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Enter Shiro App Lock password"
        }
        DialogThemeStyler.styleElevatedInput(input)

        val dialog = MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_Shiro_AlertDialog)
            .setTitle("Unlock $appLabel")
            .setView(input)
            .setPositiveButton("Unlock") { _, _ ->
                val entered = input.text?.toString().orEmpty()
                if (verifyPassword(entered, prefs.appLockPswd)) {
                    onAuthorized()
                } else {
                    onDenied()
                }
            }
            .setNegativeButton(R.string.close) { _, _ -> onDenied() }
            .create()
        dialog.show()
        DialogThemeStyler.styleAlertDialog(dialog)
    }

    private fun sha256Hex(raw: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
