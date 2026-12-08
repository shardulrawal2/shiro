package com.coderGtm.yantra.commands.core

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.coderGtm.yantra.BuildConfig
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppCategoryMapper
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandDispatcher
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.data.db.TodoEntity
import com.coderGtm.yantra.search.FuzzyMatcher
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import com.coderGtm.yantra.theme.ThemeRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

object CoreCommands {
    fun buildAll(
        dispatcherProvider: () -> CommandDispatcher,
        weatherService: WeatherService,
    ): List<CommandHandler> = listOf(
        LaunchCommand(),
        ListCommand(dispatcherProvider),
        HelpCommand(dispatcherProvider),
        ClearCommand(),
        EchoCommand(),
        SettingsCommand("settings"),
        SettingsCommand("config"),
        CalcCommand(),
        FlashCommand(),
        LockCommand(),
        WeatherCommand(weatherService),
        LocationCommand(),
        TodoCommand(),
        TimerCommand(),
        SysInfoCommand(),
        VibeCommand(),
        CdCommand(),
        LsCommand(),
        PwdCommand(),
        OpenCommand(),
        UiDialogCommand("themes", "Open Visual Theme Browser (SCR-04)") { it.openThemeBrowser() },
        UiDialogCommand("fonts", "Open Font Picker & Importer (SCR-06)") { it.openFontPicker() },
        UiDialogCommand("suggestions", "Open Primary Suggestions Manager (SCR-05)") { it.openSuggestionsManager() },
    )
}

class UiDialogCommand(
    override val name: String,
    override val summary: String,
    private val action: (com.coderGtm.yantra.commands.CommandHostCallbacks) -> Unit,
) : CommandHandler {
    override val category = "System"
    override val usage = name
    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) { action(ctx.host) }
        return CommandOutcome.info("Opening $name...", isItalic = true)
    }
}

sealed class AppQueryResolution {
    data object NotFound : AppQueryResolution()
    data class Unique(val app: AppBlock) : AppQueryResolution()
    data class Ambiguous(val matches: List<AppBlock>) : AppQueryResolution()
}

class LaunchCommand : CommandHandler {
    override val name = "launch"
    override val category = "Apps"
    override val summary = "Launch an installed app or pinned PWA via fuzzy match"
    override val usage = "launch [-p] <query>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = ast.positionalArgs.joinToString(" ").trim()
        if (query.isEmpty()) {
            return CommandOutcome.error("Usage: $usage")
        }

        val apps = ctx.appRepository.appsFlow.value
        val byPackage = ast.hasFlag("p")
        return when (val resolution = resolveAppQuery(query, apps, byPackage)) {
            is AppQueryResolution.NotFound ->
                CommandOutcome.error("No matching app found for '$query'.")

            is AppQueryResolution.Unique ->
                executeLaunchForTarget(ctx, query, resolution.app)

            is AppQueryResolution.Ambiguous -> {
                val lines = mutableListOf(
                    CommandOutputLine(
                        "Multiple apps match '$query' (${resolution.matches.size}) — choose app:",
                        ConsoleOutputMode.WARNING,
                    ),
                )
                resolution.matches.forEachIndexed { idx, app ->
                    lines.add(
                        CommandOutputLine(
                            "  ${idx + 1}. ${formatDisambiguatedLine(app)}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.showAppDisambiguation("launch", resolution.matches) { chosen ->
                        ctx.host.executeNestedCommand("launch -p ${chosen.packageName}")
                    }
                }
                CommandOutcome(0, lines)
            }
        }
    }

    companion object {
        fun resolveAppQuery(
            query: String,
            apps: List<AppBlock>,
            byPackage: Boolean,
        ): AppQueryResolution {
            if (byPackage) {
                val exactPkg = apps.firstOrNull { it.packageName.equals(query, ignoreCase = true) }
                if (exactPkg != null) return AppQueryResolution.Unique(exactPkg)
                val pkgMatches = apps.filter { FuzzyMatcher.safeContainsFilter(query, it.packageName) }
                return when (pkgMatches.size) {
                    0 -> AppQueryResolution.NotFound
                    1 -> AppQueryResolution.Unique(pkgMatches.first())
                    else -> AppQueryResolution.Ambiguous(pkgMatches)
                }
            }

            val normQuery = AppBlock.normalizeLabel(query)
            val exactLabelMatches = apps.filter { it.normalizedLabel == normQuery }
            if (exactLabelMatches.size == 1) {
                return AppQueryResolution.Unique(exactLabelMatches.first())
            }
            if (exactLabelMatches.size > 1) {
                return AppQueryResolution.Ambiguous(exactLabelMatches)
            }

            val best = FuzzyMatcher.findBestApp(query, apps) ?: return AppQueryResolution.NotFound
            val sameLabelAsBest = apps.filter { it.normalizedLabel == best.normalizedLabel }
            return if (sameLabelAsBest.size > 1) {
                AppQueryResolution.Ambiguous(sameLabelAsBest)
            } else {
                AppQueryResolution.Unique(best)
            }
        }

        fun formatDisambiguatedLine(app: AppBlock): String = buildString {
            append("${app.appLabel} (${app.packageName})")
            if (app.isWorkProfile) append(" [Work]")
            if (app.isPrivateSpace) append(" [Private]")
            if (app.isCloneProfile) append(" [Clone]")
            if (app.isPinnedShortcut) append(" [PWA]")
        }

        suspend fun executeLaunchForTarget(
            ctx: CommandContext,
            query: String,
            target: AppBlock,
        ): CommandOutcome {
            val lines = mutableListOf(
                CommandOutputLine("Locating '$query'...", ConsoleOutputMode.STDOUT, isItalic = true),
                CommandOutputLine("+ Found ${formatDisambiguatedLine(target)}", ConsoleOutputMode.STDOUT),
            )

            val activity = ctx.activityProvider()
            if (activity != null && AppLockGate.isLockConfigured(ctx.prefs)) {
                val authorized = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main.immediate) {
                    AppLockGate.requestUnlock(
                        activity = activity,
                        prefs = ctx.prefs,
                        appLabel = target.appLabel,
                        onAuthorized = { authorized.complete(true) },
                        onDenied = { authorized.complete(false) },
                    )
                }
                if (!authorized.await()) {
                    return CommandOutcome.error("App Lock verification canceled for ${target.appLabel}.")
                }
            }

            val launched = withContext(Dispatchers.Main.immediate) {
                ctx.host.launchAppBlock(target)
            }
            return if (launched) {
                lines.add(CommandOutputLine("Launching ${target.appLabel}...", ConsoleOutputMode.SUCCESS))
                CommandOutcome(0, lines)
            } else {
                CommandOutcome.error("Unable to launch ${target.appLabel} (${target.packageName}).")
            }
        }
    }
}

class ListCommand(
    private val dispatcherProvider: () -> CommandDispatcher,
) : CommandHandler {
    override val name = "list"
    override val category = "System"
    override val summary = "List apps, contacts, aliases, themes, todos, or commands"
    override val usage = "list [apps [-p] | contacts | aliases | themes | todos | commands [category]]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val target = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT) ?: "apps"
        val subArg = ast.positionalArgs.getOrNull(1)?.lowercase(Locale.ROOT)
        val showPackages = ast.hasFlag("p")

        return when (target) {
            "apps" -> listCategorizedApps(ctx.appRepository.appsFlow.value, showPackages)
            "aliases" -> {
                val aliases = ctx.aliasManager.getAllCached()
                if (aliases.isEmpty()) {
                    CommandOutcome.info("No aliases defined. Use: alias <name> = <command>")
                } else {
                    val out = mutableListOf(CommandOutputLine("Aliases (${aliases.size}):", ConsoleOutputMode.WARNING))
                    aliases.forEach { alias ->
                        out.add(CommandOutputLine("+ ${alias.aliasName} = ${alias.commandExpansion}", ConsoleOutputMode.STDOUT))
                    }
                    CommandOutcome(0, out)
                }
            }
            "themes" -> {
                val out = mutableListOf(CommandOutputLine("Built-In Themes (${ThemeRegistry.PRESETS.size}):", ConsoleOutputMode.WARNING))
                ThemeRegistry.PRESETS.forEach { palette ->
                    val activeMark = if (ctx.prefs.theme == palette.id) " [active]" else ""
                    out.add(CommandOutputLine("+ [${palette.id}] ${palette.name}$activeMark", ConsoleOutputMode.STDOUT))
                }
                CommandOutcome(0, out)
            }
            "todos" -> TodoCommand().execute(ctx, ParsedCommandAST("todo ls", "todo ls", "todo", emptyMap(), listOf("ls"), "ls"))
            "commands" -> CommandCatalogFormatter.formatCategorized(dispatcherProvider().registeredHandlers(), subArg)
            "contacts" -> listContacts(ctx)
            else -> CommandOutcome.error("Unknown list target '$target'. Usage: $usage")
        }
    }

    private fun listCategorizedApps(apps: List<AppBlock>, showPackages: Boolean): CommandOutcome {
        if (apps.isEmpty()) {
            return CommandOutcome.info("No apps indexed yet.")
        }
        val grouped = apps.groupBy { it.categoryLabel }
        val lines = mutableListOf(CommandOutputLine("Installed Apps (${apps.size}):", ConsoleOutputMode.WARNING))

        AppCategoryMapper.CATEGORY_ORDER.forEach { heading ->
            val group = grouped[heading].orEmpty()
            if (group.isNotEmpty()) {
                lines.add(CommandOutputLine(":: $heading (${group.size})", ConsoleOutputMode.WARNING))
                group.forEach { app ->
                    val suffix = buildString {
                        if (showPackages) append(" (${app.packageName})")
                        if (app.isWorkProfile) append(" [Work]")
                        if (app.isPrivateSpace) append(" [Private]")
                        if (app.isCloneProfile) append(" [Clone]")
                        if (app.isPinnedShortcut) append(" [PWA]")
                    }
                    lines.add(CommandOutputLine("  + ${app.appLabel}$suffix", ConsoleOutputMode.STDOUT))
                }
            }
        }
        return CommandOutcome(0, lines)
    }

    private suspend fun listContacts(ctx: CommandContext): CommandOutcome {
        val granted = ContextCompat.checkSelfPermission(
            ctx.context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return CommandOutcome.warning("Contacts permission missing! Grant READ_CONTACTS in Settings > Permissions.")
        }

        val names = withContext(Dispatchers.IO) {
            val found = linkedSetOf<String>()
            ctx.context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim().orEmpty()
                        if (name.isNotEmpty()) found.add(name)
                    }
                }
            }
            found.toList()
        }

        ctx.host.updateContactsCache(names)
        if (names.isEmpty()) {
            return CommandOutcome.info("No contacts with phone numbers found.")
        }
        val lines = mutableListOf(CommandOutputLine("Contacts (${names.size}):", ConsoleOutputMode.WARNING))
        names.take(50).forEach { lines.add(CommandOutputLine("+ $it", ConsoleOutputMode.STDOUT)) }
        if (names.size > 50) {
            lines.add(CommandOutputLine("+ ...and ${names.size - 50} more.", ConsoleOutputMode.STDOUT))
        }
        return CommandOutcome(0, lines)
    }
}

class HelpCommand(
    private val dispatcherProvider: () -> CommandDispatcher,
) : CommandHandler {
    override val name = "help"
    override val category = "Core"
    override val summary = "Show Shiro CLI commands or detailed usage for a command"
    override val usage = "help [command]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val dispatcher = dispatcherProvider()
        val query = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT)
        if (!query.isNullOrEmpty()) {
            val target = dispatcher.findHandler(query)
                ?: return CommandOutcome.error("No help entry found for '$query'.")
            return CommandOutcome.ok(
                CommandOutputLine("Command: ${target.name} [${target.category}]", ConsoleOutputMode.WARNING),
                CommandOutputLine("+ ${target.summary}", ConsoleOutputMode.STDOUT),
                CommandOutputLine("+ Usage: ${target.usage}", ConsoleOutputMode.SUCCESS),
            )
        }

        return CommandCatalogFormatter.formatCategorized(
            handlers = dispatcher.registeredHandlers(),
            filterCategory = null,
            bannerOverride = "Shiro CLI v${BuildConfig.VERSION_NAME} — ${dispatcher.registeredCommandNames().size} Commands",
        )
    }
}

object CommandCatalogFormatter {
    data class CatalogGroup(
        val key: String,
        val header: String,
        val commands: Set<String>,
    )

    val GROUPS: List<CatalogGroup> = listOf(
        CatalogGroup(
            key = "apps",
            header = "── APPS & FILES ──",
            commands = setOf("launch", "list", "info", "uninstall", "open", "ls", "cd", "pwd"),
        ),
        CatalogGroup(
            key = "system",
            header = "── SYSTEM & DEVICE ──",
            commands = setOf(
                "help", "clear", "echo", "settings", "config", "flash", "lock", "location",
                "timer", "sysinfo", "vibe", "battery", "screentime", "alarm", "bluetooth",
                "internet", "speedtest", "tts", "permissions",
            ),
        ),
        CatalogGroup(
            key = "comms",
            header = "── COMMS & MEDIA ──",
            commands = setOf("call", "text", "email", "notify", "music"),
        ),
        CatalogGroup(
            key = "web",
            header = "── WEB & KNOWLEDGE ──",
            commands = setOf("search", "web", "news", "weather", "time", "dict", "translate", "quote", "bored"),
        ),
        CatalogGroup(
            key = "customize",
            header = "── CUSTOMIZE ──",
            commands = setOf("theme", "themes", "setclr", "fonts", "bg", "alias", "unalias", "suggestions", "tutorial"),
        ),
        CatalogGroup(
            key = "power",
            header = "── POWER & AUTOMATION ──",
            commands = setOf("calc", "todo", "notes", "ai", "gupt", "init", "scripts", "run", "sleep", "backup"),
        ),
        CatalogGroup(
            key = "fun",
            header = "── FUN & EXTRAS ──",
            commands = setOf("play", "zen", "matrix", "shiro"),
        ),
    )

    private val SHORT_SUMMARIES = mapOf(
        "launch" to "Fuzzy-launch any app",
        "list" to "List apps, cmds, aliases, todos",
        "info" to "Inspect app package details",
        "uninstall" to "Open OS app uninstaller",
        "open" to "Open a file with viewer",
        "ls" to "List directory files",
        "cd" to "Change working directory",
        "pwd" to "Print current directory",
        "help" to "Show commands or cmd usage",
        "clear" to "Clear terminal scrollback",
        "echo" to "Print text to terminal",
        "settings" to "Open Shiro settings hub",
        "config" to "Open Shiro settings hub",
        "flash" to "Toggle camera LED torch",
        "lock" to "Lock screen via Accessibility",
        "location" to "Show GPS coordinates & city",
        "timer" to "Show uptime or countdown",
        "sysinfo" to "Device OS, RAM & CPU stats",
        "vibe" to "Multi-sensory chime & haptic presets",
        "battery" to "Battery level & charge bar",
        "screentime" to "Daily app usage stats",
        "alarm" to "Set an OS Clock alarm",
        "bluetooth" to "Bluetooth status & settings",
        "internet" to "Network info & connectivity",
        "speedtest" to "Measure download Mbps",
        "tts" to "Speak text aloud via TTS",
        "permissions" to "Open Shiro permission sheet",
        "call" to "Dial a contact or number",
        "text" to "Send an SMS message",
        "email" to "Compose an email intent",
        "notify" to "Post a Shiro notification",
        "music" to "Media play/pause/next/prev",
        "search" to "Search web (-e=google|ddg|yt)",
        "web" to "Open a URL in browser",
        "news" to "Open configured news site",
        "weather" to "Live weather forecast & AQI",
        "time" to "Local or world city clock",
        "dict" to "English dictionary lookup",
        "translate" to "Translate text via MyMemory",
        "quote" to "ZenQuotes wisdom & offline pool",
        "bored" to "Suggest a quick activity",
        "theme" to "Switch active color theme",
        "themes" to "Open custom theme designer",
        "setclr" to "Edit custom theme hex slot",
        "fonts" to "Pick or import TTF font",
        "bg" to "Set, crop or reset wallpaper",
        "alias" to "Create command shortcut",
        "unalias" to "Remove a command alias",
        "suggestions" to "Edit primary chip strip",
        "tutorial" to "Replay Shiro onboarding wizard",
        "calc" to "Evaluate math expressions",
        "todo" to "Manage terminal task list",
        "notes" to "Create & view local notes",
        "ai" to "Ask BYOK AI assistant",
        "gupt" to "Private incognito browser",
        "init" to "Run startup init Lua script",
        "scripts" to "Manage Lua scripts",
        "run" to "Execute sandboxed Lua script",
        "sleep" to "Toggle queue-only sleep mode",
        "backup" to "Encrypted .shirobak backup",
        "play" to "Arcade Hub: Snake, 2048, Wordle, TTT",
        "zen" to "Deep Focus Studio + soundscapes",
        "matrix" to "Interactive Matrix rain + soundtrack",
        "shiro" to "Interactive animated Shiro companion",
    )

    fun tightSummary(handler: CommandHandler): String {
        val raw = SHORT_SUMMARIES[handler.name] ?: handler.summary
        if (raw.length <= 45) return raw
        val cut = raw.take(44)
        val lastSpace = cut.lastIndexOf(' ')
        return (if (lastSpace > 18) cut.substring(0, lastSpace) else cut).trimEnd() + "…"
    }

    fun formatCategorized(
        handlers: List<CommandHandler>,
        filterCategory: String?,
        bannerOverride: String? = null,
    ): CommandOutcome {
        val byName = handlers.associateBy { it.name }
        val normalizedFilter = filterCategory?.trim()?.lowercase(Locale.ROOT)
        val matchedGroups = if (normalizedFilter.isNullOrEmpty()) {
            GROUPS
        } else {
            GROUPS.filter { grp ->
                grp.key == normalizedFilter ||
                    grp.header.lowercase(Locale.ROOT).contains(normalizedFilter)
            }
        }
        if (matchedGroups.isEmpty()) {
            val validKeys = GROUPS.joinToString(", ") { it.key }
            return CommandOutcome.error("Unknown category '$filterCategory'. Try: $validKeys")
        }

        val lines = mutableListOf<CommandOutputLine>()
        bannerOverride?.let {
            lines.add(CommandOutputLine(it, ConsoleOutputMode.WARNING))
        }

        val assigned = HashSet<String>()
        GROUPS.forEach { assigned.addAll(it.commands) }

        matchedGroups.forEach { group ->
            val groupHandlers = group.commands.mapNotNull { byName[it] }
            if (groupHandlers.isNotEmpty()) {
                lines.add(CommandOutputLine(group.header, ConsoleOutputMode.WARNING))
                groupHandlers.forEach { h ->
                    val namePad = if (h.name.length < 10) h.name.padEnd(10) else h.name
                    lines.add(
                        CommandOutputLine(
                            "  $namePad — ${tightSummary(h)}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
            }
        }

        if (normalizedFilter.isNullOrEmpty()) {
            val extra = handlers.filter { it.name !in assigned }
            if (extra.isNotEmpty()) {
                lines.add(CommandOutputLine("── MORE ──", ConsoleOutputMode.WARNING))
                extra.forEach { h ->
                    val namePad = if (h.name.length < 10) h.name.padEnd(10) else h.name
                    lines.add(
                        CommandOutputLine(
                            "  $namePad — ${tightSummary(h)}",
                            ConsoleOutputMode.STDOUT,
                        ),
                    )
                }
            }
        }

        lines.add(CommandOutputLine("Tip: Type 'help <cmd>' for flags & examples.", ConsoleOutputMode.SUCCESS))
        return CommandOutcome(0, lines)
    }
}

class ClearCommand : CommandHandler {
    override val name = "clear"
    override val category = "Core"
    override val summary = "Clear terminal output buffer"
    override val usage = "clear"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome =
        CommandOutcome.cleared()
}

class EchoCommand : CommandHandler {
    override val name = "echo"
    override val category = "Core"
    override val summary = "Print text to the Shiro terminal"
    override val usage = "echo <text>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val raw = ast.rawArgRemainder
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace("\$USER", ctx.prefs.username)
            .replace("\$CWD", ctx.host.getCurrentDir().absolutePath)
        return CommandOutcome.info(raw)
    }
}

class SettingsCommand(override val name: String) : CommandHandler {
    override val category = "System"
    override val summary = "Open Shiro CLI settings & customization menu"
    override val usage = name

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openSettingsHub()
        }
        return CommandOutcome.info("Opening Shiro Settings...", isItalic = true)
    }
}

class CalcCommand : CommandHandler {
    override val name = "calc"
    override val category = "Utilities"
    override val summary = "Evaluate arithmetic expressions (+ - * / ^ % sqrt sin cos log)"
    override val usage = "calc <expression>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val expr = ast.rawArgRemainder.trim()
        return when (val result = CalcEvaluator.evaluate(expr)) {
            is CalcEvaluator.CalcResult.Value -> CommandOutcome.success("= ${result.formatted}")
            is CalcEvaluator.CalcResult.Error -> CommandOutcome.error(result.message)
        }
    }
}

class FlashCommand : CommandHandler {
    override val name = "flash"
    override val category = "Device"
    override val summary = "Toggle or set the camera LED flashlight"
    override val usage = "flash [on|off]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val cameraManager = ctx.context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return CommandOutcome.error("Camera service unavailable on this device.")

        val torchCameraId = try {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        } ?: return CommandOutcome.error("No flashlight hardware available.")

        val arg = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT)
        val desired = when (arg) {
            null -> !torchEnabled
            "on", "1", "true" -> true
            "off", "0", "false" -> false
            else -> return CommandOutcome.error("Usage: $usage")
        }

        return try {
            cameraManager.setTorchMode(torchCameraId, desired)
            torchEnabled = desired
            CommandOutcome.success("Flashlight turned ${if (desired) "ON" else "OFF"}.")
        } catch (e: Exception) {
            CommandOutcome.error("Unable to control flashlight: ${e.message ?: "hardware busy"}")
        }
    }

    companion object {
        @Volatile
        private var torchEnabled = false
    }
}

class LockCommand : CommandHandler {
    override val name = "lock"
    override val category = "Device"
    override val summary = "Lock device screen via Shiro Accessibility Service"
    override val usage = "lock"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val locked = withContext(Dispatchers.Main.immediate) {
            ctx.host.requestScreenLock()
        }
        return if (locked) {
            CommandOutcome.success("Locking screen...")
        } else {
            CommandOutcome.warning(
                "Screen Lock requires Shiro Accessibility Service. Enable it in Settings > Permissions.",
            )
        }
    }
}

class WeatherCommand(
    private val weatherService: WeatherService,
) : CommandHandler {
    override val name = "weather"
    override val category = "Utilities"
    override val summary = "Show current weather ([city] -aqi -d -f)"
    override val usage = "weather [city] [-aqi] [-d] [-f]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = WeatherQuery(
            city = ast.positionalArgs.joinToString(" ").trim(),
            includeAqi = ast.hasFlag("aqi"),
            detailed = ast.hasFlag("d") || ast.hasFlag("detail"),
            fahrenheit = ast.hasFlag("f"),
        )
        return when (val outcome = weatherService.fetchWeather(query, ctx.prefs.locale)) {
            is WeatherService.FetchOutcome.Success -> {
                val out = outcome.result.lines.map { CommandOutputLine(it, ConsoleOutputMode.STDOUT) }.toMutableList()
                outcome.result.warningNote?.let {
                    out.add(CommandOutputLine(it, ConsoleOutputMode.WARNING))
                }
                CommandOutcome(0, out)
            }
            is WeatherService.FetchOutcome.Failure -> CommandOutcome.error(outcome.message)
        }
    }
}

class LocationCommand : CommandHandler {
    override val name = "location"
    override val category = "Device"
    override val summary = "Fetch current GPS/network coordinates and city name (one-shot)"
    override val usage = "location"

    @Suppress("DEPRECATION")
    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val fineGranted = ContextCompat.checkSelfPermission(
            ctx.context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            ctx.context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            return CommandOutcome.warning("Permission denied! Grant location permission to use 'location'.")
        }

        val lm = ctx.context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return CommandOutcome.error("LocationManager unavailable.")

        val location = withTimeoutOrNull(8_000L) {
            resolveOneShotLocation(ctx.context, lm)
        } ?: return CommandOutcome.error("Location unavailable. Ensure GPS/Network location is enabled.")

        val geoLabel = withContext(Dispatchers.IO) {
            runCatching {
                val geocoder = Geocoder(ctx.context, Locale.getDefault())
                val list = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                val addr = list?.firstOrNull()
                listOfNotNull(addr?.locality, addr?.adminArea, addr?.countryName)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
            }.getOrNull().orEmpty()
        }

        val lines = mutableListOf(
            CommandOutputLine(
                String.format(Locale.US, "Coordinates: %.5f, %.5f (±%.0fm)", location.latitude, location.longitude, location.accuracy),
                ConsoleOutputMode.SUCCESS,
            ),
        )
        if (geoLabel.isNotBlank()) {
            lines.add(CommandOutputLine("+ Address: $geoLabel", ConsoleOutputMode.STDOUT))
        }
        return CommandOutcome(0, lines)
    }

    @Suppress("MissingPermission", "DEPRECATION")
    private suspend fun resolveOneShotLocation(context: Context, lm: LocationManager): Location? {
        val provider = when {
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        } ?: return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                lm.getCurrentLocation(
                    provider,
                    null,
                    ContextCompat.getMainExecutor(context),
                ) { loc ->
                    if (cont.isActive) cont.resume(loc ?: lm.getLastKnownLocation(provider))
                }
            }
        }
        return lm.getLastKnownLocation(provider)
    }
}

class TodoCommand : CommandHandler {
    override val name = "todo"
    override val category = "Productivity"
    override val summary = "Dual-mode checklist UI (`todo`) & CLI (`add|ls|done|rm|clear`)"
    override val usage = "todo [ui | add <text> | ls | done <id> | undone <id> | rm <id> | clear]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val rawFirst = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT)
        val dao = ctx.database.todoDao()

        if (rawFirst == null || rawFirst == "ui" || rawFirst == "open") {
            val items = withContext(Dispatchers.IO) { dao.getAll() }
            withContext(Dispatchers.Main.immediate) {
                ctx.host.openTodoManager()
            }
            val openCount = items.count { !it.isCompleted }
            return CommandOutcome.info(
                "Opening interactive Todo Manager ($openCount open / ${items.size} total)...",
                isItalic = true,
            )
        }

        return when (rawFirst) {
            "ls", "list" -> {
                val items = withContext(Dispatchers.IO) { dao.getAll() }
                if (items.isEmpty()) {
                    CommandOutcome.info("Todo list is empty. Run 'todo' to manage visually or 'todo add <task>'.")
                } else {
                    val out = mutableListOf(CommandOutputLine("Todos (${items.size}):", ConsoleOutputMode.WARNING))
                    items.forEach { item ->
                        val mark = if (item.isCompleted) "[x]" else "[ ]"
                        val mode = if (item.isCompleted) ConsoleOutputMode.SUCCESS else ConsoleOutputMode.STDOUT
                        out.add(CommandOutputLine("  #${item.id} $mark ${item.title}", mode))
                    }
                    CommandOutcome(0, out)
                }
            }
            "add" -> {
                val title = ast.positionalArgs.drop(1).joinToString(" ").trim()
                if (title.isEmpty()) return CommandOutcome.error("Usage: todo add <task>")
                val id = withContext(Dispatchers.IO) {
                    dao.insert(TodoEntity(title = title, createdAt = System.currentTimeMillis()))
                }
                CommandOutcome.success("Added todo #$id: $title")
            }
            "done", "check" -> {
                val id = ast.positionalArgs.getOrNull(1)?.toLongOrNull()
                    ?: return CommandOutcome.error("Usage: todo done <id>")
                val items = withContext(Dispatchers.IO) { dao.getAll() }
                val target = items.firstOrNull { it.id == id }
                    ?: return CommandOutcome.error("Todo #$id not found.")
                withContext(Dispatchers.IO) {
                    dao.update(target.copy(isCompleted = true, completedAt = System.currentTimeMillis()))
                }
                CommandOutcome.success("Completed todo #$id: ${target.title}")
            }
            "undone", "uncheck" -> {
                val id = ast.positionalArgs.getOrNull(1)?.toLongOrNull()
                    ?: return CommandOutcome.error("Usage: todo undone <id>")
                val items = withContext(Dispatchers.IO) { dao.getAll() }
                val target = items.firstOrNull { it.id == id }
                    ?: return CommandOutcome.error("Todo #$id not found.")
                withContext(Dispatchers.IO) {
                    dao.update(target.copy(isCompleted = false, completedAt = null))
                }
                CommandOutcome.success("Reopened todo #$id: ${target.title}")
            }
            "rm", "del" -> {
                val id = ast.positionalArgs.getOrNull(1)?.toLongOrNull()
                    ?: return CommandOutcome.error("Usage: todo rm <id>")
                val deleted = withContext(Dispatchers.IO) { dao.deleteById(id) }
                if (deleted > 0) {
                    CommandOutcome.success("Removed todo #$id.")
                } else {
                    CommandOutcome.error("Todo #$id not found.")
                }
            }
            "clear" -> {
                val count = withContext(Dispatchers.IO) { dao.clearCompleted() }
                CommandOutcome.success("Cleared $count completed todo(s).")
            }
            else -> {
                val title = ast.positionalArgs.joinToString(" ").trim()
                val id = withContext(Dispatchers.IO) {
                    dao.insert(TodoEntity(title = title, createdAt = System.currentTimeMillis()))
                }
                CommandOutcome.success("Added todo #$id: $title")
            }
        }
    }
}

class TimerCommand : CommandHandler {
    override val name = "timer"
    override val category = "Utilities"
    override val summary = "Start a countdown timer (e.g., timer 5m Tea)"
    override val usage = "timer <duration[s|m|h]> [label]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val rawDur = ast.positionalArgs.firstOrNull()
            ?: return CommandOutcome.error("Usage: $usage")
        val seconds = parseDurationSeconds(rawDur)
            ?: return CommandOutcome.error("Invalid duration '$rawDur'. Examples: 30s, 5m, 1h")
        val label = ast.positionalArgs.drop(1).joinToString(" ").trim().ifEmpty { "Shiro Timer" }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            ctx.context.startActivity(intent)
            CommandOutcome.success("Timer set for ${seconds}s ($label).")
        } catch (_: Exception) {
            CommandOutcome.error("No Clock app available to handle timer.")
        }
    }

    internal fun parseDurationSeconds(raw: String): Int? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return null
        val multiplier = when (clean.last()) {
            's' -> 1
            'm' -> 60
            'h' -> 3600
            else -> if (clean.last().isDigit()) 1 else return null
        }
        val numPart = if (clean.last().isDigit()) clean else clean.dropLast(1)
        val amount = numPart.toIntOrNull() ?: return null
        if (amount <= 0) return null
        return amount * multiplier
    }
}

class SysInfoCommand : CommandHandler {
    override val name = "sysinfo"
    override val category = "Device"
    override val summary = "Display Android OS, device, RAM, storage, battery, and uptime"
    override val usage = "sysinfo"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val am = ctx.context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalStorageGb = (statFs.blockCountLong * statFs.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val freeStorageGb = (statFs.availableBlocksLong * statFs.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        val batteryIntent = ContextCompat.registerReceiver(
            ctx.context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val uptimeSec = SystemClock.elapsedRealtime() / 1000L
        val hours = uptimeSec / 3600L
        val mins = (uptimeSec % 3600L) / 60L

        return CommandOutcome.ok(
            CommandOutputLine("Shiro System Info", ConsoleOutputMode.WARNING),
            CommandOutputLine("+ Device: ${Build.MANUFACTURER} ${Build.MODEL}", ConsoleOutputMode.STDOUT),
            CommandOutputLine("+ Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", ConsoleOutputMode.STDOUT),
            CommandOutputLine("+ RAM: $availRamMb MB free / $totalRamMb MB total", ConsoleOutputMode.STDOUT),
            CommandOutputLine(String.format(Locale.US, "+ Storage: %.1f GB free / %.1f GB total", freeStorageGb, totalStorageGb), ConsoleOutputMode.STDOUT),
            CommandOutputLine("+ Battery: ${if (pct >= 0) "$pct%" else "N/A"} | Uptime: ${hours}h ${mins}m", ConsoleOutputMode.STDOUT),
        )
    }
}

class VibeCommand : CommandHandler {
    override val name = "vibe"
    override val category = "Device"
    override val summary = "Multi-sensory AudioTrack chimes & haptic waveform presets (shiro|chill|hype|retro|heartbeat|cyber|list|<ms>)"
    override val usage = "vibe [shiro|chill|hype|retro|heartbeat|cyber|list|<ms>]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.firstOrNull()?.trim()
        if (arg.equals("list", ignoreCase = true)) {
            val lines = mutableListOf(
                CommandOutputLine("Available Vibe Presets:", ConsoleOutputMode.WARNING),
            )
            com.coderGtm.yantra.audio.VibeEngine.VibePreset.entries.forEach { preset ->
                lines.add(
                    CommandOutputLine(
                        "  ${preset.key.padEnd(11)} - ${preset.description}",
                        ConsoleOutputMode.STDOUT,
                    ),
                )
            }
            lines.add(CommandOutputLine("Usage: $usage", ConsoleOutputMode.SUGGESTION))
            return CommandOutcome(0, lines)
        }

        val durationMs = arg?.toLongOrNull()
        if (durationMs != null) {
            val res = com.coderGtm.yantra.audio.VibeEngine.playCustomDuration(ctx.context, durationMs)
            return CommandOutcome.success(res.outputLine)
        }

        val preset = com.coderGtm.yantra.audio.VibeEngine.VibePreset.resolve(arg)
            ?: return CommandOutcome.error("Unknown vibe '$arg'. Run 'vibe list' to see all presets.")
        val res = com.coderGtm.yantra.audio.VibeEngine.playPreset(ctx.context, preset)
        return CommandOutcome.success(res.outputLine)
    }
}

class CdCommand : CommandHandler {
    override val name = "cd"
    override val category = "Files"
    override val summary = "Change current working directory"
    override val usage = "cd <dir>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.joinToString(" ").trim().ifEmpty { "~" }
        val target = resolveDirectory(ctx, arg)
        if (!target.exists() || !target.isDirectory) {
            return CommandOutcome.error("Directory not found: ${target.path}")
        }
        if (!target.canRead()) {
            return CommandOutcome.error("Permission denied reading directory: ${target.path}")
        }
        ctx.host.setCurrentDir(target)
        return CommandOutcome.success(target.absolutePath)
    }

    companion object {
        fun resolveDirectory(ctx: CommandContext, rawPath: String): File {
            val current = ctx.host.getCurrentDir()
            val expanded = when {
                rawPath == "~" -> ctx.context.filesDir
                rawPath.startsWith("~/") -> File(ctx.context.filesDir, rawPath.removePrefix("~/"))
                rawPath == ".." -> current.parentFile ?: current
                rawPath.startsWith("/") -> File(rawPath)
                else -> File(current, rawPath)
            }
            return runCatching { expanded.canonicalFile }.getOrDefault(expanded)
        }
    }
}

class LsCommand : CommandHandler {
    override val name = "ls"
    override val category = "Files"
    override val summary = "List files and directories"
    override val usage = "ls [dir]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.joinToString(" ").trim()
        val dir = if (arg.isEmpty()) ctx.host.getCurrentDir() else CdCommand.resolveDirectory(ctx, arg)
        if (!dir.exists()) return CommandOutcome.error("Path does not exist: ${dir.path}")
        if (!dir.isDirectory) return CommandOutcome.info(dir.name)
        val children = dir.listFiles()?.sortedWith(
            compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) },
        ) ?: return CommandOutcome.warning("Permission denied listing: ${dir.absolutePath}")

        if (children.isEmpty()) {
            return CommandOutcome.info("(empty directory)")
        }
        val lines = mutableListOf(CommandOutputLine("Directory: ${dir.absolutePath}", ConsoleOutputMode.WARNING))
        children.forEach { file ->
            val label = if (file.isDirectory) "${file.name}/" else "${file.name} (${file.length()} B)"
            lines.add(CommandOutputLine("+ $label", ConsoleOutputMode.STDOUT))
        }
        return CommandOutcome(0, lines)
    }
}

class PwdCommand : CommandHandler {
    override val name = "pwd"
    override val category = "Files"
    override val summary = "Print current working directory"
    override val usage = "pwd"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome =
        CommandOutcome.info(ctx.host.getCurrentDir().absolutePath)
}

class OpenCommand : CommandHandler {
    override val name = "open"
    override val category = "Files"
    override val summary = "Open a file with the system viewer"
    override val usage = "open <file>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.joinToString(" ").trim()
        if (arg.isEmpty()) return CommandOutcome.error("Usage: $usage")
        val target = CdCommand.resolveDirectory(ctx, arg)
        if (!target.exists() || !target.isFile) {
            return CommandOutcome.error("File not found: ${target.path}")
        }
        if (isPrivateSandboxFile(ctx.context, target)) {
            return CommandOutcome.error("Security block: Refusing to export internal Shiro storage file (${target.name}).")
        }

        val uri: Uri = try {
            FileProvider.getUriForFile(
                ctx.context,
                "${ctx.context.packageName}.fileprovider",
                target,
            )
        } catch (_: IllegalArgumentException) {
            return CommandOutcome.error("Security block: Path '${target.name}' is outside allowed FileProvider scopes.")
        }

        val ext = target.extension.lowercase(Locale.ROOT)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            ctx.context.startActivity(intent)
            CommandOutcome.success("Opening ${target.name}...")
        } catch (_: Exception) {
            CommandOutcome.error("No app installed to open ${target.name}.")
        }
    }

    companion object {
        internal fun isPrivateSandboxFile(context: Context, file: File): Boolean {
            val canonicalPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            val dataDirPath = runCatching {
                context.applicationInfo?.dataDir?.let { File(it).canonicalPath }
            }.getOrNull() ?: return false
            if (!canonicalPath.startsWith(dataDirPath)) return false
            val protectedDirs = listOf("shared_prefs", "databases", "no_backup", "code_cache", "app_webview")
            val protectedFiles = listOf("pending_crash.json", "shiro_ai_keystore")
            return protectedDirs.any { dir ->
                canonicalPath.startsWith("$dataDirPath${File.separator}$dir")
            } || protectedFiles.any { name -> canonicalPath.contains(name) }
        }
    }
}
