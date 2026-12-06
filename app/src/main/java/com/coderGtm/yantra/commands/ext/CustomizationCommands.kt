package com.coderGtm.yantra.commands.ext

import android.content.Intent
import com.coderGtm.yantra.commands.AliasMutationResult
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandDispatcher
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.data.db.CustomThemeEntity
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.wallpaper.WallpaperCropActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class AliasCommand(
    private val dispatcherProvider: () -> CommandDispatcher,
) : CommandHandler {
    override val name = "alias"
    override val category = "Customization"
    override val summary = "Create a command alias (alias <key> = <command>)"
    override val usage = "alias <name> = <command>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val raw = ast.rawArgRemainder.trim()
        if (raw.isEmpty()) {
            val all = ctx.aliasManager.getAllCached()
            if (all.isEmpty()) {
                return CommandOutcome.info("No aliases saved. Usage: $usage")
            }
            val lines = mutableListOf(CommandOutputLine("Aliases (${all.size}):", ConsoleOutputMode.WARNING))
            all.forEach { lines.add(CommandOutputLine("+ ${it.aliasName} = ${it.commandExpansion}", ConsoleOutputMode.STDOUT)) }
            return CommandOutcome(0, lines)
        }

        val eqIdx = raw.indexOf('=')
        val (aliasName, expansion) = if (eqIdx >= 0) {
            raw.substring(0, eqIdx).trim() to raw.substring(eqIdx + 1).trim()
        } else {
            val parts = raw.split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) {
                return CommandOutcome.error("Usage: $usage")
            }
            parts[0].trim() to parts[1].trim()
        }

        return when (
            val res = ctx.aliasManager.setAlias(
                rawName = aliasName,
                rawExpansion = expansion,
                builtInCommands = dispatcherProvider().registeredCommandNames(),
            )
        ) {
            is AliasMutationResult.Success ->
                CommandOutcome.success("Alias saved: ${res.alias.aliasName} = ${res.alias.commandExpansion}")
            is AliasMutationResult.Error ->
                CommandOutcome.error(res.message)
        }
    }
}

class UnaliasCommand : CommandHandler {
    override val name = "unalias"
    override val category = "Customization"
    override val summary = "Remove a custom command alias"
    override val usage = "unalias <name>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val target = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        if (target.isEmpty()) return CommandOutcome.error("Usage: $usage")
        return if (ctx.aliasManager.removeAlias(target)) {
            CommandOutcome.success("Removed alias '$target'.")
        } else {
            CommandOutcome.error("Alias '$target' not found.")
        }
    }
}

class ThemeCommand : CommandHandler {
    override val name = "theme"
    override val category = "Customization"
    override val summary = "Switch active theme ([name|id|-1 for custom designer])"
    override val usage = "theme [name|id|-1]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.joinToString(" ").trim()
        if (arg.isEmpty()) {
            val active = ThemeRegistry.resolveActivePalette(ctx.prefs)
            val lines = mutableListOf(
                CommandOutputLine("Active Theme: [${active.palette.id}] ${active.palette.name}", ConsoleOutputMode.WARNING),
            )
            ThemeRegistry.PRESETS.forEach { p ->
                val mark = if (p.id == active.palette.id) " [active]" else ""
                lines.add(CommandOutputLine("+ [${p.id}] ${p.name}$mark", ConsoleOutputMode.STDOUT))
            }
            lines.add(CommandOutputLine("Run 'theme <name>' or 'theme -1' to customize.", ConsoleOutputMode.SUCCESS))
            return CommandOutcome(0, lines)
        }

        if (arg == "-1" || arg.equals("custom", ignoreCase = true)) {
            withContext(Dispatchers.Main.immediate) { ctx.host.openThemeDesigner() }
            return CommandOutcome.info("Opening Custom Theme Designer...", isItalic = true)
        }

        val idMatch = arg.toIntOrNull()?.let { ThemeRegistry.findById(it) }
        val matched = idMatch ?: ThemeRegistry.findByName(arg)
            ?: return CommandOutcome.error("Theme '$arg' not found. Run 'list themes' to view options.")

        ctx.prefs.theme = matched.id
        withContext(Dispatchers.Main.immediate) { ctx.host.refreshAppearance() }
        return CommandOutcome.success("Applied theme: ${matched.name}")
    }
}

class SetClrCommand : CommandHandler {
    override val name = "setclr"
    override val category = "Customization"
    override val summary = "Set individual theme color slot 0..7 to a hex color"
    override val usage = "setclr <slot 0-7> <#hex>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val slot = ast.positionalArgs.getOrNull(0)?.toIntOrNull()
        val rawHex = ast.positionalArgs.getOrNull(1)
        if (slot == null || slot !in 0 until ThemeRegistry.SLOT_COUNT || rawHex.isNullOrBlank()) {
            return CommandOutcome.error("Usage: $usage")
        }

        val normalizedHex = ThemeRegistry.normalizeHexColor(rawHex)
            ?: return CommandOutcome.error("Invalid hex color '$rawHex'. Use #RRGGBB or #AARRGGBB.")

        val active = ThemeRegistry.resolveActivePalette(ctx.prefs)
        val updatedSlots = active.palette.slots.toMutableList()
        updatedSlots[slot] = normalizedHex

        ctx.prefs.setCustomThemeSlots(updatedSlots)
        ctx.prefs.theme = ThemeRegistry.CUSTOM_THEME_ID

        withContext(Dispatchers.IO) {
            ctx.database.customThemeDao().upsert(
                CustomThemeEntity(
                    name = "Custom",
                    bgHex = updatedSlots[0],
                    cmdHex = updatedSlots[1],
                    suggestionsHex = updatedSlots[2],
                    inputAccentHex = updatedSlots[3],
                    stdoutHex = updatedSlots[4],
                    errorHex = updatedSlots[5],
                    successHex = updatedSlots[6],
                    warningHex = updatedSlots[7],
                    isActive = true,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        withContext(Dispatchers.Main.immediate) { ctx.host.refreshAppearance() }
        return CommandOutcome.success("Updated slot [$slot] (${ThemeRegistry.SLOT_LABELS[slot]}) -> $normalizedHex")
    }
}

class BgCommand : CommandHandler {
    override val name = "bg"
    override val category = "Customization"
    override val summary = "Configure home wallpaper (pick | random | system | reset)"
    override val usage = "bg [pick|random|system|reset]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val mode = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT) ?: "pick"
        if (mode !in setOf("pick", "random", "system", "reset")) {
            return CommandOutcome.error("Usage: $usage")
        }
        if (mode == "system") {
            ctx.prefs.useSystemWallpaper = true
            ctx.prefs.defaultWallpaper = false
            withContext(Dispatchers.Main.immediate) { ctx.host.refreshAppearance() }
            return CommandOutcome.success("Enabled OS system wallpaper overlay.")
        }
        if (mode == "reset") {
            ctx.prefs.useSystemWallpaper = false
            ctx.prefs.defaultWallpaper = true
            withContext(Dispatchers.Main.immediate) { ctx.host.refreshAppearance() }
            return CommandOutcome.success("Restored solid Shiro theme canvas.")
        }
        withContext(Dispatchers.Main.immediate) {
            ctx.context.startActivity(WallpaperCropActivity.createIntent(ctx.context, mode))
        }
        return CommandOutcome.info("Opening Wallpaper Manager ($mode)...", isItalic = true)
    }
}
