package com.coderGtm.yantra.secret

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.biometric.BiometricManager
import com.coderGtm.yantra.ai.EncryptedAiKeyStore
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.commands.core.AppLockGate
import com.coderGtm.yantra.commands.core.CdCommand
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import com.coderGtm.yantra.ui.wallpaper.WallpaperCropActivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.log2

/**
 * Hidden Shadow Reveal sequence (`::?~`) and Tactical Cybersecurity Arsenal (`secscan`, `pwgen`,
 * `hash`, `shield`, `scrub`, `duress`). Strictly isolated inside [SecretCommandRegistry].
 */
class ShadowCatalogCommand : CommandHandler {
    override val name = "::?~"
    override val category = "Secret"
    override val summary = "Reveal hidden tactical security tools and secret modes"
    override val usage = "::?~"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        return CommandOutcome.ok(
            CommandOutputLine("╔══ SHIRO SHADOW PROTOCOL (`::?~`) ══╗", ConsoleOutputMode.WARNING),
            CommandOutputLine("  Stealth commands never log to history, help, or suggestions.", ConsoleOutputMode.STDOUT, isItalic = true),
            CommandOutputLine("", ConsoleOutputMode.STDOUT),
            CommandOutputLine("── TACTICAL SECURITY & CRYPTO ──", ConsoleOutputMode.WARNING),
            CommandOutputLine("  secscan                  Audit device & launcher security score (0-100)", ConsoleOutputMode.SUCCESS),
            CommandOutputLine("  pwgen [len] [-phrase|-hex|-copy]  CSPRNG password/passphrase + entropy", ConsoleOutputMode.SUCCESS),
            CommandOutputLine("  hash [sha256|sha512|verify <hex>|file] <val>  Integrity & hash check", ConsoleOutputMode.SUCCESS),
            CommandOutputLine("  shield [on|off|status]   FLAG_SECURE screen shield & strict vault locks", ConsoleOutputMode.SUCCESS),
            CommandOutputLine("  scrub                    Wipe clipboard, cookies, caches & traces", ConsoleOutputMode.SUCCESS),
            CommandOutputLine("  duress                   Emergency panic wipe & instant lockdown", ConsoleOutputMode.ERROR),
            CommandOutputLine("", ConsoleOutputMode.STDOUT),
            CommandOutputLine("── STEALTH MODES & PRANKS ──", ConsoleOutputMode.WARNING),
            CommandOutputLine("  gravity     - Zero-gravity console physics", ConsoleOutputMode.STDOUT),
            CommandOutputLine("  blackhole   - Console singularity vortex", ConsoleOutputMode.STDOUT),
            CommandOutputMode("  overclock   - Live hardware telemetry deck", ConsoleOutputMode.STDOUT),
            CommandOutputLine("  party       - Neon confetti strobe mode", ConsoleOutputMode.STDOUT),
            CommandOutputLine("  nuke        - 5-second countdown prank", ConsoleOutputMode.STDOUT),
            CommandOutputLine("  konami [off]- Reversible Golden Shiro theme", ConsoleOutputMode.STDOUT),
        )
    }

    private fun CommandOutputMode(text: String, mode: Int): CommandOutputLine =
        CommandOutputLine(text, mode)
}

class SecurityScanCommand : CommandHandler {
    override val name = "secscan"
    override val category = "Secret"
    override val summary = "Run live device & Shiro launcher security posture audit"
    override val usage = "secscan"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val context = ctx.context
        val prefs = ctx.prefs
        val lines = mutableListOf(
            CommandOutputLine("Shiro Security Posture Audit", ConsoleOutputMode.WARNING),
        )

        var score = 0
        fun addCheck(points: Int, passed: Boolean, label: String, detail: String) {
            if (passed) score += points
            val tag = if (passed) "[PASS]" else "[RISK]"
            val mode = if (passed) ConsoleOutputMode.SUCCESS else ConsoleOutputMode.ERROR
            lines.add(CommandOutputLine("  $tag $label — $detail", mode))
        }

        val pinOk = AppLockGate.isLockConfigured(prefs)
        val hasPbkdf2 = prefs.appLockPswd.startsWith("pbkdf2$")
        addCheck(
            15,
            pinOk,
            "AppLock PIN",
            if (pinOk) if (hasPbkdf2) "Configured (PBKDF2-120k)" else "Configured (legacy — re-save in Settings to upgrade to PBKDF2)"
            else "Not set! Set PIN in Settings",
        )

        val bioAuth = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val bioReady = runCatching {
            BiometricManager.from(context).canAuthenticate(bioAuth) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
        addCheck(
            15,
            bioReady,
            "OS Biometric / Screen Lock",
            if (bioReady) "Strong biometric / device lock active" else "No fingerprint or screen lock enrolled!",
        )

        addCheck(
            15,
            prefs.requireBiometricForCalls,
            "Fingerprint Gate on Calls",
            if (prefs.requireBiometricForCalls) "Active (`call` requires verification)" else "Disabled",
        )

        addCheck(
            15,
            prefs.privacyShieldEnabled,
            "Privacy Shield (FLAG_SECURE)",
            if (prefs.privacyShieldEnabled) "Active (screenshots/Recents blocked + Vault locked)" else "Inactive — run 'shield on'",
        )

        val adbOff = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 0
        }.getOrDefault(true)
        addCheck(
            15,
            adbOff,
            "USB Debugging (ADB)",
            if (adbOff) "Disabled" else "ADB ENABLED — disable Developer USB debugging on untrusted hosts",
        )

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val privateDns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && activeNet != null) {
            runCatching { cm.getLinkProperties(activeNet)?.isPrivateDnsActive == true }.getOrDefault(false)
        } else false
        addCheck(
            10,
            vpnActive || privateDns,
            "Network Transport Privacy",
            "VPN=${if (vpnActive) "ON" else "OFF"}, PrivateDNS=${if (privateDns) "ON" else "OFF"}",
        )

        val httpsOnlyPrefs = !prefs.newsWebsite.trim().startsWith("http://", ignoreCase = true) &&
            !prefs.aiBaseUrl.trim().startsWith("http://", ignoreCase = true)
        addCheck(
            10,
            httpsOnlyPrefs,
            "Configured Endpoints HTTPS",
            if (httpsOnlyPrefs) "Zero cleartext URLs in config" else "Plain HTTP detected in news/AI URL",
        )

        val keystoreHealthy = runCatching { EncryptedAiKeyStore(context); true }.getOrDefault(false)
        addCheck(
            5,
            keystoreHealthy,
            "Android Keystore Vault",
            if (keystoreHealthy) "AES-256-GCM MasterKey ready" else "Keystore unavailable",
        )

        val filled = (score + 5) / 10
        val bar = "█".repeat(filled.coerceIn(0, 10)) + "░".repeat((10 - filled).coerceIn(0, 10))
        lines.add(CommandOutputLine("", ConsoleOutputMode.STDOUT))
        lines.add(
            CommandOutputLine(
                "Security Score: [$bar] $score / 100",
                if (score >= 80) ConsoleOutputMode.SUCCESS else ConsoleOutputMode.WARNING,
            ),
        )
        return CommandOutcome(0, lines)
    }
}

class PasswordGenCommand : CommandHandler {
    override val name = "pwgen"
    override val category = "Secret"
    override val summary = "Offline CSPRNG password/passphrase generator with entropy"
    override val usage = "pwgen [len] [-phrase|-hex|-copy]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val random = SecureRandom()
        val copyToClipboard = ast.hasFlag("copy") || ast.hasFlag("c")
        val numArg = ast.positionalArgs.firstOrNull { it.toIntOrNull() != null }?.toIntOrNull()

        val (secret, label, entropyBits) = when {
            ast.hasFlag("phrase") || ast.hasFlag("p") -> {
                val wordsCount = (numArg ?: 5).coerceIn(4, 10)
                val chosen = List(wordsCount) { WORDLIST[random.nextInt(WORDLIST.size)] }
                val bits = wordsCount * log2(WORDLIST.size.toDouble())
                Triple(chosen.joinToString("-"), "Diceware Passphrase ($wordsCount words)", bits.toInt())
            }
            ast.hasFlag("hex") || ast.hasFlag("x") -> {
                val byteLen = (numArg ?: 32).coerceIn(16, 64)
                val bytes = ByteArray(byteLen).also { random.nextBytes(it) }
                Triple(bytes.joinToString("") { "%02x".format(it) }, "CSPRNG Hex Key ($byteLen B)", byteLen * 8)
            }
            else -> {
                val len = (numArg ?: 20).coerceIn(10, 96)
                val chars = CharArray(len) { PASSWORD_CHARSET[random.nextInt(PASSWORD_CHARSET.length)] }
                val generated = String(chars)
                chars.fill('\u0000')
                val bits = (len * log2(PASSWORD_CHARSET.length.toDouble())).toInt()
                Triple(generated, "CSPRNG Password ($len chars)", bits)
            }
        }

        val lines = mutableListOf(
            CommandOutputLine("$label • Entropy ~ $entropyBits bits", ConsoleOutputMode.WARNING),
            CommandOutputLine(secret, ConsoleOutputMode.SUCCESS),
        )

        if (copyToClipboard) {
            withContext(Dispatchers.Main.immediate) {
                copySensitiveToClipboard(ctx.context, secret)
            }
            lines.add(
                CommandOutputLine(
                    "+ Copied with EXTRA_IS_SENSITIVE flag (auto-clears in 45s).",
                    ConsoleOutputMode.STDOUT,
                    isItalic = true,
                ),
            )
        }
        return CommandOutcome(0, lines)
    }

    companion object {
        private const val PASSWORD_CHARSET =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#%^&*-_=+?"

        private val WORDLIST = listOf(
            "amber", "anchor", "atlas", "aurora", "beacon", "binary", "breeze", "canyon",
            "cedar", "cipher", "cobalt", "comet", "compass", "copper", "coral", "crimson",
            "crystal", "dagger", "delta", "drift", "dune", "echo", "eclipse", "ember",
            "falcon", "fern", "flint", "forest", "forge", "frost", "galaxy", "garnet",
            "glacier", "granite", "harbor", "hazel", "horizon", "indigo", "iris", "jade",
            "jasper", "kestrel", "kinetic", "lantern", "lapis", "laurel", "lotus", "lunar",
            "marble", "matrix", "meadow", "mercury", "mirage", "monarch", "nebula", "nectar",
            "nimbus", "north", "obsidian", "onyx", "opal", "orbit", "orion", "osprey",
            "oxford", "pacific", "pebble", "phoenix", "pine", "pixel", "planet", "prism",
            "pulse", "python", "quantum", "quartz", "raven", "redwood", "ripple", "river",
            "rocket", "ruby", "saffron", "sable", "sapphire", "saturn", "scarlet", "sensor",
            "shadow", "shield", "shiro", "signal", "silver", "slate", "solar", "solstice",
            "sonic", "spark", "spectra", "spire", "spruce", "starlight", "stealth", "steel",
            "summit", "sunset", "tempest", "timber", "titan", "topaz", "torch", "trail",
            "tundra", "umbra", "vector", "velvet", "vertex", "violet", "vortex", "voyager",
            "walnut", "wave", "whisper", "willow", "zenith", "zephyr", "zinc", "zodiac",
        )

        internal fun copySensitiveToClipboard(context: Context, value: String) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            val clip = ClipData.newPlainText("shiro_secret", value)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                clip.description.extras = PersistableBundle().apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    } else {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                }
            }
            cm.setPrimaryClip(clip)

            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.Main).launch {
                delay(45_000L)
                val current = cm.primaryClip?.getItemAt(0)?.text?.toString()
                if (current == value) {
                    TraceScrubberCommand.clearClipboard(appCtx)
                }
            }
        }
    }
}

class CryptoHashCommand : CommandHandler {
    override val name = "hash"
    override val category = "Secret"
    override val summary = "Cryptographic hashing & constant-time verification"
    override val usage = "hash [sha256|sha512|verify <hex>|file] <input>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val args = ast.positionalArgs
        if (args.isEmpty()) return CommandOutcome.error("Usage: $usage")

        val sub = args[0].lowercase(Locale.ROOT)
        return when (sub) {
            "verify" -> {
                if (args.size < 3) return CommandOutcome.error("Usage: hash verify <expectedHex> <text>")
                val expected = args[1].trim().lowercase(Locale.ROOT)
                val payload = args.drop(2).joinToString(" ")
                val algo = if (expected.length == 128) "SHA-512" else "SHA-256"
                val actual = digestString(algo, payload)
                val ok = MessageDigest.isEqual(
                    expected.toByteArray(Charsets.UTF_8),
                    actual.toByteArray(Charsets.UTF_8),
                )
                if (ok) {
                    CommandOutcome.success("[MATCH] Verified $algo digest.")
                } else {
                    CommandOutcome.error("[MISMATCH] Expected $expected, got $actual")
                }
            }
            "file" -> {
                val rawPath = args.drop(1).joinToString(" ").trim()
                if (rawPath.isEmpty()) return CommandOutcome.error("Usage: hash file <path>")
                val target = CdCommand.resolveDirectory(ctx, rawPath)
                if (!target.exists() || !target.isFile || !target.canRead()) {
                    return CommandOutcome.error("Readable file not found: ${target.path}")
                }
                val digest = withContext(Dispatchers.IO) {
                    val md = MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(16 * 1024)
                    FileInputStream(target).use { fis ->
                        while (true) {
                            val r = fis.read(buf)
                            if (r <= 0) break
                            md.update(buf, 0, r)
                        }
                    }
                    md.digest().joinToString("") { "%02x".format(it) }
                }
                CommandOutcome.ok(
                    CommandOutputLine("File: ${target.name} (${target.length()} B)", ConsoleOutputMode.WARNING),
                    CommandOutputLine("SHA-256: $digest", ConsoleOutputMode.SUCCESS),
                )
            }
            "sha256", "sha-256" -> {
                val txt = args.drop(1).joinToString(" ")
                if (txt.isEmpty()) return CommandOutcome.error("Provide text to hash.")
                CommandOutcome.success("SHA-256: ${digestString("SHA-256", txt)}")
            }
            "sha512", "sha-512" -> {
                val txt = args.drop(1).joinToString(" ")
                if (txt.isEmpty()) return CommandOutcome.error("Provide text to hash.")
                CommandOutcome.success("SHA-512: ${digestString("SHA-512", txt)}")
            }
            "sha1", "sha-1" -> {
                val txt = args.drop(1).joinToString(" ")
                if (txt.isEmpty()) return CommandOutcome.error("Provide text to hash.")
                CommandOutcome.warning("SHA-1: ${digestString("SHA-1", txt)}")
            }
            else -> {
                val txt = ast.rawArgRemainder.trim()
                CommandOutcome.ok(
                    CommandOutputLine("SHA-256: ${digestString("SHA-256", txt)}", ConsoleOutputMode.SUCCESS),
                    CommandOutputLine("SHA-512: ${digestString("SHA-512", txt)}", ConsoleOutputMode.STDOUT),
                )
            }
        }
    }

    companion object {
        fun digestString(algorithm: String, input: String): String {
            val bytes = MessageDigest.getInstance(algorithm).digest(input.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}

class PrivacyShieldCommand : CommandHandler {
    override val name = "shield"
    override val category = "Secret"
    override val summary = "Enable/disable Privacy Shield (FLAG_SECURE + strict vault locks)"
    override val usage = "shield [on|off|status]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val sub = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT) ?: "status"
        return when (sub) {
            "on" -> {
                ctx.prefs.privacyShieldEnabled = true
                ctx.prefs.requireBiometricForCalls = true
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.refreshAppearance()
                }
                CommandOutcome.success(
                    "Privacy Shield ENGAGED: FLAG_SECURE active, call fingerprint lock ON, Vault/AI/Backup/Uninstall biometric-gated.",
                )
            }
            "off" -> {
                val activity = ctx.activityProvider()
                if (activity != null) {
                    val ok = CompletableDeferred<Boolean>()
                    withContext(Dispatchers.Main.immediate) {
                        AppLockGate.requestActionVerification(
                            activity = activity,
                            prefs = ctx.prefs,
                            title = "Disable Privacy Shield",
                            subtitle = "Authenticate to lower launcher protection",
                            allowUnsecuredIfUnconfigured = true,
                            onAuthorized = { ok.complete(true) },
                            onDenied = { ok.complete(false) },
                        )
                    }
                    if (!ok.await()) {
                        return CommandOutcome.error("Authentication canceled — Privacy Shield stays ON.")
                    }
                }
                ctx.prefs.privacyShieldEnabled = false
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.refreshAppearance()
                }
                CommandOutcome.warning("Privacy Shield lowered.")
            }
            else -> {
                CommandOutcome.ok(
                    CommandOutputLine("Privacy Shield Status:", ConsoleOutputMode.WARNING),
                    CommandOutputLine(
                        "+ Screen Shield (FLAG_SECURE): ${if (ctx.prefs.privacyShieldEnabled) "ON" else "OFF"}",
                        if (ctx.prefs.privacyShieldEnabled) ConsoleOutputMode.SUCCESS else ConsoleOutputMode.STDOUT,
                    ),
                    CommandOutputLine(
                        "+ Call Fingerprint Lock: ${if (ctx.prefs.requireBiometricForCalls) "ON" else "OFF"}",
                        ConsoleOutputMode.SUCCESS,
                    ),
                    CommandOutputLine(
                        "+ AppLock PIN Set: ${AppLockGate.isLockConfigured(ctx.prefs)}",
                        ConsoleOutputMode.STDOUT,
                    ),
                )
            }
        }
    }
}

class TraceScrubberCommand : CommandHandler {
    override val name = "scrub"
    override val category = "Secret"
    override val summary = "Wipe clipboard, G.U.P.T. cookies/storage, contacts cache & temp files"
    override val usage = "scrub"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            scrubAllEphemeralTraces(ctx.context)
            ctx.host.updateContactsCache(emptyList())
        }
        return CommandOutcome.success("Scrubbed clipboard, WebView cookies/storage, in-memory contacts & temp cache.")
    }

    companion object {
        fun clearClipboard(context: Context) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { cm.clearPrimaryClip() }
            } else {
                @Suppress("DEPRECATION")
                runCatching { cm.setPrimaryClip(ClipData.newPlainText("", "")) }
            }
        }

        fun scrubAllEphemeralTraces(context: Context) {
            clearClipboard(context)
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            runCatching { WebStorage.getInstance().deleteAllData() }
            runCatching { WallpaperCropActivity.cleanupTempWallpaperFiles(context.cacheDir) }
        }
    }
}

class DuressPanicCommand : CommandHandler {
    override val name = "duress"
    override val category = "Secret"
    override val summary = "Instant panic wipe (console, history, clipboard, cookies) & lockdown"
    override val usage = "duress"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        ctx.prefs.privacyShieldEnabled = true
        ctx.prefs.requireBiometricForCalls = true
        ctx.prefs.deactivateKonami()

        withContext(Dispatchers.Main.immediate) {
            TraceScrubberCommand.scrubAllEphemeralTraces(ctx.context)
            ctx.host.updateContactsCache(emptyList())
            ctx.host.performDuressWipe()
            ctx.host.refreshAppearance()
            ctx.host.requestScreenLock()
        }
        return CommandOutcome.cleared()
    }
}
