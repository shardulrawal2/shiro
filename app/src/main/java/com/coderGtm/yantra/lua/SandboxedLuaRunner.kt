package com.coderGtm.yantra.lua

import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.DebugLib
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JsePlatform
import java.util.Collections

/**
 * Hardened Lua 5.2 sandbox built on LuaJ:
 * - Strips luajava, os, io, package, debug, dofile, loadfile
 * - Enforces an instruction budget via DebugLib.onInstruction to stop infinite loops
 * - Binds safe shiro/yantra bridge APIs (print, exec)
 */
object SandboxedLuaRunner {

    const val DEFAULT_MAX_INSTRUCTIONS = 250_000L
    const val DEFAULT_MAX_DURATION_MS = 2_000L

    data class LuaRunOutcome(
        val success: Boolean,
        val outputLines: List<String>,
        val errorMessage: String? = null,
    )

    fun execute(
        sourceCode: String,
        scriptName: String = "script",
        maxInstructions: Long = DEFAULT_MAX_INSTRUCTIONS,
        maxDurationMs: Long = DEFAULT_MAX_DURATION_MS,
        commandExecutor: (String) -> Unit = {},
    ): LuaRunOutcome {
        val output = Collections.synchronizedList(mutableListOf<String>())
        val globals = createSandboxedGlobals(
            output = output,
            maxInstructions = maxInstructions,
            maxDurationMs = maxDurationMs,
            commandExecutor = commandExecutor,
        )

        return try {
            val chunk = globals.load(sourceCode, scriptName)
            chunk.call()
            LuaRunOutcome(success = true, outputLines = output.toList())
        } catch (err: LuaError) {
            LuaRunOutcome(
                success = false,
                outputLines = output.toList(),
                errorMessage = err.message ?: "Lua execution failed.",
            )
        } catch (t: Throwable) {
            LuaRunOutcome(
                success = false,
                outputLines = output.toList(),
                errorMessage = t.message ?: "Unexpected Lua VM error.",
            )
        }
    }

    private fun createSandboxedGlobals(
        output: MutableList<String>,
        maxInstructions: Long,
        maxDurationMs: Long,
        commandExecutor: (String) -> Unit,
    ): Globals {
        val globals = JsePlatform.standardGlobals()
        val deadlineMs = System.currentTimeMillis() + maxDurationMs

        val guardDebugLib = object : DebugLib() {
            private var steps = 0L

            override fun onInstruction(pc: Int, v: Varargs?, top: Int) {
                steps++
                if (steps > maxInstructions) {
                    throw LuaError("Lua sandbox aborted: exceeded $maxInstructions instruction limit.")
                }
                if ((steps and 0x3FFL) == 0L && System.currentTimeMillis() > deadlineMs) {
                    throw LuaError("Lua sandbox aborted: execution timed out after ${maxDurationMs}ms.")
                }
                super.onInstruction(pc, v, top)
            }
        }
        globals.load(guardDebugLib)

        // Strip all host/OS/filesystem/reflection/dynamic-loader escape surfaces
        val blockedSymbols = listOf(
            "luajava", "os", "io", "package", "debug", "dofile", "loadfile",
            "require", "load", "loadstring", "collectgarbage", "module",
        )
        blockedSymbols.forEach { sym ->
            globals.set(sym, LuaValue.NIL)
        }

        val printFn = object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val line = (1..args.narg()).joinToString("\t") { idx ->
                    args.arg(idx).tojstring()
                }
                output.add(line)
                return LuaValue.NONE
            }
        }
        globals.set("print", printFn)

        val execFn = object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val cmd = arg.optjstring("").trim()
                if (cmd.isNotEmpty() && isAllowedScriptCommand(cmd)) {
                    commandExecutor(cmd)
                }
                return LuaValue.TRUE
            }
        }

        val bridge = LuaTable().apply {
            set("print", printFn)
            set("exec", execFn)
        }
        globals.set("shiro", bridge)
        globals.set("yantra", bridge)
        return globals
    }

    internal fun isAllowedScriptCommand(cmd: String): Boolean {
        val primary = cmd.trim().split(Regex("""\s+""")).firstOrNull()?.lowercase().orEmpty()
        return primary !in BLOCKED_PRIVILEGED_COMMANDS
    }

    private val BLOCKED_PRIVILEGED_COMMANDS = setOf(
        "call", "text", "email", "uninstall", "backup", "ai", "scripts", "init", "run",
        "duress", "secscan", "pwgen", "hash", "scrub", "shield", "::?~",
    )
}
