package com.coderGtm.yantra.easter

import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import kotlin.random.Random

/**
 * Pure Kotlin ASCII sprites, frames, moods, and harmless roasts for Shiro Easter eggs.
 */
object ShiroEasterEggs {

    val SHIRO_MOODS: List<String> = listOf(
        "Woof! Ready to fetch your favorite apps!",
        "Arf! Tail wagging at 60 FPS!",
        "*happy cottonball wiggle* Want to play Wordle or Snake?",
        "Yip! All systems sniffing clean!",
        "Bork! Did someone mention a biscuit?",
    )

    val SHIRO_ASCII_PORTRAIT: List<String> = listOf(
        "    / \\__",
        "   (    @\\___",
        "   /         O",
        "  /   (_____/",
        " /_____/   U",
    )

    val COTTONBALL_FRAMES: List<List<String>> = listOf(
        listOf(
            "  Frame 1/4: Shiro stretches...",
            "     / \\__",
            "    (   ^\\___   *poof?*",
            "    /_____/ U",
        ),
        listOf(
            "  Frame 2/4: Tucks ears in...",
            "     (  ^ᴥ^  )",
            "    /   ===   \\",
        ),
        listOf(
            "  Frame 3/4: Spinning fluff...",
            "     ( (  *  ) )",
            "      ~ ~ ~ ~ ~",
        ),
        listOf(
            "  Frame 4/4: ((( SHIRO COTTONBALL! )))",
            "        .-\"\"\"-.",
            "       /  ^ᴥ^  \\",
            "      |  SHIRO  |",
            "       \\  `~'  /",
            "        '-...-'",
        ),
    )

    val WALK_FRAMES: List<String> = listOf(
        "🐾  /\\_   --  \"Did you feed Shiro first?!\"",
        "    🐾 /\\_  --  \"Wait... I forgot my leash!\"",
        "        🐾 /\\_ --  *trots around terminal*",
        "            🐾 /\\___o  \"Good walk, boss!\"",
    )

    fun shiroGreeting(randomIndex: Int = Random.nextInt(SHIRO_MOODS.size)): List<CommandOutputLine> {
        val mood = SHIRO_MOODS[randomIndex.coerceIn(0, SHIRO_MOODS.lastIndex)]
        val out = mutableListOf<CommandOutputLine>()
        SHIRO_ASCII_PORTRAIT.forEach { out.add(CommandOutputLine(it, ConsoleOutputMode.PROMPT_ACCENT)) }
        out.add(CommandOutputLine("🐾 Shiro: \"$mood\"", ConsoleOutputMode.SUCCESS))
        out.add(
            CommandOutputLine(
                "Secret tip: try 'pet', 'cottonball', 'walk', 'woof', 'matrix', 'zen', or 'play wordle|snake|ttt|hack'.",
                ConsoleOutputMode.WARNING,
                isItalic = true,
            ),
        )
        return out
    }

    fun happinessMeter(petCount: Int): String {
        val heartsFilled = ((petCount - 1).coerceAtLeast(0) % 5) + 1
        val hearts = "♥".repeat(heartsFilled) + "♡".repeat(5 - heartsFilled)
        return "Shiro happiness: $hearts (Pets: $petCount)"
    }

    fun sudoRoast(commandArgs: String): String {
        val lower = commandArgs.lowercase()
        return if (lower.contains("rm") || lower.contains("format") || lower.contains("dd")) {
            "Nice try. Shiro refuses to delete your phone. Have a biscuit instead. 🦴"
        } else {
            "Permission denied even with sudo — Shiro is the only root pup around here. 🦴"
        }
    }
}
