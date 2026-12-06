package com.coderGtm.yantra.commands

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.core.CoreCommands
import com.coderGtm.yantra.commands.core.TimerCommand
import com.coderGtm.yantra.commands.core.WeatherService
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommandDispatcherTest {

    private lateinit var context: Context
    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs
    private lateinit var appRepo: AppRepository
    private lateinit var aliasManager: AliasManager
    private lateinit var historyRepo: HistoryRepository
    private lateinit var dispatcher: CommandDispatcher
    private var fakeClockMs = 10_000L

    private val stubHost = object : CommandHostCallbacks {
        var cwd = File("/tmp")
        override fun appendLine(text: String, mode: Int, isItalic: Boolean, isMarkdown: Boolean) = Unit
        override fun clearConsole() = Unit
        override fun refreshAppearance() = Unit
        override fun openThemeDesigner() = Unit
        override fun openFontPicker() = Unit
        override fun openSuggestionsManager() = Unit
        override fun openSettingsHub() = Unit
        override fun openWallpaperPicker(mode: String) = Unit
        override fun getCurrentDir(): File = cwd
        override fun setCurrentDir(dir: File) { cwd = dir }
        override fun requestScreenLock(): Boolean = false
        override fun getContactsCache(): List<String> = emptyList()
        override fun areContactsFetched(): Boolean = false
        override fun updateContactsCache(contacts: List<String>) = Unit
        override fun launchAppBlock(app: AppBlock): Boolean = true
        override fun executeNestedCommand(rawCommand: String) = Unit
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = YantraDatabase.createInMemory(context)
        prefs = YantraPrefs(context).apply { resetToDefaults() }
        appRepo = AppRepository(db.appDao(), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        aliasManager = AliasManager(db.aliasDao())
        historyRepo = HistoryRepository(db.commandHistoryDao())
        dispatcher = CommandDispatcher(prefs, historyRepo, aliasManager) { fakeClockMs }
        dispatcher.registerAll(CoreCommands.buildAll({ dispatcher }, WeatherService(db.apiCacheDao())))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun buildContext(): CommandContext = CommandContext(
        context = context,
        activityProvider = { null },
        prefs = prefs,
        database = db,
        appRepository = appRepo,
        packageIndexManager = PackageIndexManager(context, appRepo, prefs),
        aliasManager = aliasManager,
        host = stubHost,
    )

    @Test
    fun `parser preserves quoted whitespace and negative numeric tokens`() {
        val echoAst = CommandParser.parse("echo \"hello   shiro\"")
        assertEquals("echo", echoAst.primaryToken)
        assertEquals(listOf("hello   shiro"), echoAst.positionalArgs)

        val calcAst = CommandParser.parse("calc -5 + 3")
        assertEquals("calc", calcAst.primaryToken)
        assertTrue(calcAst.flags.isEmpty())
        assertEquals(listOf("-5", "+", "3"), calcAst.positionalArgs)
        assertEquals("-5 + 3", calcAst.rawArgRemainder)
    }

    @Test
    fun `alias clash with built-in command is rejected cleanly`() = runBlocking {
        val result = aliasManager.setAlias("clear", "echo hi", dispatcher.registeredCommandNames())
        assertTrue(result is AliasMutationResult.Error)
        assertEquals(
            "Alias name cannot be an existing command name.",
            (result as AliasMutationResult.Error).message,
        )
    }

    @Test
    fun `150ms duplicate submit guard suppresses rapid identical commands`() = runBlocking {
        val ctx = buildContext()
        val first = dispatcher.dispatch("echo ping", ctx)
        assertEquals("ping", first?.lines?.first()?.text)

        fakeClockMs += 50L
        val suppressed = dispatcher.dispatch("echo ping", ctx)
        assertNull(suppressed)

        fakeClockMs += 150L
        val allowed = dispatcher.dispatch("echo ping", ctx)
        assertEquals("ping", allowed?.lines?.first()?.text)
    }

    @Test
    fun `sleep mode queues incoming commands until wake`() = runBlocking {
        val ctx = buildContext()
        dispatcher.enterSleepMode()
        val queuedOutcome = dispatcher.dispatch("echo wake_up", ctx)
        assertTrue(queuedOutcome?.lines?.first()?.text?.contains("sleeping") == true)
        assertEquals(1, dispatcher.peekSleepQueueSize())

        val drained = dispatcher.exitSleepModeAndDrain()
        assertEquals(listOf("echo wake_up"), drained)
        assertEquals(0, dispatcher.peekSleepQueueSize())
    }

    @Test
    fun `list apps outputs categorized v11_1_0 headings and -p package names`() = runBlocking {
        appRepo.setAppsForTest(
            listOf(
                AppBlock(1L, "com.spotify.music", "Main", "Spotify", "spotify", "Audio", 0L, false, false, false, false, "", 0, 0L, false),
                AppBlock(2L, "com.chess", "Main", "Chess", "chess", "Games", 0L, false, false, false, false, "", 0, 0L, false),
            ),
            AppRepository.SORT_ALPHABETICAL,
        )

        val outcome = dispatcher.dispatch("list apps -p", buildContext())!!
        val text = outcome.lines.joinToString("\n") { it.text }
        assertTrue(text.contains(":: Games (1)"))
        assertTrue(text.contains(":: Audio (1)"))
        assertTrue(text.contains("Spotify (com.spotify.music)"))
        assertTrue(text.contains("Chess (com.chess)"))
    }

    @Test
    fun `todo lifecycle and timer duration parsing work end to end`() = runBlocking {
        val ctx = buildContext()
        val added = dispatcher.dispatch("todo add Test Shiro", ctx)!!
        assertEquals(0, added.exitCode)

        val listed = dispatcher.dispatch("todo ls", ctx)!!
        assertTrue(listed.lines.any { it.text.contains("Test Shiro") })

        val id = db.todoDao().getAll().first().id
        val done = dispatcher.dispatch("todo done $id", ctx)!!
        assertEquals(0, done.exitCode)

        val cleared = dispatcher.dispatch("todo clear", ctx)!!
        assertTrue(cleared.lines.first().text.contains("Cleared 1"))

        val timer = TimerCommand()
        assertEquals(300, timer.parseDurationSeconds("5m"))
        assertEquals(3600, timer.parseDurationSeconds("1h"))
        assertEquals(45, timer.parseDurationSeconds("45s"))
        assertNull(timer.parseDurationSeconds("0m"))
    }

    @Test
    fun `list commands outputs mobile friendly categorized headers and supports category filter`() = runBlocking {
        val ctx = buildContext()
        val full = dispatcher.dispatch("list commands", ctx)!!
        val joined = full.lines.joinToString("\n") { it.text }
        assertTrue(joined.contains("── APPS & FILES ──"))
        assertTrue(joined.contains("── SYSTEM & DEVICE ──"))
        assertTrue(joined.contains("── POWER & AUTOMATION ──"))
        assertTrue(joined.contains("Tip: Type 'help <cmd>' for flags & examples."))
        full.lines.filter { it.text.contains(" — ") }.forEach { line ->
            val summary = line.text.substringAfter(" — ")
            assertTrue("Summary too long (${summary.length}): ${line.text}", summary.length <= 45)
        }

        val filtered = dispatcher.dispatch("list commands web", ctx)!!
        val filteredText = filtered.lines.joinToString("\n") { it.text }
        assertTrue(filteredText.contains("── WEB & KNOWLEDGE ──"))
        assertTrue(!filteredText.contains("── APPS & FILES ──"))
    }
}
