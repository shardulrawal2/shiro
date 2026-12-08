package com.coderGtm.yantra.easter

import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.ParsedCommandAST
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

/**
 * Clean flagship Easter-egg and Arcade/Matrix/Zen command handlers.
 * Shiro companion & Matrix run live in-place over SCR-01 without dialogs.
 */
object EasterCommands {
    fun buildAll(): List<CommandHandler> = listOf(
        ShiroCommand("shiro"),
        ShiroCommand("woof"),
        PetCommand(),
        CottonballCommand("cottonball"),
        CottonballCommand("watagashi"),
        WalkCommand(),
        SudoCommand(),
        RmEasterEggCommand(),
        PlayCommand(),
        MatrixCommand(),
        ZenCommand(),
    )

    private val SHIRO_QUOTES = listOf(
        "Woof! Ready to fetch your apps!",
        "Arf! Tail wagging at 60 FPS!",
        "Yip! All systems sniffing clean!",
        "Bork! Did someone mention a biscuit?",
    )

    fun sudoRoast(commandArgs: String): String {
        val lower = commandArgs.lowercase(Locale.ROOT)
        return if (lower.contains("rm") || lower.contains("format") || lower.contains("dd")) {
            "Nice try. Shiro refuses to delete your phone. Have a biscuit instead. \uD83E\uDDB4"
        } else {
            "Permission denied even with sudo \u2014 Shiro is the only root pup around here. \uD83E\uDDB4"
        }
    }

    internal fun randomShiroQuote(index: Int = Random.nextInt(SHIRO_QUOTES.size)): String =
        SHIRO_QUOTES[index.coerceIn(0, SHIRO_QUOTES.lastIndex)]
}

class ShiroCommand(override val name: String) : CommandHandler {
    override val category = "Fun"
    override val summary = "Greet live animated Shiro in the top-left corner"
    override val usage = name

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val quote = EasterCommands.randomShiroQuote()
        withContext(Dispatchers.Main.immediate) {
            ctx.host.playShiroStage(mode = "woof", speechLine = quote)
        }
        return CommandOutcome.success("\uD83D\uDC3E Shiro: \"$quote\"")
    }
}

class PetCommand : CommandHandler {
    override val name = "pet"
    override val category = "Fun"
    override val summary = "Pet live Shiro and grow his happiness meter"
    override val usage = "pet"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val pets = ctx.prefs.incrementShiroPetCount()
        withContext(Dispatchers.Main.immediate) {
            ctx.host.playShiroStage(mode = "pet", petCount = pets)
        }
        return CommandOutcome.success("\u2665 Shiro happiness +1 (Pets: $pets)")
    }
}

class CottonballCommand(override val name: String) : CommandHandler {
    override val category = "Fun"
    override val summary = "Shiro morphs into a bouncing Cotton Candy ball across the screen"
    override val usage = name

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.playShiroStage(mode = "cottonball")
        }
        return CommandOutcome.success("\u2601\uFE0F WATAGASHI! Shiro rolled across the terminal!")
    }
}

class WalkCommand : CommandHandler {
    override val name = "walk"
    override val category = "Fun"
    override val summary = "Take live Shiro for a brisk walk across the terminal"
    override val usage = "walk"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.playShiroStage(mode = "walk")
        }
        return CommandOutcome.success("\uD83D\uDC3E Taking Shiro for a lively walk!")
    }
}

class SudoCommand : CommandHandler {
    override val name = "sudo"
    override val category = "Fun"
    override val summary = "Request root privileges from Shiro"
    override val usage = "sudo <command>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome =
        CommandOutcome.warning(EasterCommands.sudoRoast(ast.rawArgRemainder))
}

class RmEasterEggCommand : CommandHandler {
    override val name = "rm"
    override val category = "Fun"
    override val summary = "Harmless Easter egg guard for recursive delete gags"
    override val usage = "rm"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val raw = ast.rawArgRemainder.trim().lowercase(Locale.ROOT)
        return if (raw.contains("-rf") && raw.contains("/")) {
            CommandOutcome.warning("Nice try. Shiro refuses to delete your phone. Have a biscuit instead. \uD83E\uDDB4")
        } else {
            CommandOutcome.info("Use 'notes rm <id>' or 'todo rm <id>' to remove items.")
        }
    }
}

class PlayCommand : CommandHandler {
    override val name = "play"
    override val category = "Fun"
    override val summary = "Open Arcade Hub or launch Orbit, Flux, Snake, 2048, Wordle, or TTT"
    override val usage = "play [orbit | flux | snake | 2048 | wordle | ttt]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val arg = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT)?.trim()
        return when (arg) {
            null, "" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openArcadeHub() }
                CommandOutcome.info("Opening Shiro Arcade Hub...", isItalic = true)
            }
            "orbit" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openOrbitGame() }
                CommandOutcome.success("Launching Orbit Deflector (Best: ${ctx.prefs.orbitHighScore})...")
            }
            "flux" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openFluxGame() }
                CommandOutcome.success("Launching Flux Circuit (Solved: ${ctx.prefs.fluxSolvedCount})...")
            }
            "snake" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openSnakeGame() }
                CommandOutcome.success("Launching Snake (Best: ${ctx.prefs.snakeHighScore})...")
            }
            "2048" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.open2048Game() }
                CommandOutcome.success("Launching 2048 (Best: ${ctx.prefs.game2048BestScore})...")
            }
            "wordle" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openWordleGame() }
                CommandOutcome.success("Launching Wordle (Wins: ${ctx.prefs.wordleWins}, Streak: ${ctx.prefs.wordleStreak})...")
            }
            "ttt", "tictactoe" -> {
                withContext(Dispatchers.Main.immediate) { ctx.host.openTttGame() }
                CommandOutcome.success("Launching Tic-Tac-Toe...")
            }
            else -> CommandOutcome.error("Unknown game '$arg'. Usage: $usage")
        }
    }
}

class MatrixCommand : CommandHandler {
    override val name = "matrix"
    override val category = "Fun"
    override val summary = "Hijack live terminal with 3-stage Matrix cipher rain & synth audio"
    override val usage = "matrix"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) { ctx.host.startMatrixTakeover() }
        return CommandOutcome.info("Hijacking terminal stream...", isItalic = true)
    }
}

class ZenCommand : CommandHandler {
    override val name = "zen"
    override val category = "Fun"
    override val summary = "Launch Zen Deep Focus Studio (zen [minutes] [task...])"
    override val usage = "zen [minutes] [task...]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val args = ast.positionalArgs
        val firstNum = args.firstOrNull()?.toIntOrNull()
        val minutes = (firstNum ?: 25).coerceIn(1, 180)
        val task = if (firstNum != null) {
            args.drop(1).joinToString(" ").trim()
        } else {
            ast.rawArgRemainder.trim()
        }
        withContext(Dispatchers.Main.immediate) { ctx.host.openZenOverlay(minutes, task) }
        val taskSuffix = if (task.isNotEmpty()) " \u2022 Focus: $task" else ""
        return CommandOutcome.info("Entering Zen Studio (${minutes}m$taskSuffix)...", isItalic = true)
    }
}
