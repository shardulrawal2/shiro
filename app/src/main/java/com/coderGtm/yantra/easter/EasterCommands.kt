package com.coderGtm.yantra.easter

import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object EasterCommands {
    fun buildAll(miniGameSession: InlineMiniGameSession): List<CommandHandler> = listOf(
        ShiroCommand("shiro"),
        ShiroCommand("woof"),
        PetCommand(),
        CottonballCommand("cottonball"),
        CottonballCommand("watagashi"),
        WalkCommand(),
        SudoCommand(),
        RmEasterEggCommand(),
        PlayCommand(miniGameSession),
        MatrixCommand(),
        ZenCommand(),
    )
}

class ShiroCommand(override val name: String) : CommandHandler {
    override val category = "Fun"
    override val summary = "Greet Shiro the cotton-ball pup & find hidden secrets"
    override val usage = name

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome =
        CommandOutcome(0, ShiroEasterEggs.shiroGreeting())
}

class PetCommand : CommandHandler {
    override val name = "pet"
    override val category = "Fun"
    override val summary = "Pet Shiro and increase his happiness meter"
    override val usage = "pet"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val pets = ctx.prefs.incrementShiroPetCount()
        val meter = ShiroEasterEggs.happinessMeter(pets)
        return CommandOutcome.ok(
            CommandOutputLine("🐾 *tail wag wag!* 💕", ConsoleOutputMode.PROMPT_ACCENT),
            CommandOutputLine(meter, ConsoleOutputMode.SUCCESS),
        )
    }
}

class CottonballCommand(override val name: String) : CommandHandler {
    override val category = "Fun"
    override val summary = "Shiro rolls into a Shin-chan Cotton Candy ball"
    override val usage = name

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val lines = mutableListOf<CommandOutputLine>()
        ShiroEasterEggs.COTTONBALL_FRAMES.forEachIndexed { idx, frame ->
            val mode = if (idx == ShiroEasterEggs.COTTONBALL_FRAMES.lastIndex) {
                ConsoleOutputMode.PROMPT_ACCENT
            } else {
                ConsoleOutputMode.STDOUT
            }
            frame.forEach { lines.add(CommandOutputLine(it, mode)) }
        }
        lines.add(CommandOutputLine("Shiro rolled into his iconic Cotton Candy ball! ☁️", ConsoleOutputMode.SUCCESS))
        return CommandOutcome(0, lines)
    }
}

class WalkCommand : CommandHandler {
    override val name = "walk"
    override val category = "Fun"
    override val summary = "Take Shiro out for a quick terminal walk"
    override val usage = "walk"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val lines = mutableListOf<CommandOutputLine>()
        ShiroEasterEggs.WALK_FRAMES.forEachIndexed { i, frame ->
            val mode = if (i == ShiroEasterEggs.WALK_FRAMES.lastIndex) ConsoleOutputMode.SUCCESS else ConsoleOutputMode.STDOUT
            lines.add(CommandOutputLine(frame, mode))
        }
        return CommandOutcome(0, lines)
    }
}

class SudoCommand : CommandHandler {
    override val name = "sudo"
    override val category = "Fun"
    override val summary = "Request root privileges from Shiro"
    override val usage = "sudo <command>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome =
        CommandOutcome.warning(ShiroEasterEggs.sudoRoast(ast.rawArgRemainder))
}

class RmEasterEggCommand : CommandHandler {
    override val name = "rm"
    override val category = "Fun"
    override val summary = "Harmless Easter egg guard for recursive delete gags"
    override val usage = "rm"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val raw = ast.rawArgRemainder.trim().lowercase(Locale.ROOT)
        return if (raw.contains("-rf") && raw.contains("/")) {
            CommandOutcome.warning("Nice try. Shiro refuses to delete your phone. Have a biscuit instead. 🦴")
        } else {
            CommandOutcome.info("Use 'notes rm <id>' or 'todo rm <id>' to remove items.")
        }
    }
}

class PlayCommand(
    private val session: InlineMiniGameSession,
) : CommandHandler {
    override val name = "play"
    override val category = "Fun"
    override val summary = "Play built-in CLI games (snake | wordle | ttt | hack)"
    override val usage = "play <snake|wordle|ttt|hack>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        return when (ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT)) {
            "snake" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openSnakeGame() }
                CommandOutcome.success("Launching Shiro Snake (Best: ${ctx.prefs.snakeHighScore})...")
            }
            "wordle" -> session.startWordle()
            "ttt", "tictactoe" -> session.startTicTacToe()
            "hack" -> session.startHack()
            else -> CommandOutcome.error("Usage: $usage")
        }
    }
}

class MatrixCommand : CommandHandler {
    override val name = "matrix"
    override val category = "Fun"
    override val summary = "Launch full-screen Matrix digital rain mode"
    override val usage = "matrix"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) { ctx.host.openMatrixOverlay() }
        return CommandOutcome.info("Entering the Matrix... Tap screen or Back to exit.", isItalic = true)
    }
}

class ZenCommand : CommandHandler {
    override val name = "zen"
    override val category = "Fun"
    override val summary = "Launch calm Zen Pomodoro focus overlay (zen [minutes])"
    override val usage = "zen [minutes]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val minutes = ast.positionalArgs.firstOrNull()?.toIntOrNull()?.coerceIn(1, 180) ?: 25
        withContext(Dispatchers.Main.immediate) { ctx.host.openZenOverlay(minutes) }
        return CommandOutcome.info("Entering Zen Focus (${minutes}m)...", isItalic = true)
    }
}
