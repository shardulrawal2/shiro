package com.coderGtm.yantra.commands

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import java.io.File

data class ParsedCommandAST(
    val rawInput: String,
    val expandedInput: String,
    val primaryToken: String,
    val flags: Map<String, String>,
    val positionalArgs: List<String>,
    val rawArgRemainder: String,
) {
    fun hasFlag(name: String): Boolean = flags.containsKey(name.lowercase())
    fun flagValue(name: String): String? = flags[name.lowercase()]
}

data class CommandOutputLine(
    val text: String,
    val mode: Int = ConsoleOutputMode.STDOUT,
    val isItalic: Boolean = false,
    val isMarkdown: Boolean = false,
)

data class CommandOutcome(
    val exitCode: Int = 0,
    val lines: List<CommandOutputLine> = emptyList(),
    val clearConsole: Boolean = false,
) {
    companion object {
        fun ok(vararg lines: CommandOutputLine) = CommandOutcome(0, lines.toList())
        fun info(text: String, isItalic: Boolean = false) =
            CommandOutcome(0, listOf(CommandOutputLine(text, ConsoleOutputMode.STDOUT, isItalic = isItalic)))
        fun success(text: String) =
            CommandOutcome(0, listOf(CommandOutputLine(text, ConsoleOutputMode.SUCCESS)))
        fun warning(text: String) =
            CommandOutcome(0, listOf(CommandOutputLine(text, ConsoleOutputMode.WARNING)))
        fun error(text: String) =
            CommandOutcome(1, listOf(CommandOutputLine(text, ConsoleOutputMode.ERROR)))
        fun cleared() = CommandOutcome(0, emptyList(), clearConsole = true)
    }
}

data class ContactChoice(
    val displayName: String,
    val phoneNumber: String,
    val phoneLabel: String = "Mobile",
)

interface CommandHostCallbacks {
    fun appendLine(text: String, mode: Int = ConsoleOutputMode.STDOUT, isItalic: Boolean = false, isMarkdown: Boolean = false)
    fun clearConsole()
    fun refreshAppearance()
    fun openThemeDesigner()
    fun openThemeBrowser() = openThemeDesigner()
    fun openFontPicker()
    fun openSuggestionsManager()
    fun openSettingsHub()
    fun openWallpaperPicker(mode: String)
    fun getCurrentDir(): File
    fun setCurrentDir(dir: File)
    fun requestScreenLock(): Boolean
    fun getContactsCache(): List<String>
    fun areContactsFetched(): Boolean
    fun updateContactsCache(contacts: List<String>)
    fun launchAppBlock(app: AppBlock): Boolean
    fun executeNestedCommand(rawCommand: String)
    fun openAiConfig() = Unit
    fun openGuptBrowser(initialUrl: String? = null) = Unit
    fun openScriptEditor(scriptName: String? = null) = Unit
    fun enterSleepMode() = Unit
    fun openPermissionsSheet() = Unit
    fun openBackupSheet() = Unit
    fun openOnboardingWizard() = Unit
    fun showAppDisambiguation(actionName: String, matches: List<AppBlock>, onSelected: (AppBlock) -> Unit) = Unit
    fun showContactDisambiguation(
        actionName: String,
        matches: List<ContactChoice>,
        onSelected: (ContactChoice) -> Unit,
        onCancelled: () -> Unit,
    ) = Unit
    fun showTypoSuggestionChips(suggestions: List<String>, trailingArgs: String) = Unit
    fun playShiroStage(mode: String, petCount: Int = 0, speechLine: String = "") = Unit
    fun openTodoManager() = Unit
    fun openArcadeHub() = Unit
    fun openSnakeGame() = Unit
    fun open2048Game() = Unit
    fun openWordleGame() = Unit
    fun openTttGame() = Unit
    fun openOrbitGame() = Unit
    fun openFluxGame() = Unit
    fun startMatrixTakeover() = Unit
    fun performDuressWipe() = Unit
    fun openZenOverlay(minutes: Int, taskName: String = "") = Unit
    fun openGravityChaos() = Unit
    fun openBlackHoleOverlay() = Unit
    fun openOverclockDeck() = Unit
    fun openPartyMode() = Unit
    fun openNukePrank() = Unit
    fun triggerKonamiCelebration() = Unit
    fun getConsoleLinesSnapshot(): List<String> = emptyList()
}

class CommandContext(
    val context: Context,
    val activityProvider: () -> FragmentActivity?,
    val prefs: YantraPrefs,
    val database: YantraDatabase,
    val appRepository: AppRepository,
    val packageIndexManager: PackageIndexManager,
    val aliasManager: AliasManager,
    val host: CommandHostCallbacks,
)

interface CommandHandler {
    val name: String
    val category: String
    val summary: String
    val usage: String
    suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome
}
