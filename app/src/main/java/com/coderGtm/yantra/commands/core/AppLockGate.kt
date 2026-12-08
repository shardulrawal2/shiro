package com.coderGtm.yantra.commands.core

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.VisibleForTesting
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
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Security gate protecting locked applications and sensitive launcher actions (`call`, `backup`,
 * `ai`, `scripts`, `uninstall`) via `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` and PBKDF2-HMAC-SHA256
 * PIN verification with brute-force exponential lockout protection.
 */
object AppLockGate {

    private const val PBKDF2_PREFIX = "pbkdf2"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256
    private const val MAX_FAILED_ATTEMPTS = 5
    private const val BASE_LOCKOUT_MS = 30_000L

    @VisibleForTesting
    internal var testAuthInterceptor: ((FragmentActivity, String, () -> Unit, () -> Unit) -> Unit)? = null

    fun isLockConfigured(prefs: YantraPrefs): Boolean = prefs.appLockPswd.isNotBlank()

    fun hashPassword(plainPassword: String): String {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val derived = pbkdf2Hex(plainPassword, salt, PBKDF2_ITERATIONS)
        return "$PBKDF2_PREFIX$$PBKDF2_ITERATIONS$$saltHex$$derived"
    }

    fun verifyPassword(plainPassword: String, stored: String): Boolean {
        if (stored.isBlank()) return true
        val dollarParts = stored.split('$')
        if (dollarParts.size == 4 && dollarParts[0] == PBKDF2_PREFIX) {
            val iters = dollarParts[1].toIntOrNull()?.coerceIn(10_000, 500_000) ?: PBKDF2_ITERATIONS
            val salt = hexToBytes(dollarParts[2]) ?: return false
            val expectedHex = pbkdf2Hex(plainPassword, salt, iters)
            return constantTimeEqualsHex(expectedHex, dollarParts[3])
        }
        val colonParts = stored.split(':')
        return if (colonParts.size == 2) {
            val expected = sha256Hex("${colonParts[0]}:$plainPassword")
            constantTimeEqualsHex(expected, colonParts[1])
        } else {
            val expected = sha256Hex(plainPassword)
            constantTimeEqualsHex(expected, stored)
        }
    }

    fun remainingLockoutMs(prefs: YantraPrefs, nowMs: Long = System.currentTimeMillis()): Long {
        val until = prefs.appLockLockoutUntilMs
        return if (until > nowMs) until - nowMs else 0L
    }

    fun verifyPasswordWithThrottle(
        plainPassword: String,
        prefs: YantraPrefs,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<Boolean, Long> {
        val rem = remainingLockoutMs(prefs, nowMs)
        if (rem > 0L) return false to rem
        if (verifyPassword(plainPassword, prefs.appLockPswd)) {
            prefs.appLockFailedAttempts = 0
            prefs.appLockLockoutUntilMs = 0L
            return true to 0L
        }
        val fails = prefs.appLockFailedAttempts + 1
        prefs.appLockFailedAttempts = fails
        return if (fails >= MAX_FAILED_ATTEMPTS) {
            val shift = (fails - MAX_FAILED_ATTEMPTS).coerceIn(0, 4)
            val lockMs = BASE_LOCKOUT_MS * (1L shl shift)
            prefs.appLockLockoutUntilMs = nowMs + lockMs
            false to lockMs
        } else {
            false to 0L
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
        requestActionVerification(
            activity = activity,
            prefs = prefs,
            title = "Unlock $appLabel",
            subtitle = "Shiro App Lock verification",
            allowUnsecuredIfUnconfigured = true,
            onAuthorized = onAuthorized,
            onDenied = onDenied,
        )
    }

    /**
     * Verifies user identity via BiometricPrompt (`BIOMETRIC_STRONG | DEVICE_CREDENTIAL`) or AppLock PIN.
     * When [allowUnsecuredIfUnconfigured] is `false` (e.g. placing phone calls), fail-closed security
     * refuses execution unless either OS biometrics/lockscreen or a Shiro AppLock PIN is configured.
     */
    fun requestActionVerification(
        activity: FragmentActivity,
        prefs: YantraPrefs,
        title: String,
        subtitle: String,
        allowUnsecuredIfUnconfigured: Boolean = false,
        onAuthorized: () -> Unit,
        onDenied: () -> Unit,
    ) {
        testAuthInterceptor?.let { interceptor ->
            interceptor.invoke(activity, title, onAuthorized, onDenied)
            return
        }

        val authenticators =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canBiometric = runCatching {
            BiometricManager.from(activity).canAuthenticate(authenticators)
        }.getOrDefault(BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED)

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
                        if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON && isLockConfigured(prefs)) {
                            promptPasswordDialog(activity, prefs, title, onAuthorized, onDenied)
                        } else {
                            onDenied()
                        }
                    }

                    override fun onAuthenticationFailed() = Unit
                },
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(info)
        } else if (isLockConfigured(prefs)) {
            promptPasswordDialog(activity, prefs, title, onAuthorized, onDenied)
        } else if (allowUnsecuredIfUnconfigured) {
            onAuthorized()
        } else {
            showSecurityLockRequiredDialog(activity, title, onDenied)
        }
    }

    private fun showSecurityLockRequiredDialog(
        activity: FragmentActivity,
        actionTitle: String,
        onDenied: () -> Unit,
    ) {
        DialogThemeStyler.showActionChooserModal(
            context = activity,
            title = "Biometric / Lock Required",
            subtitle = "$actionTitle is protected. Enroll device fingerprint/screen lock or set an AppLock PIN in Settings.",
            rows = listOf(
                DialogThemeStyler.ChooserRow(
                    title = "Open Device Security Settings",
                    subtitle = "Enroll fingerprint or screen lock",
                ),
            ),
            cancelLabel = "Cancel",
            onSelected = {
                runCatching {
                    activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS))
                }
                onDenied()
            },
            onCancelled = onDenied,
        )
    }

    private fun promptPasswordDialog(
        activity: FragmentActivity,
        prefs: YantraPrefs,
        titleLabel: String,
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
            text = titleLabel
            textSize = 20f
            setTextColor(DialogThemeStyler.PRIMARY_TEXT_COLOR)
            typeface = DialogThemeStyler.interSemiBold(activity)
        }
        container.addView(titleTv)

        val remMs = remainingLockoutMs(prefs)
        val subTv = TextView(activity).apply {
            text = if (remMs > 0L) {
                "Too many failed attempts. Wait ${(remMs / 1000L).coerceAtLeast(1L)}s before retrying."
            } else {
                "Enter your App Lock password to continue."
            }
            textSize = 13f
            setTextColor(if (remMs > 0L) DialogThemeStyler.DIVIDER_COLOR else DialogThemeStyler.SECONDARY_TEXT_COLOR)
            if (remMs > 0L) setTextColor(0xFFFF5252.toInt())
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
            isEnabled = remMs <= 0L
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
            isEnabled = remMs <= 0L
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
        dialog.window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        var handled = false
        unlockBtn.setOnClickListener {
            handled = true
            val entered = input.text?.toString().orEmpty()
            val (ok, _) = verifyPasswordWithThrottle(entered, prefs)
            dialog.dismiss()
            if (ok) onAuthorized() else onDenied()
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

    private fun pbkdf2Hex(password: String, salt: ByteArray, iterations: Int): String {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, PBKDF2_KEY_BITS)
        return try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            raw.joinToString("") { "%02x".format(it) }
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0 || hex.isEmpty()) return null
        return runCatching {
            ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }

    private fun constantTimeEqualsHex(a: String, b: String): Boolean =
        MessageDigest.isEqual(
            a.lowercase().toByteArray(Charsets.UTF_8),
            b.lowercase().toByteArray(Charsets.UTF_8),
        )

    private fun sha256Hex(raw: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
