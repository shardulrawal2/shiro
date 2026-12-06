package com.coderGtm.yantra

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.coderGtm.yantra.ai.AiClient
import com.coderGtm.yantra.ai.AiKeyStorage
import com.coderGtm.yantra.ai.EncryptedAiKeyStore
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.AliasManager
import com.coderGtm.yantra.commands.CommandDispatcher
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
import com.coderGtm.yantra.easter.EasterCommands
import com.coderGtm.yantra.easter.InlineMiniGameSession
import com.yalantis.ucrop.UCropActivity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.lua.InitRunner
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class YantraApplication : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var prefs: YantraPrefs
        private set

    lateinit var database: YantraDatabase
        private set

    lateinit var historyRepository: HistoryRepository
        private set

    lateinit var appRepository: AppRepository
        private set

    lateinit var packageIndexManager: PackageIndexManager
        private set

    lateinit var aliasManager: AliasManager
        private set

    lateinit var weatherService: WeatherService
        private set

    lateinit var contactsRepository: ContactsRepository
        private set

    lateinit var dictionaryService: DictionaryService
        private set

    lateinit var translateService: TranslateService
        private set

    lateinit var quoteService: QuoteService
        private set

    lateinit var boredService: BoredService
        private set

    lateinit var aiKeyStore: AiKeyStorage
        private set

    lateinit var aiClient: AiClient
        private set

    lateinit var initRunner: InitRunner
        private set

    lateinit var miniGameSession: InlineMiniGameSession
        private set

    lateinit var commandDispatcher: CommandDispatcher
        private set

    override fun onCreate() {
        super.onCreate()
        LocalCrashHandler.install(this)
        registerUCropInsetsGuard()
        prefs = YantraPrefs(this)
        database = YantraDatabase.getInstance(this)
        historyRepository = HistoryRepository(database.commandHistoryDao())
        appRepository = AppRepository(database.appDao(), appScope)
        aliasManager = AliasManager(database.aliasDao())
        weatherService = WeatherService(database.apiCacheDao())
        contactsRepository = ContactsRepository(this, appScope)
        dictionaryService = DictionaryService(database.apiCacheDao())
        translateService = TranslateService()
        quoteService = QuoteService()
        boredService = BoredService()
        aiKeyStore = EncryptedAiKeyStore(this)
        aiClient = AiClient(aiKeyStore)
        initRunner = InitRunner(database.userScriptDao(), prefs)
        miniGameSession = InlineMiniGameSession()

        commandDispatcher = CommandDispatcher(prefs, historyRepository, aliasManager).apply {
            miniGameSession = this@YantraApplication.miniGameSession
            registerAll(CoreCommands.buildAll({ this }, weatherService))
            registerAll(
                ExtendedCommands.buildAll(
                    dispatcherProvider = { this },
                    contactsRepository = contactsRepository,
                    dictionaryService = dictionaryService,
                    translateService = translateService,
                    quoteService = quoteService,
                    boredService = boredService,
                ),
            )
            registerAll(ProCommands.buildAll(aiClient, initRunner))
            registerAll(EasterCommands.buildAll(this@YantraApplication.miniGameSession))
        }

        packageIndexManager = PackageIndexManager(this, appRepository, prefs, appScope).also {
            it.registerCallbacks()
            it.refreshIndexAsync()
        }
    }

    /**
     * Ensures UCropActivity respects Android 15 edge-to-edge system bar insets while keeping
     * its manifest theme set to Theme.AppCompat.NoActionBar.
     */
    private fun registerUCropInsetsGuard() {
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    if (activity is UCropActivity) {
                        val content = activity.findViewById<View>(android.R.id.content) ?: return
                        content.setBackgroundColor(0xFF000000.toInt())
                        ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
                            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                            insets
                        }
                        ViewCompat.requestApplyInsets(content)
                    }
                }

                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }
}
