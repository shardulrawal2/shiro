package com.coderGtm.yantra.lua

import com.coderGtm.yantra.data.db.UserScriptDao
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Guarantees cold-launch `init` script execution runs strictly once per process lifecycle.
 */
class InitRunner(
    private val userScriptDao: UserScriptDao,
    private val prefs: YantraPrefs,
) {
    private val hasExecutedOnColdLaunch = AtomicBoolean(false)

    fun hasRunOnLaunch(): Boolean = hasExecutedOnColdLaunch.get()

    suspend fun runOnceOnColdLaunch(
        commandExecutor: (String) -> Unit,
    ): SandboxedLuaRunner.LuaRunOutcome? {
        if (!prefs.initScriptEnabled) return null
        if (!hasExecutedOnColdLaunch.compareAndSet(false, true)) return null
        return runInitScript(commandExecutor)
    }

    suspend fun runInitScript(
        commandExecutor: (String) -> Unit,
    ): SandboxedLuaRunner.LuaRunOutcome? {
        val script = withContext(Dispatchers.IO) {
            userScriptDao.getByName(INIT_SCRIPT_NAME)
                ?: userScriptDao.getByType(TYPE_INIT).firstOrNull()
        } ?: return null

        return withContext(Dispatchers.Default) {
            SandboxedLuaRunner.execute(
                sourceCode = script.sourceCode,
                scriptName = script.scriptName,
                commandExecutor = commandExecutor,
            )
        }
    }

    companion object {
        const val INIT_SCRIPT_NAME = "init"
        const val TYPE_INIT = "INIT"
        const val TYPE_USER = "USER"
    }
}
