package com.coderGtm.yantra

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.AliasManager
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandDispatcher
import com.coderGtm.yantra.commands.CommandHostCallbacks
import com.coderGtm.yantra.commands.CommandTypoMatcher
import com.coderGtm.yantra.commands.ContactChoice
import com.coderGtm.yantra.commands.core.AppQueryResolution
import com.coderGtm.yantra.commands.core.CoreCommands
import com.coderGtm.yantra.commands.core.LaunchCommand
import com.coderGtm.yantra.commands.core.WeatherService
import com.coderGtm.yantra.commands.ext.CallCommand
import com.coderGtm.yantra.commands.ext.ContactRecord
import com.coderGtm.yantra.commands.ext.ContactsRepository
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.easter.EasterCommands
import com.coderGtm.yantra.easter.InlineMiniGameSession
import com.coderGtm.yantra.easter.ShiroEasterEggs
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.terminal.ConsoleBuffer
import com.coderGtm.yantra.terminal.ConsoleLineType
import com.coderGtm.yantra.terminal.SuggestionEngine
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase9UxAndEasterTest {

    private lateinit var context: Context
    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs
    private lateinit var appRepo: AppRepository
    private lateinit var aliasManager: AliasManager
    private lateinit var contactsRepo: ContactsRepository
    private lateinit var miniGameSession: InlineMiniGameSession
    private lateinit var dispatcher: CommandDispatcher
    private var fakeClockMs = 900_000L

    private var lastTypoSuggestions: List<String> = emptyList()
    private var lastDisambiguatedContacts: List<ContactChoice> = emptyList()
    private var lastDisambiguatedApps: List<AppBlock> = emptyList()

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
        override fun executeNestedCommand(rawCommand: String) = Unit
        override fun showAppDisambiguation(
            actionName: String,
            matches: List<AppBlock>,
            onSelected: (AppBlock) -> Unit,
        ) {
            lastDisambiguatedApps = matches
        }

        override fun showContactDisambiguation(
            actionName: String,
            matches: List<ContactChoice>,
            onSelected: (ContactChoice) -> Unit,
            onCancelled: () -> Unit,
        ) {
            lastDisambiguatedContacts = matches
        }

        override fun showTypoSuggestionChips(suggestions: List<String>, trailingArgs: String) {
            lastTypoSuggestions = suggestions
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = YantraDatabase.createInMemory(context)
        prefs = YantraPrefs(context).apply { resetToDefaults() }
        appRepo = AppRepository(db.appDao(), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        aliasManager = AliasManager(db.aliasDao())
        contactsRepo = ContactsRepository(context)
        miniGameSession = InlineMiniGameSession()
        dispatcher = CommandDispatcher(prefs, HistoryRepository(db.commandHistoryDao()), aliasManager) { fakeClockMs }.apply {
            miniGameSession = this@Phase9UxAndEasterTest.miniGameSession
        }
        dispatcher.registerAll(CoreCommands.buildAll({ dispatcher }, WeatherService(db.apiCacheDao())))
        dispatcher.register(CallCommand(contactsRepo))
        dispatcher.registerAll(EasterCommands.buildAll(miniGameSession))
        lastTypoSuggestions = emptyList()
        lastDisambiguatedContacts = emptyList()
        lastDisambiguatedApps = emptyList()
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
    fun `typo matcher suggests launch and weather and unknown dispatch sets typo chips`() = runBlocking {
        assertTrue(CommandTypoMatcher.suggestCommands("launhc", SuggestionEngine.KNOWN_COMMANDS).contains("launch"))
        assertTrue(CommandTypoMatcher.suggestCommands("weathr", SuggestionEngine.KNOWN_COMMANDS).contains("weather"))
        assertTrue(CommandTypoMatcher.suggestCommands("cal", SuggestionEngine.KNOWN_COMMANDS).contains("calc"))

        val outcome = dispatcher.dispatch("launhc chrome", ctx())!!
        assertEquals(1, outcome.exitCode)
        assertTrue(outcome.lines[0].text.contains("Unknown command: 'launhc'"))
        assertTrue(outcome.lines[1].text.contains("Maybe you meant:"))
        assertTrue(outcome.lines[1].text.contains("launch"))
        assertTrue(lastTypoSuggestions.contains("launch"))
    }

    @Test
    fun `safe call auto-dials unique match and never auto-dials ambiguous match`() = runBlocking {
        val c = ctx()
        contactsRepo.setContactsForTest(
            listOf(
                ContactRecord("1", "Alice Smith", "alice smith", "+15550001", "Mobile"),
                ContactRecord("2", "Aaron Lee", "aaron lee", "+15550002", "Work"),
                ContactRecord("3", "Bob Zero", "bob zero", "+15550003", "Mobile"),
            ),
        )

        val shadowApp = shadowOf(context.applicationContext as android.app.Application)
        // Drain any prior started activities
        while (shadowApp.nextStartedActivity != null) { /* clear */ }

        // Ambiguous query 'a' matches Alice + Aaron -> NEVER starts Intent.ACTION_CALL / DIAL
        val ambig = dispatcher.dispatch("call a", c)!!
        assertEquals(0, ambig.exitCode)
        assertEquals(2, lastDisambiguatedContacts.size)
        val noIntent = shadowApp.nextStartedActivity
        assertEquals(null, noIntent)

        // Unique query 'Bob' -> opens dialer directly
        fakeClockMs += 500L
        val unique = dispatcher.dispatch("call Bob", c)!!
        assertEquals(0, unique.exitCode)
        val launched: Intent = shadowApp.nextStartedActivity
        assertTrue(launched.action == Intent.ACTION_DIAL || launched.action == Intent.ACTION_CALL)
        assertTrue(launched.dataString?.contains("15550003") == true)
    }

    @Test
    fun `cold start banner renders SHIRO_BANNER and clear removes it permanently`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertEquals(ConsoleLineType.SHIRO_BANNER, activity.consoleAdapter.currentList.first().type)

        val buffer = ConsoleBuffer()
        val withBanner = buffer.appendBanner("Shiro CLI", "subtitle")
        assertEquals(1, withBanner.size)
        assertEquals(ConsoleLineType.SHIRO_BANNER, withBanner.first().type)
        assertTrue(buffer.clear().isEmpty())
    }

    @Test
    fun `duplicate app labels open disambiguation dialog and suggestion chips carry package tags`() = runBlocking {
        val googlePhotos = AppBlock(
            1L, "com.google.android.apps.photos", "Main", "Photos", "photos",
            "Images", 0L, false, false, false, false, "", 0, 0L, false,
        )
        val oemPhotos = AppBlock(
            2L, "com.coloros.gallery3d", "Main", "Photos", "photos",
            "Images", 0L, false, false, false, false, "", 0, 0L, false,
        )
        appRepo.setAppsForTest(listOf(googlePhotos, oemPhotos), AppRepository.SORT_ALPHABETICAL)

        // Launching ambiguous "Photos" invokes disambiguation rather than blindly opening index 0
        assertTrue(LaunchCommand.resolveAppQuery("Photos", listOf(googlePhotos, oemPhotos), false) is AppQueryResolution.Ambiguous)
        dispatcher.dispatch("launch Photos", ctx())
        assertEquals(2, lastDisambiguatedApps.size)

        // Suggestion chips append distinguishing package tag & force exact -p launch
        val chips = SuggestionEngine.computeSuggestions(
            input = "launch pho",
            primaryItems = emptyList(),
            apps = listOf(googlePhotos, oemPhotos),
        )
        assertEquals(2, chips.size)
        assertTrue(chips.any { it.displayLabel == "Photos (GOOGLE)" && it.packageName == "com.google.android.apps.photos" })
        assertTrue(chips.any { it.displayLabel == "Photos (COLOROS)" && it.packageName == "com.coloros.gallery3d" })
        assertEquals(
            "launch -p com.google.android.apps.photos",
            SuggestionEngine.applySuggestionChip("launch pho", chips.first()),
        )
    }

    @Test
    fun `smart auto launch enforces complete vs incomplete command arity`() {
        val spotify = AppBlock(
            1L, "com.spotify.music", "Main", "Spotify", "spotify",
            "Audio", 0L, false, false, false, false, "", 0, 0L, false,
        )
        val primaries = listOf(
            PrimarySuggestionEntity("launch", "COMMAND", 0, true),
            PrimarySuggestionEntity("clear", "COMMAND", 1, true),
        )
        val idle = SuggestionEngine.computeSuggestions("", primaries, listOf(spotify))
        assertFalse(idle.first { it.displayLabel == "launch" }.isCompleteOnTap)
        assertTrue(idle.first { it.displayLabel == "clear" }.isCompleteOnTap)

        val searchChips = SuggestionEngine.computeSuggestions("search ", primaries, listOf(spotify))
        assertFalse(searchChips.first { it.displayLabel == "-e=youtube" }.isCompleteOnTap)

        val batteryChips = SuggestionEngine.computeSuggestions("battery ", primaries, listOf(spotify))
        assertTrue(batteryChips.first { it.displayLabel == "-bar" }.isCompleteOnTap)
    }

    @Test
    fun `shiro easter eggs pet cottonball sudo and inline wordle ttt hack work cleanly`() = runBlocking {
        val c = ctx()
        val pet1 = dispatcher.dispatch("pet", c)!!
        assertTrue(pet1.lines.last().text.contains("(Pets: 1)"))
        fakeClockMs += 500L
        val pet2 = dispatcher.dispatch("pet", c)!!
        assertTrue(pet2.lines.last().text.contains("(Pets: 2)"))

        fakeClockMs += 500L
        val cotton = dispatcher.dispatch("cottonball", c)!!
        assertTrue(cotton.lines.any { it.text.contains("COTTONBALL") })

        fakeClockMs += 500L
        val sudo = dispatcher.dispatch("sudo rm -rf /", c)!!
        assertEquals(ShiroEasterEggs.sudoRoast("rm -rf /"), sudo.lines.first().text)

        // Wordle scoring & inline session
        assertEquals(
            "\uD83D\uDFE9\uD83D\uDFE9\uD83D\uDFE9\uD83D\uDFE9⬛",
            InlineMiniGameSession.evaluateWordleGuess("SHIRO", "SHIRE"),
        )
        assertEquals(
            "\uD83D\uDFE9\uD83D\uDFE8⬛⬛\uD83D\uDFE8",
            InlineMiniGameSession.evaluateWordleGuess("SHIRO", "SOLAR"),
        )

        miniGameSession.startWordle("SHIRO")
        val won = dispatcher.dispatch("SHIRO", c)!!
        assertTrue(won.lines.last().text.contains("Solved 'SHIRO'"))
        assertFalse(miniGameSession.isActive())

        // Terminal Hack 15s challenge win
        miniGameSession.startHack(nowMs = fakeClockMs, fixedTarget = "KERNEL")
        fakeClockMs += 500L
        val hackWin = dispatcher.dispatch("KERNEL", c)!!
        assertEquals(0, hackWin.exitCode)
        assertTrue(hackWin.lines.first().text.contains("ACCESS GRANTED"))
        assertFalse(miniGameSession.isActive())

        // Tic-Tac-Toe winner + quit cleanly
        val boardX = charArrayOf('X', 'X', 'X', ' ', ' ', ' ', ' ', ' ', ' ')
        assertEquals('X', InlineMiniGameSession.checkTttWinner(boardX))
        miniGameSession.startTicTacToe()
        assertTrue(miniGameSession.isActive())
        fakeClockMs += 500L
        val quitRes = dispatcher.dispatch("quit", c)!!
        assertTrue(quitRes.lines.first().text.contains("Exited"))
        assertFalse(miniGameSession.isActive())
    }
}
