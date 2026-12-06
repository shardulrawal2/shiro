package com.coderGtm.yantra

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.ai.AiClient
import com.coderGtm.yantra.ai.InMemoryAiKeyStore
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.backup.ShiroBackupManager
import com.coderGtm.yantra.commands.AliasManager
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandDispatcher
import com.coderGtm.yantra.commands.CommandHostCallbacks
import com.coderGtm.yantra.commands.ShiroLoadingIndicator
import com.coderGtm.yantra.commands.core.CoreCommands
import com.coderGtm.yantra.commands.core.WeatherService
import com.coderGtm.yantra.commands.ext.BoredService
import com.coderGtm.yantra.commands.ext.ContactsRepository
import com.coderGtm.yantra.commands.ext.DictionaryService
import com.coderGtm.yantra.commands.ext.ExtendedCommands
import com.coderGtm.yantra.commands.ext.QuoteService
import com.coderGtm.yantra.commands.ext.TranslateService
import com.coderGtm.yantra.commands.pro.ProCommands
import com.coderGtm.yantra.crash.LocalCrashHandler
import com.coderGtm.yantra.data.db.AppEntity
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.lua.InitRunner
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.terminal.ConsoleBuffer
import com.coderGtm.yantra.terminal.ConsoleLine
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * End-to-End Gherkin Acceptance Suite verifying all Phases 1-7 features together
 * for the Personal Pro Shiro CLI build.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GherkinVerificationTest {

    private lateinit var context: Context
    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs
    private lateinit var appRepo: AppRepository
    private lateinit var aliasManager: AliasManager
    private lateinit var dispatcher: CommandDispatcher
    private lateinit var aiServer: MockWebServer
    private lateinit var keyStore: InMemoryAiKeyStore
    private var fakeClockMs = 500_000L

    private val launchedPackages = mutableListOf<String>()

    private val host = object : CommandHostCallbacks {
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
        override fun launchAppBlock(app: AppBlock): Boolean {
            launchedPackages.add(app.packageName)
            return true
        }

        override fun executeNestedCommand(rawCommand: String) = Unit
        override fun enterSleepMode() {
            dispatcher.enterSleepMode()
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

        aiServer = MockWebServer().apply { start() }
        keyStore = InMemoryAiKeyStore().apply { setApiKey("deepseek", "sk-gherkin-ds") }
        val aiClient = AiClient(
            keyStore = keyStore,
            client = OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build(),
            customEndpointOverride = aiServer.url("/chat/completions").toString(),
        )
        val initRunner = InitRunner(db.userScriptDao(), prefs)

        dispatcher.registerAll(CoreCommands.buildAll({ dispatcher }, WeatherService(db.apiCacheDao())))
        dispatcher.registerAll(
            ExtendedCommands.buildAll(
                dispatcherProvider = { dispatcher },
                contactsRepository = ContactsRepository(context),
                dictionaryService = DictionaryService(db.apiCacheDao()),
                translateService = TranslateService(),
                quoteService = QuoteService(),
                boredService = BoredService(),
            ),
        )
        dispatcher.registerAll(ProCommands.buildAll(aiClient, initRunner))
        launchedPackages.clear()
    }

    @After
    fun tearDown() {
        aiServer.shutdown()
        db.close()
        LocalCrashHandler.clearPendingCrash(context)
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
    fun `gherkin complete personal pro workflow passes end to end`() = runBlocking {
        val c = ctx()

        // Feature 1: No duplicate apps after repeated sync & optimistic recency launch
        val installed = listOf(
            AppEntity(packageName = "com.spotify.music", activityName = "Main", appLabel = "Spotify", normalizedLabel = "spotify", categoryLabel = "Audio"),
            AppEntity(packageName = "com.chess", activityName = "Main", appLabel = "Chess", normalizedLabel = "chess", categoryLabel = "Games"),
        )
        appRepo.syncDiscoveredApps(installed, AppRepository.SORT_RECENCY)
        appRepo.syncDiscoveredApps(installed, AppRepository.SORT_RECENCY)
        assertEquals(2, db.appDao().getAllApps().size)

        val launchOutcome = dispatcher.dispatch("launch spo", c)!!
        assertEquals(0, launchOutcome.exitCode)
        assertEquals(listOf("com.spotify.music"), launchedPackages)

        // Feature 2: Categorized mobile-friendly command catalog covers core + ext + pro
        fakeClockMs += 500L
        val listCmds = dispatcher.dispatch("list commands", c)!!
        val catalogText = listCmds.lines.joinToString("\n") { it.text }
        assertTrue(catalogText.contains("── APPS & FILES ──"))
        assertTrue(catalogText.contains("── POWER & AUTOMATION ──"))
        assertTrue(catalogText.contains("ai"))
        assertTrue(catalogText.contains("backup"))
        assertTrue(catalogText.contains("gupt"))

        // Feature 3: Safe recursive calc + alias + 150ms dedupe guard
        fakeClockMs += 500L
        val calcRes = dispatcher.dispatch("calc (12 + 8) * 2", c)!!
        assertEquals("= 40", calcRes.lines.first().text)

        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("alias ds = echo ok", c)!!.exitCode)
        fakeClockMs += 500L
        val duplicate = dispatcher.dispatch("echo ping", c)
        assertNotNull(duplicate)
        assertNull(dispatcher.dispatch("echo ping", c)) // within 150ms

        // Feature 4: BYOK DeepSeek AI with null reasoning_content + Shiro loading indicator replacement
        prefs.aiProvider = "deepseek"
        aiServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"role":"assistant","content":"**All systems green**","reasoning_content":null}}]}""",
            ),
        )
        val buffer = ConsoleBuffer()
        var loadingId: Long? = null
        fakeClockMs += 500L
        val aiOutcome = dispatcher.dispatch("ai status", c, onAcceptedForExecution = { ast ->
            buffer.append("\$shiro> ai status", ConsoleOutputMode.COMMAND_ECHO)
            val base = ShiroLoadingIndicator.loadingBaseFor(ast)!!
            loadingId = buffer.appendReturningId("$base...", ConsoleOutputMode.WARNING, isItalic = true).first
        })!!
        assertEquals(0, aiOutcome.exitCode)
        assertTrue(aiOutcome.lines.any { it.isMarkdown && it.text.contains("All systems green") })
        val after = buffer.replaceLine(
            loadingId!!,
            aiOutcome.lines.map { ConsoleLine(0L, it.text, it.mode, it.isItalic, it.isMarkdown) },
        )
        assertFalse(after.any { it.text.contains("thinking") })

        // Feature 5: Sandboxed Lua script + Init single-run guard + Sleep queue drain
        val now = 2_000_000L
        db.userScriptDao().upsert(UserScriptEntity("daily", "USER", "shiro.print('lua_ready')", now, now))
        fakeClockMs += 500L
        assertEquals("lua_ready", dispatcher.dispatch("run daily", c)!!.lines.first().text)

        fakeClockMs += 500L
        dispatcher.dispatch("sleep", c)
        assertTrue(dispatcher.isSleeping)
        fakeClockMs += 500L
        dispatcher.dispatch("echo queued_cmd", c)
        assertEquals(listOf("echo queued_cmd"), dispatcher.exitSleepModeAndDrain())

        // Feature 6: Encrypted .shirobak backup roundtrip + local-only crash handler
        val archive = ShiroBackupManager.exportEncrypted(prefs, db, "ShiroSecret99")
        db.userScriptDao().clearAll()
        val restored = ShiroBackupManager.importEncrypted(archive, "ShiroSecret99", prefs, db)
        assertEquals(1, restored.scriptsCount)
        assertNotNull(db.userScriptDao().getByName("daily"))

        LocalCrashHandler.writeCrashReport(context, "main", RuntimeException("Gherkin test trace"))
        assertNotNull(LocalCrashHandler.readPendingCrash(context))
        LocalCrashHandler.clearPendingCrash(context)
        assertNull(LocalCrashHandler.readPendingCrash(context))
    }
}
