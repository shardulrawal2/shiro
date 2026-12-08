package com.coderGtm.yantra.secret

import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.theme.ThemeRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Registry of all hidden commands, including the master reveal sequence (`::?~`) and the tactical
 * cybersecurity toolkit (`secscan`, `pwgen`, `hash`, `shield`, `scrub`, `duress`).
 * CRITICAL STEALTH INVARIANT: These handlers are NEVER exposed in `list commands`, `help`,
 * `command_history`, [com.coderGtm.yantra.terminal.SuggestionEngine], or typo suggestions — they
 * execute ONLY when typed verbatim.
 */
object SecretCommandRegistry {
    const val REVEAL_SEQUENCE = "::?~"

    val SECRET_NAMES: Set<String> = setOf(
        REVEAL_SEQUENCE,
        "secscan",
        "pwgen",
        "hash",
        "shield",
        "scrub",
        "duress",
        "gravity",
        "blackhole",
        "overclock",
        "party",
        "nuke",
        "konami",
    )

    fun buildAll(): List<CommandHandler> = listOf(
        ShadowCatalogCommand(),
        SecurityScanCommand(),
        PasswordGenCommand(),
        CryptoHashCommand(),
        PrivacyShieldCommand(),
        TraceScrubberCommand(),
        DuressPanicCommand(),
        GravityCommand(),
        BlackHoleCommand(),
        OverclockCommand(),
        PartyCommand(),
        NukeCommand(),
        KonamiCommand(),
    )
}

private class GravityCommand : CommandHandler {
    override val name = "gravity"
    override val category = "Secret"
    override val summary = "Suspend gravity for visible terminal lines"
    override val usage = "gravity"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openGravityChaos()
        }
        return CommandOutcome.warning("Gravity disabled! Tilt your device or drag lines to toss.")
    }
}

private class BlackHoleCommand : CommandHandler {
    override val name = "blackhole"
    override val category = "Secret"
    override val summary = "Summon a console singularity"
    override val usage = "blackhole"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openBlackHoleOverlay()
        }
        return CommandOutcome.info("Event horizon opened...", isItalic = true)
    }
}

private class OverclockCommand : CommandHandler {
    override val name = "overclock"
    override val category = "Secret"
    override val summary = "Engage virtual turbo diagnostic deck"
    override val usage = "overclock"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openOverclockDeck()
        }
        return CommandOutcome.success("Opening Shiro Overclock Deck...")
    }
}

private class PartyCommand : CommandHandler {
    override val name = "party"
    override val category = "Secret"
    override val summary = "Launch confetti party mode"
    override val usage = "party"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openPartyMode()
        }
        return CommandOutcome.success("Let's party!")
    }
}

private class NukeCommand : CommandHandler {
    override val name = "nuke"
    override val category = "Secret"
    override val summary = "Initiate harmless 5-second nuke prank"
    override val usage = "nuke"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openNukePrank()
        }
        return CommandOutcome.warning("T-minus 5 seconds...")
    }
}

private class KonamiCommand : CommandHandler {
    override val name = "konami"
    override val category = "Secret"
    override val summary = "Toggle secret Golden Shiro theme"
    override val usage = "konami [off]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.firstOrNull()?.lowercase()?.trim()
        if (arg == "off" || (ctx.prefs.isKonamiActive && arg.isNullOrEmpty())) {
            if (!ctx.prefs.deactivateKonami()) {
                return CommandOutcome.info("Golden Shiro is not active.")
            }
            withContext(Dispatchers.Main.immediate) {
                ctx.host.refreshAppearance()
            }
            return CommandOutcome.success("Golden Shiro deactivated. Restored your previous theme.")
        }

        ctx.prefs.activateKonami(ThemeRegistry.SECRET_GOLDEN_SHIRO_ID)
        ShiroSoundEngine.playKonamiFanfare(false)
        withContext(Dispatchers.Main.immediate) {
            ctx.host.refreshAppearance()
            ctx.host.triggerKonamiCelebration()
        }
        return CommandOutcome.success(
            "\u265B GOLDEN SHIRO UNLOCKED! Type 'konami' again anytime to restore your previous theme.",
        )
    }
}
