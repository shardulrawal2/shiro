package com.coderGtm.yantra.commands

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.core.CoreCommands
import com.coderGtm.yantra.commands.core.WeatherService
import com.coderGtm.yantra.commands.ext.BatteryCommand
import com.coderGtm.yantra.commands.ext.BluetoothCommand
import com.coderGtm.yantra.commands.ext.BoredService
import com.coderGtm.yantra.commands.ext.ContactsRepository
import com.coderGtm.yantra.commands.ext.DictionaryService
import com.coderGtm.yantra.commands.ext.ExtendedCommands
import com.coderGtm.yantra.commands.ext.InternetCommand
import com.coderGtm.yantra.commands.ext.NotifyCommand
import com.coderGtm.yantra.commands.ext.QuoteService
import com.coderGtm.yantra.commands.ext.SearchCommand
import com.coderGtm.yantra.commands.ext.TimeCommand
import com.coderGtm.yantra.commands.ext.TranslateService
import com.coderGtm.yantra.commands.ext.UninstallCommand
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.wallpaper.WallpaperCropActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class ExtendedCommandsTest {

    private lateinit var context: Context
    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs
    private lateinit var appRepo: AppRepository
    private lateinit var aliasManager: AliasManager
    private lateinit var historyRepo: HistoryRepository
    private lateinit var dispatcher: CommandDispatcher
    private var fakeClockMs = 50_000L

    private val stubHost = object : CommandHostCallbacks {
        var cwd = File("/tmp")
        var refreshCount = 0
        override fun appendLine(text: String, mode: Int, isItalic: Boolean, isMarkdown: Boolean) = Unit
        override fun clearConsole() = Unit
        override fun refreshAppearance() { refreshCount++ }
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
        host = stubHost,
    )

    @Test
    fun `alias yts expands to youtube search and search intent carries anti-hijack flags`() = runBlocking {
        val c = ctx()
        val res = dispatcher.dispatch("alias yts = search -e=youtube", c)!!
        assertEquals(0, res.exitCode)

        val expanded = aliasManager.expand("yts kotlin coroutines")
        assertEquals("search -e=youtube kotlin coroutines", expanded)

        val ast = CommandParser.parse("yts kotlin coroutines", expanded)
        assertEquals("search", ast.primaryToken)
        assertEquals("youtube", ast.flagValue("e"))
        assertEquals(listOf("kotlin", "coroutines"), ast.positionalArgs)

        val template = db.searchEngineDao().findByKey("youtube")!!.urlTemplate
        val intent = SearchCommand().buildSearchIntent(c, template, "kotlin coroutines")
        assertEquals(
            "https://www.youtube.com/results?search_query=kotlin+coroutines",
            intent.dataString,
        )
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK) != 0)

        // Built-in clash rejected & unalias removes alias cleanly
        val clash = dispatcher.dispatch("alias clear = echo nope", c)!!
        assertEquals(1, clash.exitCode)
        assertTrue(clash.lines.first().text.contains("existing command name"))

        fakeClockMs += 500L
        val removed = dispatcher.dispatch("unalias yts", c)!!
        assertEquals(0, removed.exitCode)
        assertEquals("yts test", aliasManager.expand("yts test"))
    }

    @Test
    fun `battery bar formatting includes filled blocks and charging lightning bolt`() {
        assertEquals("[████████░░] 82% ⚡", BatteryCommand.formatBatteryBar(82, isCharging = true))
        assertEquals("[█████░░░░░] 45%", BatteryCommand.formatBatteryBar(45, isCharging = false))
        assertEquals("[██████████] 100% ⚡", BatteryCommand.formatBatteryBar(100, isCharging = true))
    }

    @Test
    fun `news command safely rejects malformed URLs without throwing`() = runBlocking {
        prefs.newsWebsite = "not a valid uri"
        val res1 = dispatcher.dispatch("news", ctx())!!
        assertEquals(1, res1.exitCode)

        fakeClockMs += 500L
        prefs.newsWebsite = "javascript:alert(1)"
        val res2 = dispatcher.dispatch("news", ctx())!!
        assertEquals(1, res2.exitCode)
    }

    @Test
    fun `theme and setclr update active theme and custom slots cleanly`() = runBlocking {
        val c = ctx()
        val themeRes = dispatcher.dispatch("theme dracula", c)!!
        assertEquals(0, themeRes.exitCode)
        assertEquals(7, prefs.theme)

        fakeClockMs += 500L
        val clrRes = dispatcher.dispatch("setclr 3 #12AB34", c)!!
        assertEquals(0, clrRes.exitCode)
        assertEquals(ThemeRegistry.CUSTOM_THEME_ID, prefs.theme)
        assertEquals("#12AB34", prefs.getCustomThemeSlots()!![3])
    }

    @Test
    fun `notify builds shiro_cli_notifications channel and notification`() {
        val notif = NotifyCommand().buildNotification(context, "Drink water")
        assertEquals(NotifyCommand.CHANNEL_ID, notif.channelId)
        assertNotNull(notif.contentIntent)
    }

    @Test
    fun `time command resolves world cities and notes CRUD works`() = runBlocking {
        assertNotNull(TimeCommand.resolveTimeZone("UTC"))
        assertEquals("Asia/Tokyo", TimeCommand.resolveTimeZone("tokyo")?.id)
        assertEquals("Asia/Kolkata", TimeCommand.resolveTimeZone("chennai")?.id)
        assertNull(TimeCommand.resolveTimeZone("atlantis_invalid_zone"))

        val c = ctx()
        val addRes = dispatcher.dispatch("notes add Architecture :: Keep it local-first", c)!!
        assertEquals(0, addRes.exitCode)

        val noteId = db.noteDao().getAll().first().id
        val viewRes = dispatcher.dispatch("notes view $noteId", c)!!
        assertTrue(viewRes.lines.any { it.text.contains("Keep it local-first") })

        val rmRes = dispatcher.dispatch("notes rm $noteId", c)!!
        assertEquals(0, rmRes.exitCode)
        assertTrue(db.noteDao().getAll().isEmpty())
    }

    @Test
    fun `device panel uninstall intents and wallpaper temp cleanup satisfy Android 15 hygiene`() {
        val panelQ = InternetCommand.buildConnectivityPanelIntent(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertEquals(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, panelQ.action)
        assertTrue((panelQ.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val panelP = InternetCommand.buildConnectivityPanelIntent(Build.VERSION_CODES.P)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, panelP.action)

        val btIntent = BluetoothCommand.buildBluetoothSettingsIntent()
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, btIntent.action)
        assertTrue((btIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val uninstallIntent = UninstallCommand.buildUninstallIntent("com.example.demo")
        assertEquals(Intent.ACTION_DELETE, uninstallIntent.action)
        assertEquals("package:com.example.demo", uninstallIntent.dataString)
        assertTrue((uninstallIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val tempDir = File(context.cacheDir, "wp_cleanup_test").apply { mkdirs() }
        val tempFile = File(tempDir, "shiro_wp_cropped.jpg").apply { writeText("temp") }
        WallpaperCropActivity.cleanupTempWallpaperFiles(tempDir)
        assertTrue(!tempFile.exists())
        tempDir.deleteRecursively()
    }
}
