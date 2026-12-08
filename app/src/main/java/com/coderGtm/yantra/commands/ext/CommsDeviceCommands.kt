package com.coderGtm.yantra.commands.ext

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.R
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.commands.core.AppLockGate
import com.coderGtm.yantra.commands.core.AppQueryResolution
import com.coderGtm.yantra.commands.core.LaunchCommand
import com.coderGtm.yantra.network.HttpClientProvider
import com.coderGtm.yantra.search.FuzzyMatcher
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InterruptedIOException
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

class CallCommand(
    private val contactsRepository: ContactsRepository,
    private val authVerifier: suspend (CommandContext, String) -> Boolean = ::defaultBiometricCallVerifier,
) : CommandHandler {
    override val name = "call"
    override val category = "Comms"
    override val summary = "Place a fingerprint-verified phone call safely"
    override val usage = "call <contact|number>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = ast.positionalArgs.joinToString(" ").trim()
        if (query.isEmpty()) return CommandOutcome.error("Usage: $usage")

        if (ContactsRepository.isDirectPhoneNumber(query)) {
            if (!authVerifier(ctx, query)) {
                return CommandOutcome.error("Fingerprint verification required — call to $query blocked.")
            }
            return placeCallToNumber(ctx.context, query, displayLabel = query)
        }

        if (!contactsRepository.hasReadContactsPermission()) {
            return CommandOutcome.warning("Contacts permission missing! Grant READ_CONTACTS or pass a phone number.")
        }

        val resolution = contactsRepository.resolveContactQuery(query)
        ctx.host.updateContactsCache(contactsRepository.contactsFlow.value.map { it.displayName }.distinct())

        return when (resolution) {
            is ContactResolution.NotFound ->
                CommandOutcome.error("No contact matching '$query'.")

            is ContactResolution.Unique -> {
                val label = "${resolution.choice.displayName} (${resolution.choice.phoneNumber})"
                if (!authVerifier(ctx, label)) {
                    return CommandOutcome.error("Fingerprint verification required — call to $label blocked.")
                }
                placeCallToNumber(
                    ctx.context,
                    resolution.choice.phoneNumber,
                    label,
                )
            }

            is ContactResolution.Ambiguous -> {
                val lines = mutableListOf(
                    CommandOutputLine(
                        "Multiple contacts match '$query' (${resolution.choices.size}) — choose to dial:",
                        ConsoleOutputMode.WARNING,
                    ),
                )
                resolution.choices.forEachIndexed { idx, c ->
                    lines.add(
                        CommandOutputLine(
                            "  ${idx + 1}. ${c.displayName} [${c.phoneLabel}] — ${c.phoneNumber}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.showContactDisambiguation(
                        actionName = "call",
                        matches = resolution.choices,
                        onSelected = { chosen ->
                            val label = "${chosen.displayName} (${chosen.phoneNumber})"
                            val activity = ctx.activityProvider()
                            val scope = (activity as? LifecycleOwner)?.lifecycleScope
                                ?: CoroutineScope(Dispatchers.Main.immediate)
                            scope.launch {
                                if (!authVerifier(ctx, label)) {
                                    ctx.host.appendLine(
                                        "Fingerprint verification required — call to $label blocked.",
                                        ConsoleOutputMode.ERROR,
                                    )
                                    return@launch
                                }
                                val outcome = placeCallToNumber(ctx.context, chosen.phoneNumber, label)
                                outcome.lines.forEach {
                                    ctx.host.appendLine(it.text, it.mode, it.isItalic, it.isMarkdown)
                                }
                            }
                        },
                        onCancelled = {
                            ctx.host.appendLine("Call cancelled.", ConsoleOutputMode.WARNING)
                        },
                    )
                }
                CommandOutcome(0, lines)
            }
        }
    }

    companion object {
        suspend fun defaultBiometricCallVerifier(ctx: CommandContext, targetLabel: String): Boolean {
            if (!ctx.prefs.requireBiometricForCalls) return true
            val activity = ctx.activityProvider()
            if (activity == null) {
                return !ctx.prefs.privacyShieldEnabled
            }
            val deferred = CompletableDeferred<Boolean>()
            withContext(Dispatchers.Main.immediate) {
                AppLockGate.requestActionVerification(
                    activity = activity,
                    prefs = ctx.prefs,
                    title = "Verify Fingerprint to Call",
                    subtitle = "Authenticate before calling $targetLabel",
                    allowUnsecuredIfUnconfigured = false,
                    onAuthorized = { deferred.complete(true) },
                    onDenied = { deferred.complete(false) },
                )
            }
            return deferred.await()
        }

        fun buildCallIntent(context: Context, phoneNumber: String): Pair<Intent, Boolean> {
            val hasCallPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CALL_PHONE,
            ) == PackageManager.PERMISSION_GRANTED
            val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val intent = Intent(action, Uri.parse("tel:${Uri.encode(phoneNumber)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return intent to hasCallPerm
        }

        fun placeCallToNumber(
            context: Context,
            phoneNumber: String,
            displayLabel: String = phoneNumber,
        ): CommandOutcome {
            val (intent, hasCallPerm) = buildCallIntent(context, phoneNumber)
            return try {
                context.startActivity(intent)
                if (hasCallPerm) {
                    CommandOutcome.success("Calling $displayLabel...")
                } else {
                    CommandOutcome.warning("Dialing $displayLabel (grant CALL_PHONE for direct calling).")
                }
            } catch (_: Exception) {
                CommandOutcome.error("No Phone app available to handle call.")
            }
        }
    }
}

class TextCommand(
    private val contactsRepository: ContactsRepository,
) : CommandHandler {
    override val name = "text"
    override val category = "Comms"
    override val summary = "Compose an SMS to a contact or phone number"
    override val usage = "text <contact|number> [message]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val target = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        if (target.isEmpty()) return CommandOutcome.error("Usage: $usage")
        val body = ast.positionalArgs.drop(1).joinToString(" ").trim()

        if (ContactsRepository.isDirectPhoneNumber(target)) {
            return openSmsComposer(ctx.context, target, body)
        }

        if (!contactsRepository.hasReadContactsPermission()) {
            return CommandOutcome.warning("Contacts permission missing! Grant READ_CONTACTS or enter a phone number.")
        }

        return when (val resolution = contactsRepository.resolveContactQuery(target)) {
            is ContactResolution.NotFound ->
                CommandOutcome.error("No contact matching '$target'.")

            is ContactResolution.Unique ->
                openSmsComposer(ctx.context, resolution.choice.phoneNumber, body)

            is ContactResolution.Ambiguous -> {
                val lines = mutableListOf(
                    CommandOutputLine(
                        "Multiple contacts match '$target' (${resolution.choices.size}) — choose recipient:",
                        ConsoleOutputMode.WARNING,
                    ),
                )
                resolution.choices.forEachIndexed { idx, c ->
                    lines.add(
                        CommandOutputLine(
                            "  ${idx + 1}. ${c.displayName} [${c.phoneLabel}] — ${c.phoneNumber}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.showContactDisambiguation(
                        actionName = "text",
                        matches = resolution.choices,
                        onSelected = { chosen ->
                            val outcome = openSmsComposer(ctx.context, chosen.phoneNumber, body)
                            outcome.lines.forEach {
                                ctx.host.appendLine(it.text, it.mode, it.isItalic, it.isMarkdown)
                            }
                        },
                        onCancelled = {
                            ctx.host.appendLine("SMS cancelled.", ConsoleOutputMode.WARNING)
                        },
                    )
                }
                CommandOutcome(0, lines)
            }
        }
    }

    companion object {
        fun openSmsComposer(context: Context, phone: String, body: String): CommandOutcome {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(phone)}")).apply {
                if (body.isNotEmpty()) putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(intent)
                CommandOutcome.success("Opening SMS composer for $phone...")
            } catch (_: Exception) {
                CommandOutcome.error("No SMS app available.")
            }
        }
    }
}

class EmailCommand : CommandHandler {
    override val name = "email"
    override val category = "Comms"
    override val summary = "Compose an email via default mail client"
    override val usage = "email <address> [subject]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val addr = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        if (addr.isEmpty() || !addr.contains('@')) return CommandOutcome.error("Usage: $usage")
        val subject = ast.positionalArgs.drop(1).joinToString(" ").trim()

        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(addr)}")).apply {
            if (subject.isNotEmpty()) putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            ctx.context.startActivity(intent)
            CommandOutcome.success("Opening email composer for $addr...")
        } catch (_: Exception) {
            CommandOutcome.error("No email client installed.")
        }
    }
}

class NotifyCommand : CommandHandler {
    override val name = "notify"
    override val category = "Comms"
    override val summary = "Post a persistent local Shiro notification reminder"
    override val usage = "notify <message>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val message = ast.rawArgRemainder.trim()
        if (message.isEmpty()) return CommandOutcome.error("Usage: $usage")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                ctx.context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                return CommandOutcome.warning("Notifications permission missing!")
            }
        }

        val notification = buildNotification(ctx.context, message)
        return try {
            NotificationManagerCompat.from(ctx.context).notify(
                (System.currentTimeMillis() and 0x7FFF_FFFFL).toInt(),
                notification,
            )
            CommandOutcome.success("Notification Fired!")
        } catch (_: SecurityException) {
            CommandOutcome.warning("Notifications permission missing!")
        }
    }

    internal fun buildNotification(context: Context, message: String): android.app.Notification {
        ensureChannel(context)
        val launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("shiro://home")).apply {
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1001,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Shiro CLI")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Shiro CLI Notifications",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Local reminders triggered from the Shiro CLI terminal"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "shiro_cli_notifications"
    }
}

class ScreenTimeCommand : CommandHandler {
    override val name = "screentime"
    override val category = "Device"
    override val summary = "Stream daily app screen-time usage via UsageEvents"
    override val usage = "screentime [-all]"

    @Suppress("DEPRECATION")
    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val appOps = ctx.context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return CommandOutcome.error("AppOpsManager unavailable.")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.context.packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.context.packageName)
        }
        if (mode != AppOpsManager.MODE_ALLOWED) {
            return CommandOutcome.warning("Usage Stats permission missing! Enable 'Usage access' for Shiro in Settings.")
        }

        val usm = ctx.context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return CommandOutcome.error("UsageStatsManager unavailable.")

        val showAll = ast.hasFlag("all")
        val nowMs = System.currentTimeMillis()
        val startOfDayMs = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val totalsMs = withContext(Dispatchers.IO) {
            val durations = HashMap<String, Long>()
            val foregroundStart = HashMap<String, Long>()
            val events = usm.queryEvents(startOfDayMs, nowMs)
            val event = UsageEvents.Event()
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(event)
                val pkg = event.packageName ?: continue
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        foregroundStart[pkg] = event.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val startedAt = foregroundStart.remove(pkg)
                        if (startedAt != null && event.timeStamp > startedAt) {
                            durations[pkg] = (durations[pkg] ?: 0L) + (event.timeStamp - startedAt)
                        }
                    }
                }
            }
            foregroundStart.forEach { (pkg, startedAt) ->
                if (nowMs > startedAt) {
                    durations[pkg] = (durations[pkg] ?: 0L) + (nowMs - startedAt)
                }
            }
            durations.entries
                .filter { it.value >= 1000L }
                .sortedByDescending { it.value }
        }

        if (totalsMs.isEmpty()) {
            return CommandOutcome.info("No app screen time recorded today.")
        }

        val pm = ctx.context.packageManager
        val limit = if (showAll) totalsMs.size else 10
        val lines = mutableListOf(CommandOutputLine("Screen Time Today:", ConsoleOutputMode.WARNING))
        totalsMs.take(limit).forEach { (pkg, ms) ->
            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
            lines.add(CommandOutputLine("+ ${label.padEnd(22)} ${formatDuration(ms)}", ConsoleOutputMode.STDOUT))
        }
        return CommandOutcome(0, lines)
    }

    private fun formatDuration(ms: Long): String {
        val totalMinutes = ms / 60_000L
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        val secs = (ms % 60_000L) / 1000L
        return when {
            hours > 0 -> "${hours}h ${mins}m"
            mins > 0 -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }
}

class BatteryCommand : CommandHandler {
    override val name = "battery"
    override val category = "Device"
    override val summary = "Display battery charge percentage, status, and optional -bar"
    override val usage = "battery [-bar]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val intent = readBatteryStickyIntent(ctx.context)
            ?: return CommandOutcome.error("Battery telemetry unavailable.")

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)

        if (ast.hasFlag("bar")) {
            return CommandOutcome.success(formatBatteryBar(pct, isCharging))
        }

        val statusLabel = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging ⚡"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            else -> if (isCharging) "Plugged ⚡" else "Idle"
        }
        return CommandOutcome.ok(
            CommandOutputLine("Battery: $pct% ($statusLabel)", ConsoleOutputMode.SUCCESS),
            CommandOutputLine(
                String.format(Locale.US, "+ Temp: %.1f°C | Voltage: %d mV", tempTenths / 10.0, voltageMv),
                ConsoleOutputMode.STDOUT,
            ),
        )
    }

    companion object {
        fun readBatteryStickyIntent(context: Context): Intent? = ContextCompat.registerReceiver(
            context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        fun formatBatteryBar(percent: Int, isCharging: Boolean): String {
            val clamped = percent.coerceIn(0, 100)
            val filled = (clamped + 5) / 10
            val empty = 10 - filled
            val bar = "█".repeat(filled) + "░".repeat(empty)
            val bolt = if (isCharging) " ⚡" else ""
            return "[$bar] $clamped%$bolt"
        }
    }
}

class AlarmCommand : CommandHandler {
    override val name = "alarm"
    override val category = "Utilities"
    override val summary = "Set an alarm via the system Clock app"
    override val usage = "alarm <HH:MM> [label]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val rawTime = ast.positionalArgs.firstOrNull() ?: return CommandOutcome.error("Usage: $usage")
        val parts = rawTime.split(':')
        if (parts.size != 2) return CommandOutcome.error("Invalid time '$rawTime'. Use 24-hour HH:MM format.")
        val hour = parts[0].toIntOrNull()
        val minute = parts[1].toIntOrNull()
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            return CommandOutcome.error("Time out of range. Hour must be 00-23 and minute 00-59.")
        }
        val label = ast.positionalArgs.drop(1).joinToString(" ").trim().ifEmpty { "Shiro Alarm" }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            ctx.context.startActivity(intent)
            CommandOutcome.success(String.format(Locale.US, "Alarm set for %02d:%02d (%s).", hour, minute, label))
        } catch (_: Exception) {
            CommandOutcome.error("No Clock app available to handle alarm.")
        }
    }
}

class BluetoothCommand : CommandHandler {
    override val name = "bluetooth"
    override val category = "Device"
    override val summary = "Print Bluetooth status and open Bluetooth settings"
    override val usage = "bluetooth"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val bm = ctx.context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bm?.adapter
        val stateMsg = if (adapter == null) {
            "Bluetooth adapter unavailable"
        } else {
            runCatching {
                if (adapter.isEnabled) "Bluetooth is ON" else "Bluetooth is OFF"
            }.getOrElse {
                "Bluetooth status unavailable (Nearby Devices permission not granted)"
            }
        }
        val opened = runCatching {
            ctx.context.startActivity(buildBluetoothSettingsIntent())
            true
        }.getOrDefault(false)
        val actionHint = if (opened) "opening Bluetooth settings." else "unable to launch Bluetooth settings."
        return CommandOutcome.info("$stateMsg — $actionHint")
    }

    companion object {
        internal fun buildBluetoothSettingsIntent(): Intent =
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

class InternetCommand : CommandHandler {
    override val name = "internet"
    override val category = "Device"
    override val summary = "Print Wi-Fi/Cellular connectivity status and open Connectivity panel"
    override val usage = "internet"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val cm = ctx.context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val statusLines = if (cm == null) {
            listOf(CommandOutputLine("ConnectivityManager unavailable.", ConsoleOutputMode.WARNING))
        } else {
            val network = cm.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            if (network == null || caps == null) {
                listOf(CommandOutputLine("Network: Offline (Wi-Fi/Cellular disconnected)", ConsoleOutputMode.WARNING))
            } else {
                val wifiUp = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val cellUp = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                val vpnUp = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                val ethUp = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                val activeList = buildList {
                    if (wifiUp) add("Wi-Fi")
                    if (cellUp) add("Cellular")
                    if (ethUp) add("Ethernet")
                    if (vpnUp) add("VPN")
                }.ifEmpty { listOf("Other") }
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                listOf(
                    CommandOutputLine("Network: ${activeList.joinToString(" + ")}", ConsoleOutputMode.SUCCESS),
                    CommandOutputLine(
                        "+ Wi-Fi: ${if (wifiUp) "UP" else "OFF"} | Cellular: ${if (cellUp) "UP" else "OFF"} | Validated: $validated",
                        ConsoleOutputMode.STDOUT,
                    ),
                )
            }
        }

        val launched = runCatching {
            ctx.context.startActivity(buildConnectivityPanelIntent())
            true
        }.getOrElse {
            runCatching {
                ctx.context.startActivity(buildWifiSettingsFallbackIntent())
                true
            }.getOrDefault(false)
        }
        val footer = if (launched) {
            CommandOutputLine("+ Opening Internet Connectivity panel...", ConsoleOutputMode.WARNING)
        } else {
            CommandOutputLine("+ Connectivity Settings activity unavailable on this device.", ConsoleOutputMode.WARNING)
        }
        return CommandOutcome(0, statusLines + footer)
    }

    companion object {
        internal fun buildConnectivityPanelIntent(sdkInt: Int = Build.VERSION.SDK_INT): Intent {
            val action = if (sdkInt >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
            return Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        internal fun buildWifiSettingsFallbackIntent(): Intent =
            Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

class SpeedtestCommand(
    private val client: OkHttpClient = defaultSpeedtestClient(),
    private val probeUrl: String = DEFAULT_PROBE_URL,
) : CommandHandler {
    override val name = "speedtest"
    override val category = "Device"
    override val summary = "Measure download throughput (5 MB Cloudflare probe, 10s timeout)"
    override val usage = "speedtest"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(probeUrl)
                    .get()
                    .build()
                val startNs = System.nanoTime()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext CommandOutcome.error("Speedtest probe failed (HTTP ${resp.code}).")
                    }
                    val stream = resp.body?.byteStream()
                        ?: return@withContext CommandOutcome.error("Speedtest failed: empty response body.")
                    val buffer = ByteArray(16 * 1024)
                    var totalBytes = 0L
                    stream.use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            totalBytes += read
                        }
                    }
                    if (totalBytes <= 0L) {
                        return@withContext CommandOutcome.error("Speedtest failed: 0 bytes received.")
                    }
                    val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
                    val mbps = (totalBytes * 8.0) / (elapsedSec * 1_000_000.0)
                    val totalMb = totalBytes / (1024.0 * 1024.0)
                    CommandOutcome.success(
                        String.format(
                            Locale.US,
                            "Download: %.2f Mbps (%.2f MB in %.2f s)",
                            mbps,
                            totalMb,
                            elapsedSec,
                        ),
                    )
                }
            } catch (_: InterruptedIOException) {
                CommandOutcome.error("Speedtest timed out after 10s.")
            } catch (_: Exception) {
                CommandOutcome.error("Speedtest failed: offline or network unreachable.")
            }
        }
    }

    companion object {
        const val DEFAULT_PROBE_URL = "https://speed.cloudflare.com/__down?bytes=5000000"
        const val TIMEOUT_SECONDS = 10L

        fun defaultSpeedtestClient(): OkHttpClient = HttpClientProvider.utilityClient.newBuilder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}

class TtsCommand : CommandHandler {
    override val name = "tts"
    override val category = "Media"
    override val summary = "Speak text aloud via Android TextToSpeech"
    override val usage = "tts <text>"

    private var ttsEngine: TextToSpeech? = null

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val text = ast.rawArgRemainder.trim()
        if (text.isEmpty()) return CommandOutcome.error("Usage: $usage")

        val ready = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main.immediate) {
            if (ttsEngine == null) {
                ttsEngine = TextToSpeech(ctx.context.applicationContext) { status ->
                    ready.complete(status == TextToSpeech.SUCCESS)
                }
            } else {
                ready.complete(true)
            }
        }

        val ok = withTimeoutOrNull(4_000L) { ready.await() } ?: false
        if (!ok) {
            return CommandOutcome.error("TextToSpeech initialization failed.")
        }

        withContext(Dispatchers.Main.immediate) {
            ttsEngine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "shiro_tts_${System.currentTimeMillis()}")
        }
        return CommandOutcome.success("Speaking: $text")
    }
}

class MusicCommand : CommandHandler {
    override val name = "music"
    override val category = "Media"
    override val summary = "Control active media playback (play | pause | next | prev)"
    override val usage = "music [play|pause|next|prev|toggle]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val sub = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT) ?: "toggle"
        val keyCode = when (sub) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "toggle", "playpause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            else -> return CommandOutcome.error("Usage: $usage")
        }

        val am = ctx.context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return CommandOutcome.error("AudioManager unavailable.")
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return CommandOutcome.success("Media command dispatched: $sub")
    }
}

class InfoCommand : CommandHandler {
    override val name = "info"
    override val category = "Apps"
    override val summary = "Inspect detailed package metadata for an app"
    override val usage = "info [-p] <app>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = ast.positionalArgs.joinToString(" ").trim()
        if (query.isEmpty()) return CommandOutcome.error("Usage: $usage")

        val apps = ctx.appRepository.appsFlow.value
        val app = when (val res = LaunchCommand.resolveAppQuery(query, apps, ast.hasFlag("p"))) {
            is AppQueryResolution.NotFound -> return CommandOutcome.error("No app matching '$query'.")
            is AppQueryResolution.Unique -> res.app
            is AppQueryResolution.Ambiguous -> {
                val lines = mutableListOf(
                    CommandOutputLine(
                        "Multiple apps match '$query' (${res.matches.size}) — choose app:",
                        ConsoleOutputMode.WARNING,
                    ),
                )
                res.matches.forEachIndexed { idx, candidate ->
                    lines.add(
                        CommandOutputLine(
                            "  ${idx + 1}. ${LaunchCommand.formatDisambiguatedLine(candidate)}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.showAppDisambiguation("info", res.matches) { chosen ->
                        ctx.host.executeNestedCommand("info -p ${chosen.packageName}")
                    }
                }
                return CommandOutcome(0, lines)
            }
        }

        val pkgInfo: PackageInfo? = runCatching {
            ctx.context.packageManager.getPackageInfo(app.packageName, 0)
        }.getOrNull()

        val versionName = pkgInfo?.versionName ?: "unknown"
        val versionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: -1L
        val targetSdk = pkgInfo?.applicationInfo?.targetSdkVersion ?: -1

        return CommandOutcome.ok(
            CommandOutputLine("App Info: ${app.appLabel}", ConsoleOutputMode.WARNING),
            CommandOutputLine("+ Package: ${app.packageName}", ConsoleOutputMode.STDOUT),
            CommandOutputLine("+ Category: ${app.categoryLabel}", ConsoleOutputMode.STDOUT),
            CommandOutputLine("+ Version: $versionName ($versionCode) | Target SDK: $targetSdk", ConsoleOutputMode.STDOUT),
            CommandOutputLine("+ Launches: ${app.launchCount} | Work: ${app.isWorkProfile} | Clone: ${app.isCloneProfile} | Private: ${app.isPrivateSpace}", ConsoleOutputMode.STDOUT),
        )
    }
}

class UninstallCommand : CommandHandler {
    override val name = "uninstall"
    override val category = "Apps"
    override val summary = "Prompt OS uninstallation for a matching application"
    override val usage = "uninstall [-p] <app>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = ast.positionalArgs.joinToString(" ").trim()
        if (query.isEmpty()) return CommandOutcome.error("Usage: $usage")

        val apps = ctx.appRepository.appsFlow.value
        val app = when (val res = LaunchCommand.resolveAppQuery(query, apps, ast.hasFlag("p"))) {
            is AppQueryResolution.NotFound -> return CommandOutcome.error("No app matching '$query'.")
            is AppQueryResolution.Unique -> res.app
            is AppQueryResolution.Ambiguous -> {
                val lines = mutableListOf(
                    CommandOutputLine(
                        "Multiple apps match '$query' (${res.matches.size}) — choose app to uninstall:",
                        ConsoleOutputMode.WARNING,
                    ),
                )
                res.matches.forEachIndexed { idx, candidate ->
                    lines.add(
                        CommandOutputLine(
                            "  ${idx + 1}. ${LaunchCommand.formatDisambiguatedLine(candidate)}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.showAppDisambiguation("uninstall", res.matches) { chosen ->
                        ctx.host.executeNestedCommand("uninstall -p ${chosen.packageName}")
                    }
                }
                return CommandOutcome(0, lines)
            }
        }

        val intent = buildUninstallIntent(app.packageName)
        val activity = ctx.activityProvider()
        if (ctx.prefs.privacyShieldEnabled && activity != null) {
            val authorized = CompletableDeferred<Boolean>()
            withContext(Dispatchers.Main.immediate) {
                AppLockGate.requestActionVerification(
                    activity = activity,
                    prefs = ctx.prefs,
                    title = "Confirm App Uninstall",
                    subtitle = "Privacy Shield: verify identity before removing ${app.appLabel}",
                    allowUnsecuredIfUnconfigured = false,
                    onAuthorized = { authorized.complete(true) },
                    onDenied = { authorized.complete(false) },
                )
            }
            if (!authorized.await()) {
                return CommandOutcome.error("Verification canceled — uninstall blocked.")
            }
        }
        return try {
            ctx.context.startActivity(intent)
            CommandOutcome.warning("Requesting uninstall for ${app.appLabel} (${app.packageName})...")
        } catch (_: Exception) {
            CommandOutcome.error("Unable to launch uninstaller for ${app.packageName}.")
        }
    }

    companion object {
        internal fun buildUninstallIntent(packageName: String): Intent =
            Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
