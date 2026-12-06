package com.coderGtm.yantra.commands.pro

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.coderGtm.yantra.ai.AiClient
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.lua.InitRunner
import com.coderGtm.yantra.lua.SandboxedLuaRunner
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import com.coderGtm.yantra.ui.gupt.GuptActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object ProCommands {
    fun buildAll(
        aiClient: AiClient,
        initRunner: InitRunner,
    ): List<CommandHandler> = listOf(
        AiCommand(aiClient),
        GuptCommand(),
        TermuxCommand(),
        InitCommand(initRunner),
        ScriptsCommand(),
        RunScriptCommand(),
        SleepCommand(),
        BackupCommand(),
        PermissionsCommand(),
        TutorialCommand(),
    )
}

class AiCommand(
    private val aiClient: AiClient,
) : CommandHandler {
    override val name = "ai"
    override val category = "Power"
    override val summary = "Ask your configured BYOK AI model (ai config | ai <prompt>)"
    override val usage = "ai [config | <prompt>]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val rawPrompt = ast.rawArgRemainder.trim()
        if (rawPrompt.isEmpty() || rawPrompt.equals("config", ignoreCase = true) || ast.hasFlag("config")) {
            withContext(Dispatchers.Main.immediate) {
                ctx.host.openAiConfig()
            }
            return CommandOutcome.info("Opening BYOK AI Config (SCR-11)...", isItalic = true)
        }

        return when (
            val res = aiClient.ask(
                prompt = rawPrompt,
                providerId = ctx.prefs.aiProvider,
                modelOverride = ctx.prefs.aiModel,
                baseUrlOverride = ctx.prefs.aiBaseUrl,
            )
        ) {
            is AiClient.AiResult.Success -> CommandOutcome.ok(
                CommandOutputLine("[${res.provider.displayName} • ${res.model}]", ConsoleOutputMode.WARNING),
                CommandOutputLine(res.markdown, ConsoleOutputMode.STDOUT, isMarkdown = true),
            )

            is AiClient.AiResult.Error -> CommandOutcome.error(res.message)
        }
    }
}

class GuptCommand : CommandHandler {
    override val name = "gupt"
    override val category = "Power"
    override val summary = "Open G.U.P.T. privacy-hardened ephemeral browser"
    override val usage = "gupt [url|query]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val raw = ast.rawArgRemainder.trim()
        val resolved = if (raw.isEmpty()) GuptActivity.DEFAULT_HOME_URL else GuptActivity.resolveTargetUrl(raw)
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openGuptBrowser(resolved)
        }
        return CommandOutcome.success("Launching G.U.P.T. private session: $resolved")
    }
}

class TermuxCommand : CommandHandler {
    override val name = "termux"
    override val category = "Power"
    override val summary = "Execute a command in Termux via RUN_COMMAND IPC"
    override val usage = "termux <executable> [args...]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val executable = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        if (executable.isEmpty()) {
            return CommandOutcome.error("Usage: $usage")
        }
        if (!isTermuxInstalled(ctx.context)) {
            return CommandOutcome.error(
                "Termux (com.termux) is not installed. Install Termux and set allow-external-apps=true in ~/.termux/termux.properties.",
            )
        }

        val hasPerm = ContextCompat.checkSelfPermission(
            ctx.context,
            PERMISSION_RUN_COMMAND,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return CommandOutcome.warning(
                "Termux RUN_COMMAND permission not granted. Enable it in Settings > Permissions (or Android App Info).",
            )
        }

        val args = ast.positionalArgs.drop(1).toTypedArray()
        val intent = buildTermuxIntent(executable, args, ctx.prefs)
        return try {
            ctx.context.startService(intent)
            CommandOutcome.success(
                "Dispatched to Termux: ${intent.getStringExtra(EXTRA_COMMAND_PATH)} ${args.joinToString(" ")}".trim(),
            )
        } catch (e: Exception) {
            CommandOutcome.error(
                "Failed to reach Termux RunCommandService (${e.message ?: "security error"}). Ensure allow-external-apps=true.",
            )
        }
    }

    companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val TERMUX_SERVICE = "com.termux.app.RunCommandService"
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"

        fun isTermuxInstalled(context: Context): Boolean {
            return runCatching {
                context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
                true
            }.getOrDefault(false)
        }

        fun buildTermuxIntent(
            executableOrPath: String,
            args: Array<String>,
            prefs: YantraPrefs,
        ): Intent {
            val cleanExe = executableOrPath.trim()
            val fullPath = if (cleanExe.startsWith("/")) {
                cleanExe
            } else {
                val base = prefs.termuxCmdPath.trimEnd('/')
                "$base/$cleanExe"
            }
            return Intent(ACTION_RUN_COMMAND).apply {
                component = ComponentName(TERMUX_PACKAGE, TERMUX_SERVICE)
                putExtra(EXTRA_COMMAND_PATH, fullPath)
                putExtra(EXTRA_ARGUMENTS, args)
                putExtra(EXTRA_WORKDIR, prefs.termuxCmdWorkDir)
                putExtra(EXTRA_BACKGROUND, prefs.termuxCmdBackground)
                putExtra(EXTRA_SESSION_ACTION, prefs.termuxCmdSessionAction.toString())
            }
        }
    }
}

class InitCommand(
    private val initRunner: InitRunner,
) : CommandHandler {
    override val name = "init"
    override val category = "Power"
    override val summary = "Edit or run the cold-launch Lua init script (init [edit|run|on|off])"
    override val usage = "init [edit | run | on | off]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        return when (ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT)) {
            null, "run" -> {
                val outcome = initRunner.runInitScript { nested ->
                    ctx.host.executeNestedCommand(nested)
                }
                if (outcome == null) {
                    CommandOutcome.info("No 'init' script found yet. Create one with 'init edit'.")
                } else if (outcome.success) {
                    val out = mutableListOf(CommandOutputLine("Executed 'init' script:", ConsoleOutputMode.WARNING))
                    outcome.outputLines.forEach { out.add(CommandOutputLine(it, ConsoleOutputMode.STDOUT)) }
                    out.add(CommandOutputLine("Init completed.", ConsoleOutputMode.SUCCESS))
                    CommandOutcome(0, out)
                } else {
                    CommandOutcome.error("Init script error: ${outcome.errorMessage}")
                }
            }
            "edit" -> {
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.openScriptEditor(InitRunner.INIT_SCRIPT_NAME)
                }
                CommandOutcome.info("Opening Lua editor for 'init' script...", isItalic = true)
            }
            "on" -> {
                ctx.prefs.initScriptEnabled = true
                CommandOutcome.success("Cold-launch init script execution enabled.")
            }
            "off" -> {
                ctx.prefs.initScriptEnabled = false
                CommandOutcome.warning("Cold-launch init script execution disabled.")
            }
            else -> CommandOutcome.error("Usage: $usage")
        }
    }
}

class ScriptsCommand : CommandHandler {
    override val name = "scripts"
    override val category = "Power"
    override val summary = "List, create, edit, or delete sandboxed Lua scripts"
    override val usage = "scripts [ls | new <name> | edit [name] | rm <name>]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val dao = ctx.database.userScriptDao()
        val sub = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT) ?: "ls"
        val targetName = ast.positionalArgs.getOrNull(1)?.trim()?.replace(" ", "_").orEmpty()

        return when (sub) {
            "ls", "list" -> {
                val all = withContext(Dispatchers.IO) { dao.getAll() }
                if (all.isEmpty()) {
                    CommandOutcome.info("No Lua scripts saved. Create one: scripts new <name>")
                } else {
                    val lines = mutableListOf(CommandOutputLine("Lua Scripts (${all.size}):", ConsoleOutputMode.WARNING))
                    all.forEach { s ->
                        lines.add(CommandOutputLine("+ ${s.scriptName} [${s.scriptType}] (${s.sourceCode.length} chars)", ConsoleOutputMode.STDOUT))
                    }
                    CommandOutcome(0, lines)
                }
            }
            "new", "add", "edit" -> {
                val nameArg = targetName.ifEmpty { null }
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.openScriptEditor(nameArg)
                }
                CommandOutcome.info("Opening Lua Script Editor (SCR-10)...", isItalic = true)
            }
            "rm", "del" -> {
                if (targetName.isEmpty()) return CommandOutcome.error("Usage: scripts rm <name>")
                val deleted = withContext(Dispatchers.IO) { dao.deleteByName(targetName) }
                if (deleted > 0) {
                    CommandOutcome.success("Deleted script '$targetName'.")
                } else {
                    CommandOutcome.error("Script '$targetName' not found.")
                }
            }
            else -> {
                // Allow shorthand: scripts <name> -> opens editor for <name>
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.openScriptEditor(sub)
                }
                CommandOutcome.info("Opening Lua editor for '$sub'...", isItalic = true)
            }
        }
    }
}

class RunScriptCommand : CommandHandler {
    override val name = "run"
    override val category = "Power"
    override val summary = "Execute a saved sandboxed Lua script (run <name>)"
    override val usage = "run <scriptName>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val scriptName = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        if (scriptName.isEmpty()) return CommandOutcome.error("Usage: $usage")

        val dao = ctx.database.userScriptDao()
        val script: UserScriptEntity = withContext(Dispatchers.IO) {
            dao.getByName(scriptName)
        } ?: return CommandOutcome.error("Script '$scriptName' not found. Run 'scripts ls' or 'scripts new $scriptName'.")

        val outcome = withContext(Dispatchers.Default) {
            SandboxedLuaRunner.execute(
                sourceCode = script.sourceCode,
                scriptName = script.scriptName,
            ) { nested ->
                ctx.host.executeNestedCommand(nested)
            }
        }

        val lines = mutableListOf<CommandOutputLine>()
        outcome.outputLines.forEach { line ->
            lines.add(CommandOutputLine(line, ConsoleOutputMode.STDOUT))
        }
        return if (outcome.success) {
            if (lines.isEmpty()) {
                CommandOutcome.success("Script '${script.scriptName}' finished.")
            } else {
                CommandOutcome(0, lines)
            }
        } else {
            lines.add(CommandOutputLine(outcome.errorMessage ?: "Lua execution failed.", ConsoleOutputMode.ERROR))
            CommandOutcome(1, lines)
        }
    }
}

class SleepCommand : CommandHandler {
    override val name = "sleep"
    override val category = "Power"
    override val summary = "Enter Sleep Mode overlay and queue commands until awakened"
    override val usage = "sleep"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.enterSleepMode()
        }
        return CommandOutcome.warning("Entering Sleep Mode (SCR-14)...")
    }
}

class BackupCommand : CommandHandler {
    override val name = "backup"
    override val category = "Power"
    override val summary = "Export or restore encrypted .shirobak archive (SCR-13)"
    override val usage = "backup"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openBackupSheet()
        }
        return CommandOutcome.info("Opening Encrypted Backup (SCR-13)...", isItalic = true)
    }
}

class PermissionsCommand : CommandHandler {
    override val name = "permissions"
    override val category = "System"
    override val summary = "Open Shiro runtime permissions & Accessibility lock hub"
    override val usage = "permissions"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openPermissionsSheet()
        }
        return CommandOutcome.info("Opening Permissions & Screen Lock (SCR-12)...", isItalic = true)
    }
}

class TutorialCommand : CommandHandler {
    override val name = "tutorial"
    override val category = "Customize"
    override val summary = "Open Shiro onboarding setup & default home wizard"
    override val usage = "tutorial"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        withContext(Dispatchers.Main.immediate) {
            ctx.host.openOnboardingWizard()
        }
        return CommandOutcome.info("Opening Shiro Onboarding (SCR-02)...", isItalic = true)
    }
}
