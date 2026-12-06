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
import com.coderGtm.yantra.arcade.Game2048Engine
import com.coderGtm.yantra.arcade.SnakeEngine
import com.coderGtm.yantra.arcade.TicTacToeEngine
import com.coderGtm.yantra.arcade.WordleEngine
import com.coderGtm.yantra.arcade.WordleWordList
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.audio.VibeEngine
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.easter.EasterCommands
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.secret.SecretCommandRegistry
import com.coderGtm.yantra.terminal.ConsoleBuffer
import com.coderGtm.yantra.terminal.ConsoleLineType
import com.coderGtm.yantra.terminal.SuggestionEngine
import com.coderGtm.yantra.theme.ThemeRegistry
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
    private lateinit var dispatcher: CommandDispatcher
    private var fakeClockMs = 900_000L

    private var lastTypoSuggestions: List<String> = emptyList()
    private var lastDisambiguatedContacts: List<ContactChoice> = emptyList()
    private var lastDisambiguatedApps: List<AppBlock> = emptyList()
    private val hostEvents = mutableListOf<String>()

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

        override fun openShiroCompanion(mode: String) { hostEvents.add("shiro:$mode") }
        override fun openArcadeHub() { hostEvents.add("arcade:hub") }
        override fun openSnakeGame() { hostEvents.add("arcade:snake") }
        override fun open2048Game() { hostEvents.add("arcade:2048") }
        override fun openWordleGame() { hostEvents.add("arcade:wordle") }
        override fun openTttGame() { hostEvents.add("arcade:ttt") }
        override fun openMatrixOverlay() { hostEvents.add("matrix") }
        override fun openZenOverlay(minutes: Int, taskName: String) { hostEvents.add("zen:$minutes:$taskName") }
        override fun openGravityChaos() { hostEvents.add("secret:gravity") }
        override fun openBlackHoleOverlay() { hostEvents.add("secret:blackhole") }
        override fun openOverclockDeck() { hostEvents.add("secret:overclock") }
        override fun openPartyMode() { hostEvents.add("secret:party") }
        override fun openNukePrank() { hostEvents.add("secret:nuke") }
        override fun triggerKonamiCelebration() { hostEvents.add("secret:konami") }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = YantraDatabase.createInMemory(context)
        prefs = YantraPrefs(context).apply { resetToDefaults() }
        appRepo = AppRepository(db.appDao(), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        aliasManager = AliasManager(db.aliasDao())
        contactsRepo = ContactsRepository(context)
        dispatcher = CommandDispatcher(prefs, HistoryRepository(db.commandHistoryDao()), aliasManager) { fakeClockMs }
        dispatcher.registerAll(CoreCommands.buildAll({ dispatcher }, WeatherService(db.apiCacheDao())))
        dispatcher.register(CallCommand(contactsRepo))
        dispatcher.registerAll(EasterCommands.buildAll())
        dispatcher.registerSecrets(SecretCommandRegistry.buildAll())
        lastTypoSuggestions = emptyList()
        lastDisambiguatedContacts = emptyList()
        lastDisambiguatedApps = emptyList()
        hostEvents.clear()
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
    fun `animated shiro companion sudo and vibe presets work without ascii dogs`() = runBlocking {
        val c = ctx()
        val greet = dispatcher.dispatch("shiro", c)!!
        assertEquals(0, greet.exitCode)
        assertTrue(hostEvents.contains("shiro:greet"))
        assertFalse(greet.lines.any { it.text.contains("/ \\__") })

        fakeClockMs += 500L
        val pet1 = dispatcher.dispatch("pet", c)!!
        assertTrue(pet1.lines.last().text.contains("(Pets: 1)"))
        assertTrue(hostEvents.contains("shiro:pet"))

        fakeClockMs += 500L
        val cotton = dispatcher.dispatch("cottonball", c)!!
        assertTrue(cotton.lines.first().text.contains("Cotton Candy"))
        assertTrue(hostEvents.contains("shiro:cottonball"))

        fakeClockMs += 500L
        val sudo = dispatcher.dispatch("sudo rm -rf /", c)!!
        assertEquals(EasterCommands.sudoRoast("rm -rf /"), sudo.lines.first().text)

        fakeClockMs += 500L
        val vibeList = dispatcher.dispatch("vibe list", c)!!
        assertEquals(0, vibeList.exitCode)
        assertTrue(vibeList.lines.any { it.text.contains("heartbeat") })

        VibeEngine.VibePreset.entries.forEach { preset ->
            fakeClockMs += 500L
            val res = dispatcher.dispatch("vibe ${preset.key}", c)!!
            assertEquals(0, res.exitCode)
            assertTrue(res.lines.first().text.contains("Playing vibe: ${preset.key}"))
            assertTrue(ShiroSoundEngine.synthesizeNotes(preset.melody).isNotEmpty())
        }
    }

    @Test
    fun `arcade engines snake 2048 wordle and minimax ttt work accurately`() = runBlocking {
        val c = ctx()
        dispatcher.dispatch("play", c)
        fakeClockMs += 500L
        dispatcher.dispatch("play snake", c)
        fakeClockMs += 500L
        dispatcher.dispatch("play 2048", c)
        fakeClockMs += 500L
        dispatcher.dispatch("play wordle", c)
        fakeClockMs += 500L
        dispatcher.dispatch("play ttt", c)
        fakeClockMs += 500L
        dispatcher.dispatch("zen 45 Fix focus bug", c)

        assertTrue(hostEvents.containsAll(listOf("arcade:hub", "arcade:snake", "arcade:2048", "arcade:wordle", "arcade:ttt", "zen:45:Fix focus bug")))

        // 1. Wordle scoring & dictionary size (~500 words)
        assertTrue(WordleWordList.ANSWERS.size >= 400)
        assertEquals(
            listOf(
                WordleEngine.LetterState.CORRECT,
                WordleEngine.LetterState.CORRECT,
                WordleEngine.LetterState.CORRECT,
                WordleEngine.LetterState.CORRECT,
                WordleEngine.LetterState.ABSENT,
            ),
            WordleEngine.evaluateGuess("SHIRO", "SHIRE"),
        )
        assertEquals(
            listOf(
                WordleEngine.LetterState.CORRECT,
                WordleEngine.LetterState.PRESENT,
                WordleEngine.LetterState.ABSENT,
                WordleEngine.LetterState.ABSENT,
                WordleEngine.LetterState.PRESENT,
            ),
            WordleEngine.evaluateGuess("SHIRO", "SOLAR"),
        )

        val wordle = WordleEngine().apply { reset("SHIRO") }
        "SHIRO".forEach { assertTrue(wordle.typeLetter(it)) }
        val res = wordle.submitCurrentGuess(requireDictionaryMatch = true) as WordleEngine.SubmitResult.Accepted
        assertTrue(res.won)
        assertTrue(wordle.finished)

        // 2. 2048 merge + undo + 2048 win detection
        val g2048 = Game2048Engine(randomPicker = { 0 }, valuePicker = { 2 }).apply {
            loadTestBoard(
                intArrayOf(
                    1024, 1024, 0, 0,
                    0, 0, 0, 0,
                    0, 0, 0, 0,
                    0, 0, 0, 0,
                ),
            )
        }
        val move = g2048.slide(Game2048Engine.Direction.LEFT)
        assertTrue(move.moved)
        assertTrue(move.newlyReached2048)
        assertEquals(2048, g2048.score)
        assertTrue(g2048.undo())
        assertEquals(1024, g2048.grid[0])

        // 3. Snake movement & direction enqueue
        val snake = SnakeEngine()
        assertTrue(snake.step())
        assertEquals(SnakeEngine.GridPoint(9, 8), snake.snake.first())

        // 4. Minimax Tic-Tac-Toe win check & AI block
        val ttt = TicTacToeEngine(randomPicker = { 0 })
        ttt.difficulty = TicTacToeEngine.Difficulty.UNBEATABLE
        assertTrue(ttt.playHumanMove(0))
        assertTrue(ttt.playHumanMove(1))
        val aiBlock = ttt.playAiMove()
        assertEquals(2, aiBlock)
    }

    @Test
    fun `stealth secret commands are invisible everywhere yet execute when typed verbatim`() = runBlocking {
        val c = ctx()

        // 1. Stealth check across command registry, help, list commands, and SuggestionEngine
        SecretCommandRegistry.SECRET_NAMES.forEach { secret ->
            assertFalse("Secret '$secret' leaked in registeredCommandNames", dispatcher.registeredCommandNames().contains(secret))
            assertFalse("Secret '$secret' leaked in SuggestionEngine", SuggestionEngine.KNOWN_COMMANDS.contains(secret))
            assertFalse(
                "Secret '$secret' leaked in typo hints",
                CommandTypoMatcher.suggestCommands(secret.dropLast(1), dispatcher.registeredCommandNames()).contains(secret),
            )
        }

        val helpOut = dispatcher.dispatch("help", c)!!.lines.joinToString("\n") { it.text }
        fakeClockMs += 500L
        val listCmdsOut = dispatcher.dispatch("list commands", c)!!.lines.joinToString("\n") { it.text }
        SecretCommandRegistry.SECRET_NAMES.forEach { secret ->
            assertFalse("Secret '$secret' leaked in help output", helpOut.contains(secret))
            assertFalse("Secret '$secret' leaked in list commands output", listCmdsOut.contains(secret))
        }

        // 2. Verbatim execution succeeds for all 6 secrets
        listOf("gravity", "blackhole", "overclock", "party", "nuke", "konami").forEach { secret ->
            fakeClockMs += 500L
            val out = dispatcher.dispatch(secret, c)!!
            assertEquals("Expected secret '$secret' to execute cleanly", 0, out.exitCode)
        }

        // 3. Konami activates Golden Shiro palette + crown prefix
        assertEquals(ThemeRegistry.SECRET_GOLDEN_SHIRO_ID, prefs.theme)
        assertTrue(prefs.userNamePrefix.contains("\u265B"))
        val resolvedGold = ThemeRegistry.resolveActivePalette(prefs, validateWithAndroidColor = false)
        assertEquals("Golden Shiro", resolvedGold.palette.name)
        assertEquals(listOf("#0A0800", "#FFE082", "#FFD700", "#FFD700", "#FFF8E1", "#FF5252", "#00F5D4", "#FFD700"), resolvedGold.palette.slots)
        assertTrue(
            hostEvents.containsAll(
                listOf("secret:gravity", "secret:blackhole", "secret:overclock", "secret:party", "secret:nuke", "secret:konami"),
            ),
        )
    }
}
