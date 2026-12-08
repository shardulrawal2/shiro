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
import com.coderGtm.yantra.commands.core.AppLockGate
import com.coderGtm.yantra.commands.core.AppQueryResolution
import com.coderGtm.yantra.commands.core.CoreCommands
import com.coderGtm.yantra.commands.core.LaunchCommand
import com.coderGtm.yantra.commands.core.OpenCommand
import com.coderGtm.yantra.commands.core.WeatherService
import com.coderGtm.yantra.commands.ext.CallCommand
import com.coderGtm.yantra.commands.ext.ContactRecord
import com.coderGtm.yantra.commands.ext.ContactsRepository
import com.coderGtm.yantra.crash.LocalCrashHandler
import com.coderGtm.yantra.arcade.FluxCircuitDialogFragment
import com.coderGtm.yantra.arcade.FluxCircuitEngine
import com.coderGtm.yantra.arcade.Game2048Engine
import com.coderGtm.yantra.arcade.OrbitDialogFragment
import com.coderGtm.yantra.arcade.OrbitEngine
import com.coderGtm.yantra.arcade.SnakeEngine
import com.coderGtm.yantra.arcade.TicTacToeEngine
import com.coderGtm.yantra.arcade.WordleEngine
import com.coderGtm.yantra.arcade.WordleWordList
import com.coderGtm.yantra.ui.todo.TodoManagerDialogFragment
import com.coderGtm.yantra.ui.zen.ZenModeDialogFragment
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
import com.coderGtm.yantra.ui.matrix.MatrixTakeoverView
import com.coderGtm.yantra.ui.shiro.ShiroLiveStageView
import com.coderGtm.yantra.ui.theme.ThemeBrowserDialogFragment
import android.graphics.Color
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.core.content.res.ResourcesCompat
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

        override fun playShiroStage(mode: String, petCount: Int, speechLine: String) {
            hostEvents.add("shiro:$mode")
        }
        override fun openTodoManager() { hostEvents.add("todo:ui") }
        override fun openArcadeHub() { hostEvents.add("arcade:hub") }
        override fun openSnakeGame() { hostEvents.add("arcade:snake") }
        override fun open2048Game() { hostEvents.add("arcade:2048") }
        override fun openWordleGame() { hostEvents.add("arcade:wordle") }
        override fun openTttGame() { hostEvents.add("arcade:ttt") }
        override fun openOrbitGame() { hostEvents.add("arcade:orbit") }
        override fun openFluxGame() { hostEvents.add("arcade:flux") }
        override fun startMatrixTakeover() { hostEvents.add("matrix") }
        override fun performDuressWipe() { hostEvents.add("duress:wipe") }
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
        AppLockGate.testAuthInterceptor = null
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
    fun `animated shiro stage sudo and vibe presets work without ascii dogs`() = runBlocking {
        val c = ctx()
        val greet = dispatcher.dispatch("shiro", c)!!
        assertEquals(0, greet.exitCode)
        assertTrue(hostEvents.contains("shiro:woof"))
        assertFalse(greet.lines.any { it.text.contains("/ \\__") })

        fakeClockMs += 500L
        val pet1 = dispatcher.dispatch("pet", c)!!
        assertTrue(pet1.lines.last().text.contains("(Pets: 1)"))
        assertTrue(hostEvents.contains("shiro:pet"))

        fakeClockMs += 500L
        val cotton = dispatcher.dispatch("cottonball", c)!!
        assertTrue(cotton.lines.first().text.contains("WATAGASHI"))
        assertTrue(hostEvents.contains("shiro:cottonball"))

        fakeClockMs += 500L
        val walk = dispatcher.dispatch("walk", c)!!
        assertEquals(0, walk.exitCode)
        assertTrue(hostEvents.contains("shiro:walk"))

        fakeClockMs += 500L
        val matrix = dispatcher.dispatch("matrix", c)!!
        assertEquals(0, matrix.exitCode)
        assertTrue(hostEvents.contains("matrix"))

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

        // 3. Konami activates Golden Shiro palette + crown prefix and cleanly toggles off
        assertEquals(ThemeRegistry.SECRET_GOLDEN_SHIRO_ID, prefs.theme)
        assertTrue(prefs.isKonamiActive)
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

    @Test
    fun `konami toggles reversibly and manual theme switch auto clears crown prefix`() = runBlocking {
        val c = ctx()
        prefs.theme = 7 // Dracula
        prefs.userNamePrefix = "[dev] "

        // Toggle ON
        val onRes = dispatcher.dispatch("konami", c)!!
        assertEquals(0, onRes.exitCode)
        assertEquals(ThemeRegistry.SECRET_GOLDEN_SHIRO_ID, prefs.theme)
        assertTrue(prefs.isKonamiActive)
        assertEquals(7, prefs.preKonamiThemeId)
        assertEquals("[dev] ", prefs.preKonamiPrefix)
        assertTrue(prefs.userNamePrefix.contains("\u265B"))

        // Second `konami` toggles OFF and restores prior theme + prefix
        fakeClockMs += 500L
        val offRes = dispatcher.dispatch("konami", c)!!
        assertEquals(0, offRes.exitCode)
        assertFalse(prefs.isKonamiActive)
        assertEquals(7, prefs.theme)
        assertEquals("[dev] ", prefs.userNamePrefix)

        // Toggle ON again, then switch theme manually -> auto-restores prefix & clears flag
        fakeClockMs += 500L
        dispatcher.dispatch("konami", c)
        assertTrue(prefs.isKonamiActive)
        prefs.theme = 29 // Shiro Signature
        assertFalse(prefs.isKonamiActive)
        assertEquals(29, prefs.theme)
        assertEquals("[dev] ", prefs.userNamePrefix)
    }

    @Test
    fun `in place matrix takeover stages progress from scramble to 3-wave gushed flood`() {
        val view = MatrixTakeoverView(context)
        val lines = listOf(
            MatrixTakeoverView.SnapshotLine("$ shiro> ls", 24f, 100f, 32f, Color.WHITE, Typeface.MONOSPACE),
            MatrixTakeoverView.SnapshotLine("notes.md  apps/", 24f, 150f, 32f, Color.CYAN, Typeface.MONOSPACE),
        )
        view.layout(0, 0, 1080, 1920)
        view.startTakeover(lines, isStaticMode = false)

        assertEquals(MatrixTakeoverView.TakeoverStage.SCRAMBLE, view.currentStage)
        assertTrue(view.snapshotCellCount > 10)
        assertEquals(MatrixTakeoverView.TakeoverStage.SCRAMBLE, MatrixTakeoverView.stageForElapsedMs(200L))
        assertEquals(MatrixTakeoverView.TakeoverStage.BREAKAWAY, MatrixTakeoverView.stageForElapsedMs(450L))
        assertEquals(MatrixTakeoverView.TakeoverStage.GUSHED_FLOOD, MatrixTakeoverView.stageForElapsedMs(900L))

        view.advanceFrame(view.startTimeMs + 450L, 0.016f)
        assertEquals(MatrixTakeoverView.TakeoverStage.BREAKAWAY, view.currentStage)

        view.advanceFrame(view.startTimeMs + 950L, 0.016f)
        assertEquals(MatrixTakeoverView.TakeoverStage.GUSHED_FLOOD, view.currentStage)
        assertEquals(7, view.waveSpawnMask)
        assertEquals(102, view.activeFloodColumnsCount)

        view.stopTakeover()
        assertEquals(MatrixTakeoverView.TakeoverStage.IDLE, view.currentStage)
        assertEquals(0, view.activeFloodColumnsCount)
    }

    @Test
    fun `shiro live stage runs top-left touch passthrough choreography and real dog ogg resources exist`() {
        val stage = ShiroLiveStageView(context)
        stage.layout(0, 0, 1080, 1920)
        val ev = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 120f, 120f, 0)
        assertFalse(stage.onTouchEvent(ev))
        ev.recycle()

        stage.triggerInteraction(
            mode = ShiroLiveStageView.InteractionMode.PET,
            perchCx = 60f,
            perchCy = 60f,
            perchSizePx = 100f,
            petCount = 3,
        )
        assertTrue(stage.isChoreographing)
        assertEquals(ShiroLiveStageView.InteractionMode.PET, stage.activeMode)
        assertTrue(stage.lastPillMessage.contains("Pets: 3"))
        stage.stepStage(0.4f)
        assertTrue(stage.isChoreographing)
        stage.cancelChoreography(notifyComplete = false)
        assertFalse(stage.isChoreographing)
        assertEquals(ShiroLiveStageView.InteractionMode.IDLE, stage.activeMode)

        // Real CC0 dog audio assets
        listOf(R.raw.shiro_bark, R.raw.shiro_happy).forEach { rawId ->
            val bytes = context.resources.openRawResource(rawId).use { it.readBytes() }
            assertTrue("Expected real OGG stream > 4KB for $rawId", bytes.size > 4096)
            assertEquals("OggS", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
        }

        // Bundled Inter & Source Code Pro font resources load cleanly
        listOf(
            R.font.inter_regular,
            R.font.inter_medium,
            R.font.inter_semibold,
            R.font.inter_bold,
            R.font.source_code_pro,
        ).forEach { fontId ->
            assertTrue(ResourcesCompat.getFont(context, fontId) != null)
        }
    }

    @Test
    fun `main activity docks top-left shiro perch and flagship modals inflate cleanly`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(android.view.View.VISIBLE, activity.findViewById<android.view.View>(R.id.shiroCornerPerch).visibility)
        assertEquals(android.view.View.GONE, activity.findViewById<android.view.View>(R.id.matrixTakeoverLayer).visibility)
        assertTrue(activity.findViewById<android.view.View>(R.id.shiroLiveStage) != null)
        assertFalse(ThemeRegistry.PRESETS.isEmpty())

        val dialogs = listOf(
            ThemeBrowserDialogFragment(),
            com.coderGtm.yantra.ui.theme.ThemeDesignerDialogFragment(),
            com.coderGtm.yantra.ui.font.FontPickerDialogFragment(),
            com.coderGtm.yantra.ui.suggestions.PrimarySuggestionsDialogFragment(),
            TodoManagerDialogFragment(),
            com.coderGtm.yantra.arcade.ArcadeHubDialogFragment(),
            OrbitDialogFragment(),
            FluxCircuitDialogFragment(),
            ZenModeDialogFragment.newInstance(25, "Deep Work"),
            com.coderGtm.yantra.secret.OverclockDeckDialogFragment(),
        )
        dialogs.forEachIndexed { idx, dlg ->
            dlg.showNow(activity.supportFragmentManager, "test_dlg_$idx")
            assertTrue(dlg.view != null)
            dlg.dismissNow()
        }
    }

    @Test
    fun `call command enforces fingerprint biometric gate and denies unauthorized calls`() = runBlocking {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val actCtx = CommandContext(
            context = activity,
            activityProvider = { activity },
            prefs = prefs,
            database = db,
            appRepository = appRepo,
            packageIndexManager = PackageIndexManager(context, appRepo, prefs),
            aliasManager = aliasManager,
            host = host,
        )
        val shadowApp = shadowOf(activity.application)
        while (shadowApp.nextStartedActivity != null) { /* drain */ }

        // 1. Fingerprint denied -> NEVER starts dialer / ACTION_CALL
        AppLockGate.testAuthInterceptor = { _, _, _, onDenied -> onDenied() }
        val deniedRes = dispatcher.dispatch("call +15551234567", actCtx)!!
        assertEquals(1, deniedRes.exitCode)
        assertTrue(deniedRes.lines.first().text.contains("blocked"))
        assertEquals(null, shadowApp.nextStartedActivity)

        // 2. Fingerprint approved -> places call
        AppLockGate.testAuthInterceptor = { _, _, onAuthorized, _ -> onAuthorized() }
        fakeClockMs += 500L
        val allowedRes = dispatcher.dispatch("call +15551234567", actCtx)!!
        assertEquals(0, allowedRes.exitCode)
        val callIntent = shadowApp.nextStartedActivity
        assertTrue(callIntent.action == Intent.ACTION_DIAL || callIntent.action == Intent.ACTION_CALL)
    }

    @Test
    fun `security hardening enforces pbkdf2 throttling sandbox blocks crash redaction and shadow protocol`() = runBlocking {
        // 1. PBKDF2-120k hashing + brute-force 5-attempt lockout
        val hash = AppLockGate.hashPassword("4242")
        assertTrue(hash.startsWith("pbkdf2$120000$"))
        assertTrue(AppLockGate.verifyPassword("4242", hash))
        assertFalse(AppLockGate.verifyPassword("9999", hash))
        prefs.appLockPswd = hash
        repeat(4) { idx ->
            val (ok, rem) = AppLockGate.verifyPasswordWithThrottle("bad", prefs, nowMs = 1_000L + idx)
            assertFalse(ok)
            assertEquals(0L, rem)
        }
        val (lockedOk, lockoutMs) = AppLockGate.verifyPasswordWithThrottle("bad", prefs, nowMs = 2_000L)
        assertFalse(lockedOk)
        assertTrue(lockoutMs >= 30_000L)
        // Attempt during lockout fails even with right PIN
        assertFalse(AppLockGate.verifyPasswordWithThrottle("4242", prefs, nowMs = 5_000L).first)
        // After cooldown, valid PIN succeeds and resets fails
        assertTrue(AppLockGate.verifyPasswordWithThrottle("4242", prefs, nowMs = 35_000L).first)
        assertEquals(0, prefs.appLockFailedAttempts)

        // 2. Internal FileProvider path traversal block & crash secret scrubbing
        val sharedPrefFile = File(context.applicationInfo.dataDir, "shared_prefs/yantraSP.xml")
        assertTrue(OpenCommand.isPrivateSandboxFile(context, sharedPrefFile))
        val crashFile = File(context.filesDir, "pending_crash.json")
        assertTrue(OpenCommand.isPrivateSandboxFile(context, crashFile))
        val scrubbed = LocalCrashHandler.sanitizeSensitiveText("Auth failed Bearer sk-secret9999999 token=abc123")
        assertFalse(scrubbed.contains("sk-secret9999999"))
        assertFalse(scrubbed.contains("abc123"))

        // 3. Random symbol sequence `::?~` reveals hidden security & stealth commands
        val c = ctx()
        val revealOut = dispatcher.dispatch("::?~", c)!!
        assertEquals(0, revealOut.exitCode)
        val catalogText = revealOut.lines.joinToString("\n") { it.text }
        listOf("secscan", "pwgen", "hash", "shield", "scrub", "duress", "gravity", "konami").forEach {
            assertTrue("Catalog missing $it", catalogText.contains(it))
        }

        // 4. Functional execution of secscan, pwgen, hash, shield, scrub, duress + history invisibility
        fakeClockMs += 500L
        val scanOut = dispatcher.dispatch("secscan", c)!!
        assertTrue(scanOut.lines.any { it.text.contains("Security Score:") })

        fakeClockMs += 500L
        val pwOut = dispatcher.dispatch("pwgen 24", c)!!
        assertEquals(24, pwOut.lines[1].text.length)

        fakeClockMs += 500L
        val phraseOut = dispatcher.dispatch("pwgen -phrase 5", c)!!
        assertEquals(5, phraseOut.lines[1].text.split('-').size)

        fakeClockMs += 500L
        val hashOut = dispatcher.dispatch("hash sha256 shiro", c)!!
        val hex = hashOut.lines.first().text.substringAfter("SHA-256: ").trim()
        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("hash verify $hex shiro", c)!!.exitCode)

        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("shield on", c)!!.exitCode)
        assertTrue(prefs.privacyShieldEnabled)

        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("scrub", c)!!.exitCode)

        fakeClockMs += 500L
        dispatcher.dispatch("duress", c)
        assertTrue(hostEvents.contains("duress:wipe"))

        // Secret commands NEVER recorded in command_history DB
        val recentHistory = db.commandHistoryDao().getRecent(50).map { it.rawCommand }
        assertFalse(recentHistory.any { it.startsWith("::?~") || it.startsWith("pwgen") || it.startsWith("duress") || it.startsWith("secscan") })
    }

    @Test
    fun `dual mode todo and novel games orbit and flux circuit work cleanly`() = runBlocking {
        val c = ctx()
        // 1. Dual-mode Todo: zero-arg opens UI, CLI add/done/undone/rm work cleanly
        val todoUiRes = dispatcher.dispatch("todo", c)!!
        assertEquals(0, todoUiRes.exitCode)
        assertTrue(hostEvents.contains("todo:ui"))

        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("todo add Audit firewall", c)!!.exitCode)
        val insertedId = db.todoDao().getAll().first().id
        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("todo done $insertedId", c)!!.exitCode)
        assertTrue(db.todoDao().getAll().first().isCompleted)
        fakeClockMs += 500L
        assertEquals(0, dispatcher.dispatch("todo undone $insertedId", c)!!.exitCode)
        assertFalse(db.todoDao().getAll().first().isCompleted)

        // 2. Novel games dispatch
        fakeClockMs += 500L
        dispatcher.dispatch("play orbit", c)
        fakeClockMs += 500L
        dispatcher.dispatch("play flux", c)
        assertTrue(hostEvents.containsAll(listOf("arcade:orbit", "arcade:flux")))

        // 3. OrbitEngine physics & ring hopping
        val orbit = OrbitEngine()
        assertEquals(1, orbit.currentRing)
        assertEquals(2, orbit.hopOrbit())
        assertEquals(1, orbit.hopOrbit())
        assertEquals(0, orbit.hopOrbit())
        val prevAngle = orbit.angleRad
        orbit.step(0.04f)
        assertTrue(orbit.angleRad != prevAngle)

        // 4. FluxCircuitEngine procedural generator guarantees solvable & tracks BFS power
        val flux = FluxCircuitEngine(size = 5)
        assertFalse(flux.isSolved)
        assertTrue(flux.totalSinksCount() >= 3)
        // Build minimal solvable 5x5 straight path (row 2: SOURCE -> E/W conduits -> SINK)
        val straight = Array(5) { r ->
            Array(5) { cIdx ->
                when {
                    r == 2 && cIdx == 0 -> FluxCircuitEngine.Tile(r, cIdx, FluxCircuitEngine.CellRole.SOURCE, FluxCircuitEngine.E, 0)
                    r == 2 && cIdx in 1..3 -> FluxCircuitEngine.Tile(r, cIdx, FluxCircuitEngine.CellRole.CONDUIT, FluxCircuitEngine.E or FluxCircuitEngine.W, if (cIdx == 2) 1 else 0)
                    r == 2 && cIdx == 4 -> FluxCircuitEngine.Tile(r, cIdx, FluxCircuitEngine.CellRole.SINK, FluxCircuitEngine.W, 0)
                    else -> FluxCircuitEngine.Tile(r, cIdx, FluxCircuitEngine.CellRole.CONDUIT, 0, 0)
                }
            }
        }
        flux.loadTestPuzzle(straight)
        assertFalse(flux.isSolved)
        assertTrue(flux.rotateTile(2, 2)) // rotates N|S -> E|W
        assertTrue(flux.isSolved)
    }
}
