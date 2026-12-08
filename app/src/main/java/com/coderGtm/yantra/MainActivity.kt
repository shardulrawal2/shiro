package com.coderGtm.yantra

import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.AliasManager
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandDispatcher
import com.coderGtm.yantra.commands.CommandHostCallbacks
import com.coderGtm.yantra.commands.ContactChoice
import com.coderGtm.yantra.commands.ShiroLoadingIndicator
import com.coderGtm.yantra.arcade.ArcadeHubDialogFragment
import com.coderGtm.yantra.arcade.Game2048DialogFragment
import com.coderGtm.yantra.arcade.SnakeDialogFragment
import com.coderGtm.yantra.arcade.TicTacToeDialogFragment
import com.coderGtm.yantra.arcade.WordleDialogFragment
import com.coderGtm.yantra.audio.ShiroAudioPool
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.crash.LocalCrashHandler
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.databinding.ActivityMainBinding
import com.coderGtm.yantra.font.FontManager
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.secret.BlackHoleOverlayDialogFragment
import com.coderGtm.yantra.secret.GravityChaosDialogFragment
import com.coderGtm.yantra.secret.NukePrankDialogFragment
import com.coderGtm.yantra.secret.OverclockDeckDialogFragment
import com.coderGtm.yantra.secret.PartyModeDialogFragment
import com.coderGtm.yantra.service.ShiroAccessibilityService
import com.coderGtm.yantra.ui.effects.ShiroKonfetti
import com.coderGtm.yantra.ui.matrix.MatrixAudioEngine
import com.coderGtm.yantra.ui.matrix.MatrixTakeoverView
import com.coderGtm.yantra.ui.shiro.ShiroLiveStageView
import com.coderGtm.yantra.ui.zen.ZenModeDialogFragment
import com.coderGtm.yantra.terminal.ConsoleAdapter
import com.coderGtm.yantra.terminal.ConsoleBuffer
import com.coderGtm.yantra.terminal.ConsoleLine
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import com.coderGtm.yantra.terminal.ImeBufferHelper
import com.coderGtm.yantra.terminal.SuggestionAdapter
import com.coderGtm.yantra.terminal.SuggestionChip
import com.coderGtm.yantra.terminal.SuggestionEngine
import com.coderGtm.yantra.terminal.SuggestionKind
import com.coderGtm.yantra.terminal.TerminalGestureAction
import com.coderGtm.yantra.terminal.TerminalGestureController
import com.coderGtm.yantra.theme.ResolvedTheme
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.coderGtm.yantra.ui.ai.AiConfigDialogFragment
import com.coderGtm.yantra.ui.backup.BackupDialogFragment
import com.coderGtm.yantra.ui.crash.CrashDialogFragment
import com.coderGtm.yantra.ui.font.FontPickerDialogFragment
import com.coderGtm.yantra.ui.gupt.GuptActivity
import com.coderGtm.yantra.ui.onboarding.OnboardingActivity
import com.coderGtm.yantra.ui.permissions.PermissionsActivity
import com.coderGtm.yantra.ui.scripts.ScriptEditorDialogFragment
import com.coderGtm.yantra.ui.settings.SettingsActivity
import com.coderGtm.yantra.ui.sleep.SleepActivity
import com.coderGtm.yantra.ui.suggestions.PrimarySuggestionsDialogFragment
import com.coderGtm.yantra.ui.theme.ThemeBrowserDialogFragment
import com.coderGtm.yantra.ui.theme.ThemeDesignerDialogFragment
import com.coderGtm.yantra.ui.wallpaper.WallpaperCropActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * SCR-01: Primary Terminal Home Screen (Shiro CLI v11.1.0).
 */
class MainActivity : AppCompatActivity() {

    internal lateinit var binding: ActivityMainBinding
        private set

    private lateinit var prefs: YantraPrefs
    private lateinit var database: YantraDatabase
    private lateinit var appRepository: AppRepository
    private lateinit var packageIndexManager: PackageIndexManager
    private lateinit var historyRepository: HistoryRepository
    private lateinit var aliasManager: AliasManager
    private lateinit var commandDispatcher: CommandDispatcher

    private val consoleBuffer = ConsoleBuffer()
    internal lateinit var consoleAdapter: ConsoleAdapter
        private set
    private lateinit var suggestionAdapter: SuggestionAdapter
    private lateinit var resolvedTheme: ResolvedTheme
    private lateinit var activeTypeface: Typeface
    private lateinit var gestureDetector: GestureDetector
    internal lateinit var shiroAudioPool: ShiroAudioPool
        private set
    private lateinit var matrixAudioEngine: MatrixAudioEngine
    private var matrixPillRevealJob: Job? = null

    private val matrixBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            exitMatrixTakeover()
        }
    }

    private var primarySuggestions: List<PrimarySuggestionEntity> = emptyList()
    private var currentApps: List<AppBlock> = emptyList()
    private var contactsCache: List<String> = emptyList()
    private var contactsFetched: Boolean = false
    private var currentDir: File = File("/")
    private var isImeVisible: Boolean = false
    private var suggestionDebounceJob: Job? = null
    internal var activeCommandJob: Job? = null
        private set
    private var suppressSuggestionWatcher: Boolean = false
    private var bannerAddedThisSession: Boolean = false
    @Volatile
    private var skipNextIdleChipReset: Boolean = false

    private val hostCallbacks = object : CommandHostCallbacks {
        override fun appendLine(text: String, mode: Int, isItalic: Boolean, isMarkdown: Boolean) {
            appendConsoleLine(text, mode, isItalic, isMarkdown)
        }

        override fun clearConsole() {
            consoleAdapter.submitList(consoleBuffer.clear())
        }

        override fun refreshAppearance() {
            applyAppearance()
        }

        override fun openThemeDesigner() {
            ThemeDesignerDialogFragment().show(supportFragmentManager, ThemeDesignerDialogFragment.TAG)
        }

        override fun openThemeBrowser() {
            ThemeBrowserDialogFragment().show(supportFragmentManager, ThemeBrowserDialogFragment.TAG)
        }

        override fun openFontPicker() {
            FontPickerDialogFragment().show(supportFragmentManager, FontPickerDialogFragment.TAG)
        }

        override fun openSuggestionsManager() {
            openPrimarySuggestionsDialog()
        }

        override fun openSettingsHub() {
            startActivity(SettingsActivity.createIntent(this@MainActivity))
        }

        override fun openWallpaperPicker(mode: String) {
            startActivity(WallpaperCropActivity.createIntent(this@MainActivity, mode))
        }

        override fun getCurrentDir(): File = currentDir

        override fun setCurrentDir(dir: File) {
            currentDir = dir
            binding.promptText.text = buildPromptText()
        }

        override fun requestScreenLock(): Boolean = onDoubleTapLockRequested()

        override fun getContactsCache(): List<String> = contactsCache

        override fun areContactsFetched(): Boolean = contactsFetched

        override fun updateContactsCache(contacts: List<String>) {
            contactsCache = contacts
            contactsFetched = true
            renderSuggestions(binding.cmdInput.text?.toString().orEmpty())
        }

        override fun launchAppBlock(app: AppBlock): Boolean = launchAppBlockInternal(app)

        override fun executeNestedCommand(rawCommand: String) {
            executeCommand(rawCommand, bypassDedupe = true)
        }

        override fun openAiConfig() {
            AiConfigDialogFragment().show(supportFragmentManager, AiConfigDialogFragment.TAG)
        }

        override fun openGuptBrowser(initialUrl: String?) {
            startActivity(GuptActivity.createIntent(this@MainActivity, initialUrl))
        }

        override fun openScriptEditor(scriptName: String?) {
            ScriptEditorDialogFragment.newInstance(scriptName).show(
                supportFragmentManager,
                ScriptEditorDialogFragment.TAG,
            )
        }

        override fun enterSleepMode() {
            commandDispatcher.enterSleepMode()
            sleepLauncher.launch(SleepActivity.createIntent(this@MainActivity))
        }

        override fun openPermissionsSheet() {
            startActivity(PermissionsActivity.createIntent(this@MainActivity))
        }

        override fun openBackupSheet() {
            BackupDialogFragment().show(supportFragmentManager, BackupDialogFragment.TAG)
        }

        override fun openOnboardingWizard() {
            startActivity(OnboardingActivity.createIntent(this@MainActivity))
        }

        override fun showAppDisambiguation(
            actionName: String,
            matches: List<AppBlock>,
            onSelected: (AppBlock) -> Unit,
        ) {
            showAppDisambiguationDialog(actionName, matches, onSelected)
        }

        override fun showContactDisambiguation(
            actionName: String,
            matches: List<ContactChoice>,
            onSelected: (ContactChoice) -> Unit,
            onCancelled: () -> Unit,
        ) {
            showContactDisambiguationDialog(actionName, matches, onSelected, onCancelled)
        }

        override fun showTypoSuggestionChips(suggestions: List<String>, trailingArgs: String) {
            val cleanArgs = trailingArgs.trim()
            val chips = suggestions.map { cmd ->
                val fullCmd = if (cleanArgs.isEmpty()) cmd else "$cmd $cleanArgs"
                val complete = (cmd.lowercase(Locale.ROOT) in SuggestionEngine.COMPLETE_ZERO_ARG_PRIMARY_COMMANDS) ||
                    cleanArgs.isNotEmpty()
                SuggestionChip(
                    displayLabel = cmd,
                    insertionToken = fullCmd,
                    kind = SuggestionKind.PRIMARY,
                    isBoldItalic = false,
                    overrideLastWord = false,
                    isCompleteOnTap = complete,
                )
            }
            skipNextIdleChipReset = true
            resetSuggestionsScrollToLeft()
            suggestionAdapter.submitList(chips) {
                resetSuggestionsScrollToLeft()
            }
        }

        override fun playShiroStage(mode: String, petCount: Int, speechLine: String) {
            triggerShiroInPlace(mode, petCount, speechLine)
        }

        override fun openTodoManager() {
            com.coderGtm.yantra.ui.todo.TodoManagerDialogFragment().show(
                supportFragmentManager,
                com.coderGtm.yantra.ui.todo.TodoManagerDialogFragment.TAG,
            )
        }

        override fun openArcadeHub() {
            ArcadeHubDialogFragment().show(supportFragmentManager, ArcadeHubDialogFragment.TAG)
        }

        override fun openSnakeGame() {
            SnakeDialogFragment().show(supportFragmentManager, SnakeDialogFragment.TAG)
        }

        override fun open2048Game() {
            Game2048DialogFragment().show(supportFragmentManager, Game2048DialogFragment.TAG)
        }

        override fun openWordleGame() {
            WordleDialogFragment().show(supportFragmentManager, WordleDialogFragment.TAG)
        }

        override fun openTttGame() {
            TicTacToeDialogFragment().show(supportFragmentManager, TicTacToeDialogFragment.TAG)
        }

        override fun openOrbitGame() {
            com.coderGtm.yantra.arcade.OrbitDialogFragment().show(
                supportFragmentManager,
                com.coderGtm.yantra.arcade.OrbitDialogFragment.TAG,
            )
        }

        override fun openFluxGame() {
            com.coderGtm.yantra.arcade.FluxCircuitDialogFragment().show(
                supportFragmentManager,
                com.coderGtm.yantra.arcade.FluxCircuitDialogFragment.TAG,
            )
        }

        override fun startMatrixTakeover() {
            launchInPlaceMatrixTakeover()
        }

        override fun performDuressWipe() {
            if (isMatrixTakeoverActive()) exitMatrixTakeover()
            binding.shiroLiveStage.cancelChoreography(notifyComplete = false)
            consoleAdapter.submitList(consoleBuffer.clear())
            contactsCache = emptyList()
            contactsFetched = false
            lifecycleScope.launch {
                historyRepository.clearHistory()
            }
        }

        override fun openZenOverlay(minutes: Int, taskName: String) {
            ZenModeDialogFragment.newInstance(minutes, taskName)
                .show(supportFragmentManager, ZenModeDialogFragment.TAG)
        }

        override fun openGravityChaos() {
            GravityChaosDialogFragment.newInstance(getConsoleLinesSnapshot())
                .show(supportFragmentManager, GravityChaosDialogFragment.TAG)
        }

        override fun openBlackHoleOverlay() {
            val frag = BlackHoleOverlayDialogFragment.newInstance(getConsoleLinesSnapshot()).apply {
                onSwallowCompleted = { clearConsole() }
            }
            frag.show(supportFragmentManager, BlackHoleOverlayDialogFragment.TAG)
        }

        override fun openOverclockDeck() {
            OverclockDeckDialogFragment().show(supportFragmentManager, OverclockDeckDialogFragment.TAG)
        }

        override fun openPartyMode() {
            PartyModeDialogFragment().show(supportFragmentManager, PartyModeDialogFragment.TAG)
        }

        override fun openNukePrank() {
            NukePrankDialogFragment().show(supportFragmentManager, NukePrankDialogFragment.TAG)
        }

        override fun triggerKonamiCelebration() {
            ShiroKonfetti.burstGolden(binding.mainKonfettiView)
            ShiroSoundEngine.triggerHaptic(this@MainActivity, 55L, 200)
        }

        override fun getConsoleLinesSnapshot(): List<String> =
            consoleAdapter.currentList.mapNotNull { line -> line.text.takeIf { it.isNotBlank() } }
    }

    private val sleepLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val drained = commandDispatcher.exitSleepModeAndDrain()
            if (drained.isNotEmpty()) {
                appendConsoleLine(
                    "\uD83D\uDC3E Shiro woke up. Replaying ${drained.size} queued command(s)...",
                    ConsoleOutputMode.SUCCESS,
                )
                drained.forEach { queued ->
                    executeCommand(queued, bypassDedupe = true)
                }
            } else {
                appendConsoleLine("\uD83D\uDC3E Shiro woke up.", ConsoleOutputMode.SUCCESS)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as YantraApplication
        prefs = app.prefs
        database = app.database
        appRepository = app.appRepository
        packageIndexManager = app.packageIndexManager
        historyRepository = app.historyRepository
        aliasManager = app.aliasManager
        commandDispatcher = app.commandDispatcher

        resolvedTheme = ThemeRegistry.resolveActivePalette(prefs)
        activeTypeface = FontManager.getDefaultTypeface(this)
        currentDir = filesDir

        shiroAudioPool = ShiroAudioPool(this).apply { preload() }
        matrixAudioEngine = MatrixAudioEngine(this)
        onBackPressedDispatcher.addCallback(this, matrixBackCallback)

        setupRecyclerViews()
        setupWindowInsets()
        setupInputControls()
        setupGestures()
        setupFragmentListeners()
        setupInPlaceOverlays()
        observeAppState()

        applyAppearance()
        appendWelcomeBanner()
        handleIncomingIntent(intent)
        binding.cmdInput.post { focusInputAndShowKeyboard() }

        if (LocalCrashHandler.readPendingCrash(this) != null) {
            CrashDialogFragment().show(supportFragmentManager, CrashDialogFragment.TAG)
        } else if (!prefs.onboardingCompleted) {
            startActivity(OnboardingActivity.createIntent(this))
        }

        lifecycleScope.launch {
            historyRepository.loadIfNeeded()
            aliasManager.loadIfNeeded()
            reloadPrimarySuggestions()
            val initOutcome = app.initRunner.runOnceOnColdLaunch { cmd ->
                runOnUiThread { executeCommand(cmd, bypassDedupe = true) }
            }
            if (initOutcome != null) {
                initOutcome.outputLines.forEach { line ->
                    appendConsoleLine(line, ConsoleOutputMode.STDOUT)
                }
                if (!initOutcome.success && initOutcome.errorMessage != null) {
                    appendConsoleLine("Init error: ${initOutcome.errorMessage}", ConsoleOutputMode.ERROR)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        applyAppearance()
    }

    override fun onPause() {
        if (isMatrixTakeoverActive()) {
            exitMatrixTakeover()
        } else {
            matrixAudioEngine.stop()
        }
        shiroAudioPool.stopAllStreams()
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onDestroy() {
        matrixPillRevealJob?.cancel()
        matrixAudioEngine.stop()
        shiroAudioPool.release()
        ShiroSoundEngine.releaseAll()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isMatrixTakeoverActive() && ::gestureDetector.isInitialized) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun setupRecyclerViews() {
        consoleAdapter = ConsoleAdapter(
            theme = resolvedTheme,
            typeface = activeTypeface,
            fontSizeSp = prefs.fontSize.toFloat(),
            staticMode = prefs.disableBlinkingCursor,
            onBannerPuppyClick = {
                triggerDirectCornerPet()
            },
        )
        binding.consoleRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = consoleAdapter
        }

        suggestionAdapter = SuggestionAdapter(
            theme = resolvedTheme,
            typeface = activeTypeface,
            onChipClick = { chip -> handleSuggestionChipTapped(chip) },
            onChipLongClick = { openPrimarySuggestionsDialog() },
        )
        binding.suggestionsRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@MainActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = suggestionAdapter
        }
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootCanvas) { view, windowInsets ->
            isImeVisible = windowInsets.isVisible(WindowInsetsCompat.Type.ime())
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            val topInset = if (prefs.fullScreen) 0 else systemBars.top
            val bottomInset = maxOf(systemBars.bottom, ime.bottom)
            view.setPadding(systemBars.left, topInset, systemBars.right, bottomInset)
            windowInsets
        }
    }

    private fun setupInputControls() {
        binding.cmdInput.setRawInputType(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )
        binding.cmdInput.setHorizontallyScrolling(false)
        binding.cmdInput.maxLines = 4
        binding.cmdInput.imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI

        binding.cmdInput.setOnEditorActionListener { _, actionId, event ->
            val isActionSubmit = actionId == EditorInfo.IME_ACTION_SEND ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO ||
                (actionId == EditorInfo.IME_NULL && (event == null || event.action == KeyEvent.ACTION_DOWN))
            if (isActionSubmit) {
                submitCommandFromInput()
                true
            } else {
                false
            }
        }

        binding.cmdInput.setOnKeyListener { _, keyCode, event ->
            val isEnter = keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isEnter && event.action == KeyEvent.ACTION_DOWN && !event.isShiftPressed) {
                submitCommandFromInput()
                true
            } else {
                false
            }
        }

        binding.cmdInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressSuggestionWatcher) return
                val currentText = s?.toString().orEmpty()
                if (currentText.contains('\n') || currentText.contains('\r')) {
                    val cleaned = currentText.replace("\r", "").replace("\n", "")
                    suppressSuggestionWatcher = true
                    binding.cmdInput.setText(cleaned)
                    binding.cmdInput.setSelection(cleaned.length)
                    suppressSuggestionWatcher = false
                    submitCommandFromInput()
                    return
                }
                suggestionDebounceJob?.cancel()
                suggestionDebounceJob = lifecycleScope.launch {
                    delay(SUGGESTION_DEBOUNCE_MS)
                    renderSuggestions(currentText)
                }
            }
        })

        binding.cmdInput.setOnFocusChangeListener { _, hasFocus ->
            updateStaticEinkCursorVisibility(hasFocus)
        }

        binding.upBtn.setOnClickListener {
            val prev = historyRepository.stepUp()
            if (prev != null) {
                setInputTextSafely(prev)
            }
        }

        binding.downBtn.setOnClickListener {
            val next = historyRepository.stepDown()
            setInputTextSafely(next)
        }
    }

    private fun setupGestures() {
        gestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    val start = e1 ?: return false
                    val density = resources.displayMetrics.density
                    val widthPx = resources.displayMetrics.widthPixels
                    val isConsoleAtTop = !binding.consoleRecyclerView.canScrollVertically(-1)

                    return when (
                        TerminalGestureController.evaluateFling(
                            startX = start.rawX,
                            startY = start.rawY,
                            endX = e2.rawX,
                            endY = e2.rawY,
                            velocityX = velocityX,
                            velocityY = velocityY,
                            screenWidthPx = widthPx,
                            density = density,
                            isConsoleAtTop = isConsoleAtTop,
                        )
                    ) {
                        TerminalGestureAction.EXPAND_NOTIFICATIONS -> {
                            ImeBufferHelper.expandNotificationShade(this@MainActivity)
                            true
                        }

                        TerminalGestureAction.SWIPE_LEFT -> {
                            val cmd = prefs.swipeLeftCmd.trim()
                            if (cmd.isNotEmpty()) executeCommand(cmd)
                            cmd.isNotEmpty()
                        }

                        TerminalGestureAction.SWIPE_RIGHT -> {
                            val cmd = prefs.swipeRightCmd.trim()
                            if (cmd.isNotEmpty()) executeCommand(cmd)
                            cmd.isNotEmpty()
                        }

                        TerminalGestureAction.NONE -> false
                    }
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (
                        isTouchInsideView(e.rawX, e.rawY, binding.suggestionsBarContainer) ||
                        isTouchInsideView(e.rawX, e.rawY, binding.historyArrowsRow)
                    ) {
                        return false
                    }
                    focusInputAndShowKeyboard()
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (!TerminalGestureController.shouldTriggerLockOnDoubleTap(isImeVisible)) {
                        return false
                    }
                    if (
                        isTouchInsideView(e.rawX, e.rawY, binding.suggestionsBarContainer) ||
                        isTouchInsideView(e.rawX, e.rawY, binding.historyArrowsRow)
                    ) {
                        return false
                    }
                    onDoubleTapLockRequested()
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (
                        isTouchInsideView(e.rawX, e.rawY, binding.suggestionsBarContainer) ||
                        isTouchInsideView(e.rawX, e.rawY, binding.historyArrowsRow) ||
                        isTouchInsideView(e.rawX, e.rawY, binding.cmdInput)
                    ) {
                        return
                    }
                    showCanvasContextMenu()
                }
            },
        )
    }

    private fun setupFragmentListeners() {
        supportFragmentManager.setFragmentResultListener(
            ThemeDesignerDialogFragment.RESULT_KEY,
            this,
        ) { _, _ -> applyAppearance() }

        supportFragmentManager.setFragmentResultListener(
            FontPickerDialogFragment.RESULT_KEY,
            this,
        ) { _, _ -> applyAppearance() }

        supportFragmentManager.setFragmentResultListener(
            PrimarySuggestionsDialogFragment.RESULT_KEY,
            this,
        ) { _, _ ->
            lifecycleScope.launch {
                reloadPrimarySuggestions()
            }
        }
    }

    private fun observeAppState() {
        lifecycleScope.launch {
            appRepository.appsFlow.collect { apps ->
                currentApps = apps
                renderSuggestions(binding.cmdInput.text?.toString().orEmpty())
            }
        }

        lifecycleScope.launch {
            packageIndexManager.packageEvents.collect { eventMsg ->
                appendConsoleLine(eventMsg, ConsoleOutputMode.WARNING)
            }
        }

        val app = application as YantraApplication
        lifecycleScope.launch {
            app.contactsRepository.contactsFlow.collect { records ->
                if (app.contactsRepository.contactsFetched) {
                    contactsCache = records.map { it.displayName }
                    contactsFetched = true
                    renderSuggestions(binding.cmdInput.text?.toString().orEmpty())
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        lifecycleScope.launch {
            val pinned = withContext(Dispatchers.IO) {
                packageIndexManager.handleConfirmPinShortcut(intent)
            }
            if (pinned != null) {
                appendConsoleLine("Pinned PWA added: ${pinned.appLabel}", ConsoleOutputMode.SUCCESS)
            }
        }
    }

    internal fun submitCommandFromInput() {
        val raw = binding.cmdInput.text?.toString().orEmpty()
            .replace("\r", "")
            .replace("\n", "")
            .trim()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        suppressSuggestionWatcher = true
        ImeBufferHelper.clearComposingBuffer(binding.cmdInput, imm)
        suppressSuggestionWatcher = false
        historyRepository.resetCursor()

        if (prefs.hideKeyboardOnEnter) {
            imm?.hideSoftInputFromWindow(binding.cmdInput.windowToken, 0)
        }

        skipNextIdleChipReset = false
        renderSuggestions("")
        if (raw.isNotEmpty()) {
            executeCommand(raw)
        }
    }

    private fun executeCommand(rawCommand: String, bypassDedupe: Boolean = false) {
        val promptPrefix = buildPromptText()
        val previous = activeCommandJob
        activeCommandJob = lifecycleScope.launch {
            previous?.join()
            val ctx = buildCommandContext()
            var echoed = false
            var loadingLineId: Long? = null
            var loadingAnimJob: Job? = null

            val outcome = try {
                commandDispatcher.dispatch(
                    rawCommand = rawCommand,
                    ctx = ctx,
                    bypassDedupe = bypassDedupe,
                    onAcceptedForExecution = { ast ->
                        echoed = true
                        appendConsoleLine("$promptPrefix$rawCommand", ConsoleOutputMode.COMMAND_ECHO)
                        val baseLoading = ShiroLoadingIndicator.loadingBaseFor(ast)
                        if (baseLoading != null) {
                            val staticMode = prefs.disableBlinkingCursor
                            val initial = ShiroLoadingIndicator.formatFrame(baseLoading, 0, staticMode)
                            val (id, updated) = consoleBuffer.appendReturningId(
                                text = initial,
                                mode = ConsoleOutputMode.WARNING,
                                isItalic = true,
                            )
                            loadingLineId = id
                            submitConsoleSnapshot(updated)
                            if (!staticMode) {
                                loadingAnimJob = lifecycleScope.launch {
                                    var step = 1
                                    while (true) {
                                        delay(ShiroLoadingIndicator.FRAME_INTERVAL_MS)
                                        val frame = ShiroLoadingIndicator.formatFrame(baseLoading, step++, false)
                                        consoleAdapter.submitList(consoleBuffer.updateLineText(id, frame))
                                    }
                                }
                            }
                        }
                    },
                )
            } finally {
                loadingAnimJob?.cancel()
            }

            if (outcome == null) {
                val staleId = loadingLineId
                if (staleId != null) {
                    submitConsoleSnapshot(consoleBuffer.removeLine(staleId))
                }
                return@launch
            }

            if (outcome.clearConsole) {
                consoleAdapter.submitList(consoleBuffer.clear())
                return@launch
            }

            val targetId = loadingLineId
            if (targetId != null) {
                val replacementLines = outcome.lines.map { line ->
                    ConsoleLine(
                        id = 0L,
                        text = line.text,
                        mode = line.mode,
                        isItalic = line.isItalic,
                        isMarkdown = line.isMarkdown,
                    )
                }
                submitConsoleSnapshot(consoleBuffer.replaceLine(targetId, replacementLines))
            } else {
                if (!echoed) {
                    appendConsoleLine("$promptPrefix$rawCommand", ConsoleOutputMode.COMMAND_ECHO)
                }
                outcome.lines.forEach { line ->
                    appendConsoleLine(line.text, line.mode, line.isItalic, line.isMarkdown)
                }
            }
            if (!skipNextIdleChipReset && binding.cmdInput.text?.isEmpty() == true) {
                renderSuggestions("")
            }
            skipNextIdleChipReset = false
        }
    }

    internal fun executeNestedFromUi(rawCommand: String) {
        executeCommand(rawCommand, bypassDedupe = true)
    }

    internal fun focusInputAndShowKeyboard() {
        binding.cmdInput.requestFocus()
        binding.cmdInput.setSelection(binding.cmdInput.text?.length ?: 0)
        WindowInsetsControllerCompat(window, binding.cmdInput).show(WindowInsetsCompat.Type.ime())
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(binding.cmdInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun buildCommandContext(): CommandContext = CommandContext(
        context = this,
        activityProvider = { this },
        prefs = prefs,
        database = database,
        appRepository = appRepository,
        packageIndexManager = packageIndexManager,
        aliasManager = aliasManager,
        host = hostCallbacks,
    )

    internal fun handleSuggestionChipTapped(chip: SuggestionChip) {
        val currentText = binding.cmdInput.text?.toString().orEmpty()
        val nextText = SuggestionEngine.applySuggestionChip(currentText, chip)
        if (nextText == null) {
            appendConsoleLine(chip.displayLabel, ConsoleOutputMode.WARNING)
            return
        }

        val trimmed = nextText.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val shouldAutoExecute = when {
            chip.kind == SuggestionKind.PRIMARY && lower in UI_INSTANT_PRIMARY_COMMANDS -> true
            chip.isCompleteOnTap && chip.kind == SuggestionKind.PRIMARY && trimmed.contains(' ') -> true
            (chip.isCompleteOnTap || chip.kind == SuggestionKind.SECONDARY_APP) && prefs.autoExecuteSecondary -> true
            else -> false
        }

        if (shouldAutoExecute) {
            setInputTextSafely("")
            executeCommand(trimmed, bypassDedupe = true)
            return
        }

        setInputTextSafely(nextText)
        renderSuggestions(nextText)
    }

    private fun launchAppBlockInternal(app: AppBlock): Boolean {
        val la = getSystemService(LAUNCHER_APPS_SERVICE) as? LauncherApps
        val userHandle = packageIndexManager.resolveUserHandle(app.profileSerial)
        val launched = try {
            if (app.isPinnedShortcut && app.shortcutId.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && la != null) {
                la.startShortcut(app.packageName, app.shortcutId, null, null, userHandle)
                true
            } else if (la != null && app.activityName.isNotEmpty()) {
                la.startMainActivity(ComponentName(app.packageName, app.activityName), userHandle, null, null)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }

        val finalLaunched = if (launched) {
            true
        } else {
            val fallback = packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (fallback != null) {
                runCatching {
                    startActivity(fallback)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        }

        if (finalLaunched) {
            appRepository.recordLaunchOptimistic(app, prefs.appSortMode)
        }
        return finalLaunched
    }

    private fun setInputTextSafely(text: String) {
        suppressSuggestionWatcher = true
        binding.cmdInput.setText(text)
        binding.cmdInput.setSelection(text.length)
        suppressSuggestionWatcher = false
        renderSuggestions(text)
    }

    private fun renderSuggestions(currentInput: String) {
        val chips = SuggestionEngine.computeSuggestions(
            input = currentInput,
            primaryItems = primarySuggestions,
            apps = currentApps,
            contacts = contactsCache,
            contactsFetched = contactsFetched,
        )
        resetSuggestionsScrollToLeft()
        suggestionAdapter.submitList(chips) {
            resetSuggestionsScrollToLeft()
        }
    }

    private fun resetSuggestionsScrollToLeft() {
        binding.suggestionsRecyclerView.stopScroll()
        (binding.suggestionsRecyclerView.layoutManager as? LinearLayoutManager)
            ?.scrollToPositionWithOffset(0, 0)
            ?: binding.suggestionsRecyclerView.scrollToPosition(0)
    }

    private suspend fun reloadPrimarySuggestions() {
        primarySuggestions = withContext(Dispatchers.IO) {
            database.primarySuggestionDao().getAll()
        }
        renderSuggestions(binding.cmdInput.text?.toString().orEmpty())
    }

    private fun appendWelcomeBanner() {
        if (bannerAddedThisSession || consoleBuffer.size() > 0) return
        bannerAddedThisSession = true
        submitConsoleSnapshot(
            consoleBuffer.appendBanner(
                title = "Shiro CLI v${BuildConfig.VERSION_NAME}",
                subtitle = "Type 'help', 'shiro', or tap a chip below.",
            ),
        )
    }

    private fun appendConsoleLine(
        text: String,
        mode: Int,
        isItalic: Boolean = false,
        isMarkdown: Boolean = false,
    ) {
        submitConsoleSnapshot(
            consoleBuffer.append(text, mode, isItalic = isItalic, isMarkdown = isMarkdown),
        )
    }

    private fun submitConsoleSnapshot(updated: List<ConsoleLine>) {
        consoleAdapter.submitList(updated) {
            if (!prefs.autoScrollOnOutput) return@submitList
            val targetIdx = updated.lastIndex
            if (targetIdx >= 0) {
                binding.consoleRecyclerView.post {
                    if (prefs.disableBlinkingCursor) {
                        binding.consoleRecyclerView.scrollToPosition(targetIdx)
                    } else {
                        binding.consoleRecyclerView.smoothScrollToPosition(targetIdx)
                    }
                }
            }
        }
    }

    internal fun applyAppearance() {
        resolvedTheme = ThemeRegistry.resolveActivePalette(prefs)
        if (prefs.privacyShieldEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        applyFullscreenFlag()

        if (prefs.useSystemWallpaper) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            binding.rootCanvas.setBackgroundColor(Color.TRANSPARENT)
            binding.wallpaperScrim.visibility = View.VISIBLE
            val scrimColor = if (resolvedTheme.palette.isDark) {
                Color.argb(115, 0, 0, 0)
            } else {
                Color.argb(153, 255, 255, 255)
            }
            binding.wallpaperScrim.setBackgroundColor(scrimColor)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            binding.rootCanvas.setBackgroundColor(resolvedTheme.background)
            binding.wallpaperScrim.visibility = View.GONE
        }

        @Suppress("DEPRECATION")
        window.statusBarColor = resolvedTheme.background
        @Suppress("DEPRECATION")
        window.navigationBarColor = resolvedTheme.background

        val controller = WindowCompat.getInsetsController(window, binding.rootCanvas)
        val lightSystemBars = !resolvedTheme.palette.isDark
        controller.isAppearanceLightStatusBars = lightSystemBars
        controller.isAppearanceLightNavigationBars = lightSystemBars

        binding.promptText.text = buildPromptText()
        binding.promptText.setTextColor(resolvedTheme.promptAccent)
        binding.cmdInput.setTextColor(resolvedTheme.promptAccent)
        binding.cmdInput.setHintTextColor(resolvedTheme.suggestionsText)
        binding.einkStaticCursor.setBackgroundColor(resolvedTheme.promptAccent)

        applyCursorAndEinkBehavior()
        applyArrowKeyConfiguration()
        applyShiroCornerConfig()
        binding.suggestionsBarContainer.setBackgroundColor(resolvedTheme.background)

        val fontSizeSp = prefs.fontSize.toFloat()
        applyTypography(FontManager.getDefaultTypeface(this), fontSizeSp)
        FontManager.resolveTypefaceAsync(this, prefs.font) { loaded ->
            applyTypography(loaded, fontSizeSp)
        }
    }

    private fun applyCursorAndEinkBehavior() {
        val density = resources.displayMetrics.density
        val cursorWidthPx = (5.5f * density).roundToInt().coerceAtLeast(6)
        val cursorHeightPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            prefs.fontSize * 1.25f,
            resources.displayMetrics,
        ).roundToInt().coerceAtLeast((18f * density).roundToInt())

        if (prefs.disableBlinkingCursor) {
            binding.cmdInput.isCursorVisible = false
            binding.consoleRecyclerView.itemAnimator = null
            binding.einkStaticCursor.layoutParams = binding.einkStaticCursor.layoutParams.apply {
                width = cursorWidthPx
                height = cursorHeightPx
            }
            updateStaticEinkCursorVisibility(binding.cmdInput.hasFocus())
        } else {
            binding.cmdInput.isCursorVisible = true
            binding.einkStaticCursor.visibility = View.GONE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cursorDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setSize(cursorWidthPx, cursorHeightPx)
                    setColor(resolvedTheme.promptAccent)
                }
                binding.cmdInput.textCursorDrawable = cursorDrawable
            }
        }
    }

    private fun updateStaticEinkCursorVisibility(hasFocus: Boolean) {
        binding.einkStaticCursor.visibility =
            if (prefs.disableBlinkingCursor && hasFocus) View.VISIBLE else View.GONE
    }

    private fun applyArrowKeyConfiguration() {
        val visible = prefs.showArrowKeys
        val visibility = if (visible) View.VISIBLE else View.GONE
        binding.historyArrowsRow.visibility = visibility
        binding.upBtn.setTextColor(resolvedTheme.promptAccent)
        binding.downBtn.setTextColor(resolvedTheme.promptAccent)

        val sizePx = (prefs.arrowKeysSize.coerceIn(32, 72) * resources.displayMetrics.density).roundToInt()
        listOf(binding.upBtn, binding.downBtn).forEach { btn ->
            val lp = btn.layoutParams
            lp.width = sizePx
            lp.height = sizePx
            btn.layoutParams = lp
        }
    }

    private fun applyTypography(typeface: Typeface, fontSizeSp: Float) {
        activeTypeface = typeface
        binding.promptText.typeface = typeface
        binding.cmdInput.typeface = typeface
        binding.promptText.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
        binding.cmdInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
        consoleAdapter.updateAppearance(resolvedTheme, typeface, fontSizeSp, newStaticMode = prefs.disableBlinkingCursor)
        suggestionAdapter.updateAppearance(resolvedTheme, typeface)
    }

    private fun applyFullscreenFlag() {
        val controller = WindowCompat.getInsetsController(window, binding.rootCanvas)
        if (prefs.fullScreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun buildPromptText(): String {
        val prefix = prefs.userNamePrefix
        val cwdPart = if (prefs.showCwdInPrompt) " ${currentDir.absolutePath}" else ""
        return "$prefix$${prefs.username}$cwdPart> "
    }

    private fun showCanvasContextMenu() {
        val rows = listOf(
            DialogThemeStyler.ChooserRow("Settings Hub", "Prompt, gestures, Shiro corner & system", "SCR-03", ContextCompat.getDrawable(this, R.drawable.ic_shiro_chevron)),
            DialogThemeStyler.ChooserRow("Themes & Swatches", "19 palettes + Custom 8-slot designer", "SCR-04", ContextCompat.getDrawable(this, R.drawable.ic_shiro_palette)),
            DialogThemeStyler.ChooserRow("Fonts & Typography", "Source Code Pro, Google Fonts, .ttf import", "SCR-06", ContextCompat.getDrawable(this, R.drawable.ic_shiro_font)),
            DialogThemeStyler.ChooserRow("Wallpaper & Background", "Gallery crop, random or solid canvas", "SCR-08", ContextCompat.getDrawable(this, R.drawable.ic_shiro_wallpaper)),
            DialogThemeStyler.ChooserRow("Primary Suggestions", "Reorder and curate top command chips", "SCR-05", ContextCompat.getDrawable(this, R.drawable.ic_shiro_chevron)),
            DialogThemeStyler.ChooserRow("BYOK AI Config", "OpenAI, Gemini, DeepSeek & local keys", "SCR-11", ContextCompat.getDrawable(this, R.drawable.ic_shiro_ai)),
            DialogThemeStyler.ChooserRow("Lua Scripts & Init", "Sandboxed init & custom Lua automation", "SCR-10", ContextCompat.getDrawable(this, R.drawable.ic_shiro_code)),
            DialogThemeStyler.ChooserRow("Permissions & Screen Lock", "Runtime permissions, Usage & Accessibility", "SCR-12", ContextCompat.getDrawable(this, R.drawable.ic_shiro_shield)),
            DialogThemeStyler.ChooserRow("Encrypted Backup", "PBKDF2 + AES-GCM .shirobak snapshot", "SCR-13", ContextCompat.getDrawable(this, R.drawable.ic_shiro_backup)),
            DialogThemeStyler.ChooserRow("Clear Console", "Wipe current terminal scrollback buffer"),
        )
        DialogThemeStyler.showActionChooserModal(
            context = this,
            title = getString(R.string.shiro_menu_title),
            subtitle = "Quick launcher tools & configuration",
            rows = rows,
            accentColor = resolvedTheme.promptAccent,
            onSelected = { which ->
                when (which) {
                    0 -> runShieldProtectedAction("Settings Hub") {
                        startActivity(SettingsActivity.createIntent(this))
                    }
                    1 -> ThemeBrowserDialogFragment().show(supportFragmentManager, ThemeBrowserDialogFragment.TAG)
                    2 -> FontPickerDialogFragment().show(supportFragmentManager, FontPickerDialogFragment.TAG)
                    3 -> startActivity(WallpaperCropActivity.createIntent(this, "menu"))
                    4 -> openPrimarySuggestionsDialog()
                    5 -> runShieldProtectedAction("BYOK AI Key Config") {
                        AiConfigDialogFragment().show(supportFragmentManager, AiConfigDialogFragment.TAG)
                    }
                    6 -> runShieldProtectedAction("Lua Scripts & Init") {
                        ScriptEditorDialogFragment.newInstance().show(supportFragmentManager, ScriptEditorDialogFragment.TAG)
                    }
                    7 -> runShieldProtectedAction("Permissions & Lock") {
                        startActivity(PermissionsActivity.createIntent(this))
                    }
                    8 -> runShieldProtectedAction("Encrypted Backup") {
                        BackupDialogFragment().show(supportFragmentManager, BackupDialogFragment.TAG)
                    }
                    9 -> consoleAdapter.submitList(consoleBuffer.clear())
                }
            },
        )
    }

    private fun runShieldProtectedAction(label: String, action: () -> Unit) {
        if (!prefs.privacyShieldEnabled) {
            action()
            return
        }
        com.coderGtm.yantra.commands.core.AppLockGate.requestActionVerification(
            activity = this,
            prefs = prefs,
            title = label,
            subtitle = "Privacy Shield active — verify identity",
            allowUnsecuredIfUnconfigured = false,
            onAuthorized = action,
            onDenied = {
                appendConsoleLine("Verification canceled for $label.", ConsoleOutputMode.WARNING)
            },
        )
    }

    private fun openPrimarySuggestionsDialog() {
        PrimarySuggestionsDialogFragment().show(
            supportFragmentManager,
            PrimarySuggestionsDialogFragment.TAG,
        )
    }

    private fun onDoubleTapLockRequested(): Boolean {
        val locked = ShiroAccessibilityService.requestScreenLock()
        if (!locked) {
            appendConsoleLine(
                "Screen Lock requires Shiro Accessibility Service. Enable it in Permissions (SCR-12).",
                ConsoleOutputMode.WARNING,
            )
        }
        return locked
    }

    private fun isTouchInsideView(rawX: Float, rawY: Float, view: View): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val x = rawX.toInt()
        val y = rawY.toInt()
        return x in location[0]..(location[0] + view.width) &&
            y in location[1]..(location[1] + view.height)
    }

    private fun showAppDisambiguationDialog(
        actionName: String,
        matches: List<AppBlock>,
        onSelected: (AppBlock) -> Unit,
    ) {
        val rows = matches.map { item ->
            val iconDrawable = runCatching { packageManager.getApplicationIcon(item.packageName) }.getOrNull()
                ?: ContextCompat.getDrawable(this, R.drawable.ic_shiro_banner)
            val badge = buildString {
                if (item.isPinnedShortcut) append("PWA ")
                if (item.isWorkProfile) append("Work ")
                if (item.isPrivateSpace) append("Private ")
                if (item.isCloneProfile) append("Clone ")
            }.trim().ifEmpty { null }
            DialogThemeStyler.ChooserRow(
                title = item.appLabel,
                subtitle = item.packageName,
                badge = badge,
                iconDrawable = iconDrawable,
                isMonoSubtitle = true,
            )
        }
        DialogThemeStyler.showActionChooserModal(
            context = this,
            title = "Choose App",
            subtitle = "Multiple apps match for '$actionName'",
            rows = rows,
            accentColor = resolvedTheme.promptAccent,
            onSelected = { idx -> onSelected(matches[idx]) },
        )
    }

    private fun showContactDisambiguationDialog(
        actionName: String,
        matches: List<ContactChoice>,
        onSelected: (ContactChoice) -> Unit,
        onCancelled: () -> Unit,
    ) {
        val rows = matches.map { c ->
            DialogThemeStyler.ChooserRow(
                title = c.displayName,
                subtitle = c.phoneNumber,
                badge = c.phoneLabel,
                isMonoSubtitle = true,
            )
        }
        DialogThemeStyler.showActionChooserModal(
            context = this,
            title = "Select Contact",
            subtitle = "Confirm recipient for '$actionName'",
            rows = rows,
            accentColor = resolvedTheme.promptAccent,
            cancelLabel = "Cancel",
            onSelected = { idx -> onSelected(matches[idx]) },
            onCancelled = onCancelled,
        )
    }

    private fun setupInPlaceOverlays() {
        binding.shiroLiveStage.audioPool = shiroAudioPool
        binding.shiroCornerPerch.onPuppyTapped = { triggerDirectCornerPet() }
        binding.matrixExitPill.setOnClickListener { exitMatrixTakeover() }
        binding.matrixSoundPill.setOnClickListener {
            prefs.matrixMuted = !prefs.matrixMuted
            matrixAudioEngine.setMuted(prefs.matrixMuted)
            updateMatrixSoundPillUi()
        }
    }

    private fun updateMatrixSoundPillUi() {
        binding.matrixSoundPill.text = if (prefs.matrixMuted) "Sound: OFF" else "Sound: ON"
    }

    private fun applyShiroCornerConfig() {
        val density = resources.displayMetrics.density
        val topPad = if (prefs.showShiroCorner) (52f * density).roundToInt() else (10f * density).roundToInt()
        val hPad = (14f * density).roundToInt()
        binding.consoleRecyclerView.setPadding(hPad, topPad, hPad, (2f * density).roundToInt())
        binding.shiroCornerPerch.staticMode = prefs.disableBlinkingCursor
        binding.shiroLiveStage.staticMode = prefs.disableBlinkingCursor
        if (!prefs.showShiroCorner) {
            binding.shiroCornerPerch.visibility = View.GONE
        } else if (!isMatrixTakeoverActive() && !binding.shiroLiveStage.isChoreographing) {
            binding.shiroCornerPerch.visibility = View.VISIBLE
        }
    }

    private fun triggerDirectCornerPet() {
        val pets = prefs.incrementShiroPetCount()
        triggerShiroInPlace("pet", petCount = pets)
    }

    private fun triggerShiroInPlace(mode: String, petCount: Int = 0, speechLine: String = "") {
        val resolvedMode = when (mode.lowercase(Locale.ROOT)) {
            "pet" -> ShiroLiveStageView.InteractionMode.PET
            "walk" -> ShiroLiveStageView.InteractionMode.WALK
            "cottonball", "watagashi" -> ShiroLiveStageView.InteractionMode.COTTONBALL
            else -> ShiroLiveStageView.InteractionMode.WOOF
        }
        if (resolvedMode == ShiroLiveStageView.InteractionMode.PET && petCount > 0 && petCount % 5 == 0) {
            ShiroKonfetti.burstCelebration(binding.mainKonfettiView)
        }

        val rootLoc = IntArray(2)
        val perchLoc = IntArray(2)
        binding.rootCanvas.getLocationInWindow(rootLoc)
        binding.shiroCornerPerch.getLocationInWindow(perchLoc)
        val fallbackSizePx = (40f * resources.displayMetrics.density)
        val perchSize = if (binding.shiroCornerPerch.width > 0) binding.shiroCornerPerch.width.toFloat() else fallbackSizePx
        val cx = if (binding.shiroCornerPerch.width > 0) {
            (perchLoc[0] - rootLoc[0]) + perchSize * 0.5f
        } else {
            (32f * resources.displayMetrics.density)
        }
        val cy = if (binding.shiroCornerPerch.height > 0) {
            (perchLoc[1] - rootLoc[1]) + binding.shiroCornerPerch.height * 0.5f
        } else {
            (26f * resources.displayMetrics.density)
        }

        if (prefs.showShiroCorner) {
            binding.shiroCornerPerch.visibility = View.INVISIBLE
        }
        binding.shiroLiveStage.triggerInteraction(
            mode = resolvedMode,
            perchCx = cx,
            perchCy = cy,
            perchSizePx = perchSize,
            petCount = petCount,
            speechLine = speechLine,
            onFinished = {
                if (prefs.showShiroCorner && !isMatrixTakeoverActive()) {
                    binding.shiroCornerPerch.visibility = View.VISIBLE
                }
            },
        )
    }

    internal fun isMatrixTakeoverActive(): Boolean =
        binding.matrixTakeoverLayer.visibility == View.VISIBLE

    private fun launchInPlaceMatrixTakeover() {
        val snapshot = captureTerminalSnapshot()
        // Hide terminal views and keyboard on the exact same frame as MatrixTakeoverLayer becomes visible
        binding.matrixTakeoverLayer.visibility = View.VISIBLE
        binding.matrixPillBar.alpha = 0f
        updateMatrixSoundPillUi()
        binding.matrixTakeoverView.startTakeover(snapshot, isStaticMode = prefs.disableBlinkingCursor)

        binding.consoleRecyclerView.visibility = View.INVISIBLE
        binding.promptRow.visibility = View.INVISIBLE
        binding.historyArrowsRow.visibility = View.INVISIBLE
        binding.suggestionsBarContainer.visibility = View.INVISIBLE
        binding.shiroCornerPerch.visibility = View.INVISIBLE

        val imm = getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(binding.cmdInput.windowToken, 0)

        ShiroSoundEngine.triggerHaptic(this, 36L, 210)
        matrixAudioEngine.start(prefs.matrixMuted)
        matrixBackCallback.isEnabled = true

        matrixPillRevealJob?.cancel()
        matrixPillRevealJob = lifecycleScope.launch {
            delay(900L)
            if (isMatrixTakeoverActive()) {
                binding.matrixPillBar.animate().alpha(1f).setDuration(260L).start()
            }
        }
    }

    internal fun exitMatrixTakeover() {
        matrixPillRevealJob?.cancel()
        matrixAudioEngine.stop()
        binding.matrixTakeoverView.stopTakeover()
        binding.matrixTakeoverLayer.visibility = View.GONE
        matrixBackCallback.isEnabled = false

        binding.consoleRecyclerView.visibility = View.VISIBLE
        binding.promptRow.visibility = View.VISIBLE
        applyArrowKeyConfiguration()
        binding.suggestionsBarContainer.visibility = View.VISIBLE
        if (prefs.showShiroCorner) {
            binding.shiroCornerPerch.visibility = View.VISIBLE
        }
    }

    internal fun captureTerminalSnapshot(): List<MatrixTakeoverView.SnapshotLine> {
        val out = mutableListOf<MatrixTakeoverView.SnapshotLine>()
        val rootLoc = IntArray(2)
        binding.rootCanvas.getLocationInWindow(rootLoc)

        fun collectTextView(tv: TextView) {
            if (tv.visibility != View.VISIBLE || tv.width <= 0) return
            val str = tv.text?.toString().orEmpty()
            if (str.isEmpty()) return
            val tvLoc = IntArray(2)
            tv.getLocationInWindow(tvLoc)
            val originX = (tvLoc[0] - rootLoc[0] + tv.totalPaddingLeft).toFloat()
            val originY = (tvLoc[1] - rootLoc[1] + tv.totalPaddingTop).toFloat()
            val layout = tv.layout
            val tf = tv.typeface ?: activeTypeface
            if (layout != null && layout.lineCount > 0) {
                for (lineIdx in 0 until layout.lineCount) {
                    val start = layout.getLineStart(lineIdx)
                    val end = layout.getLineEnd(lineIdx).coerceAtMost(str.length)
                    if (end <= start) continue
                    val lineStr = str.substring(start, end).trimEnd('\n', '\r')
                    if (lineStr.isNotEmpty()) {
                        out.add(
                            MatrixTakeoverView.SnapshotLine(
                                text = lineStr,
                                xPx = originX + layout.getLineLeft(lineIdx),
                                baselineYPx = originY + layout.getLineBaseline(lineIdx),
                                textSizePx = tv.textSize,
                                color = tv.currentTextColor,
                                typeface = tf,
                            ),
                        )
                    }
                }
            } else {
                val baseline = tv.baseline.takeIf { it > 0 }?.toFloat() ?: tv.textSize
                out.add(
                    MatrixTakeoverView.SnapshotLine(
                        text = str,
                        xPx = (tvLoc[0] - rootLoc[0] + tv.paddingLeft).toFloat(),
                        baselineYPx = (tvLoc[1] - rootLoc[1]).toFloat() + baseline,
                        textSizePx = tv.textSize,
                        color = tv.currentTextColor,
                        typeface = tf,
                    ),
                )
            }
        }

        for (i in 0 until binding.consoleRecyclerView.childCount) {
            val child = binding.consoleRecyclerView.getChildAt(i) ?: continue
            child.findViewById<TextView>(R.id.consoleLineText)?.let(::collectTextView)
            child.findViewById<TextView>(R.id.bannerTitleText)?.let(::collectTextView)
            child.findViewById<TextView>(R.id.bannerSubtitleText)?.let(::collectTextView)
        }
        collectTextView(binding.promptText)
        collectTextView(binding.cmdInput)
        return out
    }

    companion object {
        private const val SUGGESTION_DEBOUNCE_MS = 25L
        private val UI_INSTANT_PRIMARY_COMMANDS = setOf("themes", "fonts", "suggestions", "help", "settings", "clear", "todo", "play")
    }
}
