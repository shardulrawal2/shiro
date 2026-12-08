package com.coderGtm.yantra.lua

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SandboxedLuaRunnerTest {

    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = YantraDatabase.createInMemory(context)
        prefs = YantraPrefs(context).apply { resetToDefaults() }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `sandbox strips luajava os io package debug and executes safe shiro calls`() {
        val executedCmds = mutableListOf<String>()
        val source = """
            assert(luajava == nil)
            assert(os == nil)
            assert(io == nil)
            assert(package == nil)
            assert(debug == nil)
            assert(dofile == nil)
            assert(loadfile == nil)
            assert(require == nil)
            assert(load == nil)
            assert(loadstring == nil)
            assert(collectgarbage == nil)
            shiro.print("hello from shiro")
            yantra.exec("echo nested_ok")
            yantra.exec("call +1555123456")
            yantra.exec("duress")
        """.trimIndent()

        val outcome = SandboxedLuaRunner.execute(source, "sandbox_check") { cmd ->
            executedCmds.add(cmd)
        }
        assertTrue(outcome.errorMessage.orEmpty(), outcome.success)
        assertEquals(listOf("hello from shiro"), outcome.outputLines)
        assertEquals(listOf("echo nested_ok"), executedCmds)
    }

    @Test
    fun `sandbox aborts infinite loop at instruction cap cleanly`() {
        val outcome = SandboxedLuaRunner.execute(
            sourceCode = "while true do end",
            scriptName = "infinite",
            maxInstructions = 5_000L,
        )
        assertFalse(outcome.success)
        assertTrue(outcome.errorMessage.orEmpty().contains("exceeded"))
    }

    @Test
    fun `init runner atomic guard executes cold-launch init strictly once`() = runBlocking {
        val now = 1_000L
        db.userScriptDao().upsert(
            UserScriptEntity(
                scriptName = InitRunner.INIT_SCRIPT_NAME,
                scriptType = InitRunner.TYPE_INIT,
                sourceCode = "shiro.print('boot_done')",
                createdAt = now,
                updatedAt = now,
            ),
        )
        val runner = InitRunner(db.userScriptDao(), prefs)
        val first = runner.runOnceOnColdLaunch {}
        assertNotNull(first)
        assertEquals(listOf("boot_done"), first!!.outputLines)
        assertTrue(runner.hasRunOnLaunch())

        val second = runner.runOnceOnColdLaunch {}
        assertNull(second)
    }
}
