package com.coderGtm.yantra.commands

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.ai.AiClient
import com.coderGtm.yantra.ai.InMemoryAiKeyStore
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.pro.ProCommands
import com.coderGtm.yantra.commands.pro.TermuxCommand
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.lua.InitRunner
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.ui.gupt.GuptActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProCommandsTest {

    private lateinit var context: Context
    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs
    private lateinit var appRepo: AppRepository
    private lateinit var aliasManager: AliasManager
    private lateinit var dispatcher: CommandDispatcher
    private var fakeClockMs = 100_000L

    private val openedEvents = mutableListOf<String>()

    private val host = object : CommandHostCallbacks {
        override fun appendLine(text: String, mode: Int, isItalic: Boolean, isMarkdown: Boolean) = Unit
        override fun clearConsole() = Unit
        override fun refreshAppearance() = Unit
        override fun openThemeDesigner() = Unit
        override fun openFontPicker() = Unit
        override fun openSuggestionsManager() = Unit
        override fun openSettingsHub() = Unit
        override fun openWallpaperPicker(mode: String) = Unit
        override fun getCurrentDir(): File = File("/tmp")
        override fun setCurrentDir(dir: File) = Unit
        override fun requestScreenLock(): Boolean = false
        override fun getContactsCache(): List<String> = emptyList()
        override fun areContactsFetched(): Boolean = false
        override fun updateContactsCache(contacts: List<String>) = Unit
        override fun launchAppBlock(app: AppBlock): Boolean = true
        override fun executeNestedCommand(rawCommand: String) {
            openedEvents.add("exec:$rawCommand")
        }

        override fun openAiConfig() {
            openedEvents.add("ai_config")
        }

        override fun openGuptBrowser(initialUrl: String?) {
            openedEvents.add("gupt:${initialUrl.orEmpty()}")
        }

        override fun openScriptEditor(scriptName: String?) {
            openedEvents.add("script_edit:${scriptName.orEmpty()}")
        }

        override fun enterSleepMode() {
            dispatcher.enterSleepMode()
            openedEvents.add("sleep")
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = YantraDatabase.createInMemory(context)
        prefs = YantraPrefs(context).apply { resetToDefaults() }
        appRepo = AppRepository(db.appDao(), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        aliasManager = AliasManager(db.aliasDao())
        dispatcher = CommandDispatcher(prefs, HistoryRepository(db.commandHistoryDao()), aliasManager) { fakeClockMs }
        val aiClient = AiClient(InMemoryAiKeyStore())
        val initRunner = InitRunner(db.userScriptDao(), prefs)
        dispatcher.registerAll(ProCommands.buildAll(aiClient, initRunner))
        openedEvents.clear()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun ctx(): CommandContext = CommandContext(
        context = context,
        activityProvider = { null },
        prefs = prefs,
        database = db,
        appRepository = appRepo,
        packageIndexManager = PackageIndexManager(context, appRepo, prefs),
        aliasManager = aliasManager,
        host = host,
    )

    @Test
    fun `gupt resolves safe URLs and blocks javascript file and data URIs`() {
        assertEquals(GuptActivity.DEFAULT_HOME_URL, GuptActivity.resolveTargetUrl("javascript:alert(1)"))
        assertEquals(GuptActivity.DEFAULT_HOME_URL, GuptActivity.resolveTargetUrl("file:///etc/passwd"))
        assertEquals("https://example.com", GuptActivity.resolveTargetUrl("example.com"))
        assertTrue(GuptActivity.resolveTargetUrl("kotlin coroutines").startsWith("https://duckduckgo.com/?q="))
        assertFalse(GuptActivity.isAllowedScheme("javascript:alert(1)"))
        assertTrue(GuptActivity.isAllowedScheme("https://duckduckgo.com/"))
    }

    @Test
    fun `termux intent targets com_termux RunCommandService with required extras`() {
        val intent = TermuxCommand.buildTermuxIntent("htop", arrayOf("-d", "10"), prefs)
        assertEquals(TermuxCommand.ACTION_RUN_COMMAND, intent.action)
        assertEquals(TermuxCommand.TERMUX_PACKAGE, intent.component?.packageName)
        assertEquals(TermuxCommand.TERMUX_SERVICE, intent.component?.className)
        assertEquals("/data/data/com.termux/files/usr/bin/htop", intent.getStringExtra(TermuxCommand.EXTRA_COMMAND_PATH))
        assertEquals(prefs.termuxCmdWorkDir, intent.getStringExtra(TermuxCommand.EXTRA_WORKDIR))
    }

    @Test
    fun `scripts run and sleep commands operate cleanly`() = runBlocking {
        val c = ctx()
        val now = 10_000L
        db.userScriptDao().upsert(
            UserScriptEntity("hello", "USER", "shiro.print('shiro_lua_ok')", now, now),
        )

        val lsRes = dispatcher.dispatch("scripts ls", c)!!
        assertTrue(lsRes.lines.any { it.text.contains("hello") })

        fakeClockMs += 500L
        val runRes = dispatcher.dispatch("run hello", c)!!
        assertEquals(0, runRes.exitCode)
        assertEquals("shiro_lua_ok", runRes.lines.first().text)

        fakeClockMs += 500L
        dispatcher.dispatch("sleep", c)
        assertTrue(dispatcher.isSleeping)
        assertTrue(openedEvents.contains("sleep"))

        fakeClockMs += 500L
        val queued = dispatcher.dispatch("run hello", c)!!
        assertTrue(queued.lines.first().text.contains("sleeping"))
        assertEquals(listOf("run hello"), dispatcher.exitSleepModeAndDrain())
    }
}
