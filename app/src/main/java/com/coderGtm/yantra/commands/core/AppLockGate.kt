package com.coderGtm.yantra.commands.core

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.coderGtm.yantra.R
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.button.MaterialButton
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
        val dp = activity.resources.displayMetrics.density
        val dialog = Dialog(activity, R.style.Theme_Yantra_Dialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (20 * dp).toInt(), (20 * dp).toInt(), (20 * dp).toInt())
        }
        DialogThemeStyler.applyDarkDialogContainer(container)

        val handle = View(activity).apply {
            setBackgroundResource(R.drawable.bg_shiro_handle)
        }
        container.addView(
            handle,
            LinearLayout.LayoutParams((36 * dp).toInt(), (4 * dp).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * dp).toInt()
            },
        )

        val titleTv = TextView(activity).apply {
            text = "Unlock $appLabel"
            textSize = 20f
            setTextColor(DialogThemeStyler.PRIMARY_TEXT_COLOR)
            typeface = DialogThemeStyler.interSemiBold(activity)
        }
        container.addView(titleTv)

        val subTv = TextView(activity).apply {
            text = "Enter your App Lock password to continue."
            textSize = 13f
            setTextColor(DialogThemeStyler.SECONDARY_TEXT_COLOR)
            typeface = DialogThemeStyler.interRegular(activity)
        }
        container.addView(
            subTv,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (4 * dp).toInt()
            },
        )

        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "App Lock password"
            typeface = DialogThemeStyler.interRegular(activity)
        }
        DialogThemeStyler.styleElevatedInput(input)
        container.addView(
            input,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * dp).toInt()
            },
        )

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val cancelBtn = MaterialButton(activity).apply {
            text = activity.getString(R.string.close)
        }
        DialogThemeStyler.styleSecondaryPill(cancelBtn)
        val unlockBtn = MaterialButton(activity).apply {
            text = "Unlock"
        }
        DialogThemeStyler.stylePrimaryCta(unlockBtn)

        btnRow.addView(
            cancelBtn,
            LinearLayout.LayoutParams(0, (48 * dp).toInt(), 1f).apply { marginEnd = (8 * dp).toInt() },
        )
        btnRow.addView(
            unlockBtn,
            LinearLayout.LayoutParams(0, (48 * dp).toInt(), 1f),
        )
        container.addView(
            btnRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * dp).toInt()
            },
        )

        val wrapper = LinearLayout(activity).apply {
            setPadding((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
            addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(wrapper)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        var handled = false
        unlockBtn.setOnClickListener {
            handled = true
            val entered = input.text?.toString().orEmpty()
            dialog.dismiss()
            if (verifyPassword(entered, prefs.appLockPswd)) onAuthorized() else onDenied()
        }
        cancelBtn.setOnClickListener {
            handled = true
            dialog.dismiss()
            onDenied()
        }
        dialog.setOnCancelListener {
            if (!handled) onDenied()
        }
        dialog.show()
    }

    private fun sha256Hex(raw: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
