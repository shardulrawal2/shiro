package com.coderGtm.yantra.commands

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.apps.AppRepository
import com.coderGtm.yantra.apps.PackageIndexManager
import com.coderGtm.yantra.commands.AliasManager
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHostCallbacks
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.commands.ext.BoredService
import com.coderGtm.yantra.commands.ext.DictionaryService
import com.coderGtm.yantra.commands.ext.QuoteService
import com.coderGtm.yantra.commands.ext.SpeedtestCommand
import com.coderGtm.yantra.commands.ext.TranslateService
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.network.TokenBucketRateLimiter
import com.coderGtm.yantra.prefs.YantraPrefs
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebKnowledgeApiTest {

    private lateinit var db: YantraDatabase
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private var nowMs = 2_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = YantraDatabase.createInMemory(context)
        server = MockWebServer()
        server.start()
        client = OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    @Test
    fun `dict hits 7-day api_cache on repeat lookup and maps 404 cleanly`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"word":"shiro","phonetic":"/ʃiːroʊ/","meanings":[{"partOfSpeech":"noun","definitions":[{"definition":"White puppy companion."}]}]}]""",
            ),
        )
        val service = DictionaryService(
            apiCacheDao = db.apiCacheDao(),
            client = client,
            rateLimiter = TokenBucketRateLimiter(10) { nowMs },
            baseUrl = server.url("/entries/en/").toString(),
            clockMs = { nowMs },
        )

        val first = service.lookup("shiro") as DictionaryService.DictResult.Found
        assertFalse(first.fromCache)
        assertTrue(first.lines.any { it.contains("White puppy companion.") })
        assertEquals(1, server.requestCount)

        nowMs += 3L * 24L * 3600L * 1000L // Within 7 days
        val cached = service.lookup("shiro") as DictionaryService.DictResult.Found
        assertTrue(cached.fromCache)
        assertEquals(1, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"title":"No Definitions Found"}"""))
        val notFound = service.lookup("zzzznotaword") as DictionaryService.DictResult.NotFound
        assertTrue(notFound.message.contains("No Definitions Found"))
    }

    @Test
    fun `translate defaults to keyless MyMemory GET and supports LibreTranslate POST`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"responseData":{"translatedText":"Hola mundo"},"responseStatus":200}""",
            ),
        )
        val service = TranslateService(
            client = client,
            myMemoryUrl = server.url("/get").toString(),
        )

        val myMemoryRes = service.translate("es", "Hello world")
        assertTrue(myMemoryRes.isSuccess)
        assertEquals("Hola mundo", myMemoryRes.getOrNull())
        val req1 = server.takeRequest()
        assertEquals("GET", req1.method)
        assertTrue(req1.path!!.contains("langpair=en%7Ces"))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"translatedText":"Bonjour"}"""),
        )
        val libreRes = service.translate(
            targetLang = "fr",
            text = "Hello",
            sourceLang = "auto",
            customLibreEndpoint = server.url("/translate").toString(),
        )
        assertTrue(libreRes.isSuccess)
        assertEquals("Bonjour", libreRes.getOrNull())
        val req2 = server.takeRequest()
        assertEquals("POST", req2.method)
    }

    @Test
    fun `bored uses appbrewery primary endpoint and falls back to 20 offline items on failure`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"activity":"Learn origami cranes","type":"diy","participants":1}""",
            ),
        )
        val service = BoredService(
            client = client,
            rateLimiter = TokenBucketRateLimiter(10) { nowMs },
            endpointUrl = server.url("/random").toString(),
        )

        val online = service.getRandomActivity()
        assertFalse(online.fromOfflineFallback)
        assertEquals("Learn origami cranes", online.activity)

        server.shutdown()
        val offline = service.getRandomActivity()
        assertTrue(offline.fromOfflineFallback)
        assertTrue(BoredService.OFFLINE_ACTIVITIES.any { it.first == offline.activity })
        assertEquals(20, BoredService.OFFLINE_ACTIVITIES.size)
    }

    @Test
    fun `quote fetches zenquotes batch caches 6h rotates unseen and falls back cleanly`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"q":"Simplicity scales.","a":"Shiro"},{"q":"Build things that last.","a":"Marcus"}]""",
            ),
        )
        val service = QuoteService(
            client = client,
            rateLimiter = TokenBucketRateLimiter(10) { nowMs },
            apiCacheDao = db.apiCacheDao(),
            batchEndpointUrl = server.url("/api/quotes").toString(),
            randomEndpointUrl = server.url("/api/random").toString(),
            clockMs = { nowMs },
            randomPicker = { 0 },
        )

        val first = service.getRandomQuote()
        assertFalse(first.fromOfflineFallback)
        assertEquals("zenquotes.io", first.source)
        assertEquals("Simplicity scales.", first.quote)
        assertEquals("Shiro", first.author)

        // Second call pops unseen quote without making another HTTP call
        val second = service.getRandomQuote()
        assertFalse(second.fromOfflineFallback)
        assertEquals("Build things that last.", second.quote)
        assertEquals(1, server.requestCount)
        assertTrue(db.apiCacheDao().getFresh(QuoteService.CACHE_KEY_BATCH, nowMs) != null)

        // Expire cache + fail batch -> fallback to /api/random
        nowMs += QuoteService.SIX_HOURS_MS + 1000L
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"q":"Random wisdom wins.","a":"Seneca"}]""",
            ),
        )
        val randomOnline = service.getRandomQuote()
        assertFalse(randomOnline.fromOfflineFallback)
        assertEquals("Random wisdom wins.", randomOnline.quote)

        // Server shutdown -> fallback to 20 offline quotes
        nowMs += QuoteService.SIX_HOURS_MS + 1000L
        server.shutdown()
        val offline = service.getRandomQuote()
        assertTrue(offline.fromOfflineFallback)
        assertEquals("offline", offline.source)
        assertEquals(20, QuoteService.OFFLINE_QUOTES.size)
        assertTrue(QuoteService.OFFLINE_QUOTES.any { it.first == offline.quote })
    }

    @Test
    fun `speedtest computes Mbps against MockWebServer and handles timeout cleanly`() = runBlocking {
        val payload = ByteArray(64 * 1024) { 0x5A }
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(payload)))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = YantraPrefs(context).apply { resetToDefaults() }
        val appRepo = AppRepository(db.appDao(), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val aliasMgr = AliasManager(db.aliasDao())
        val dummyHost = object : CommandHostCallbacks {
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
        }
        val cmdCtx = CommandContext(
            context = context,
            activityProvider = { null },
            prefs = prefs,
            database = db,
            appRepository = appRepo,
            packageIndexManager = PackageIndexManager(context, appRepo, prefs),
            aliasManager = aliasMgr,
            host = dummyHost,
        )

        val speedCmd = SpeedtestCommand(client = client, probeUrl = server.url("/__down?bytes=5000000").toString())
        val ast = ParsedCommandAST("speedtest", "speedtest", "speedtest", emptyMap(), emptyList(), "")
        val okRes = speedCmd.execute(cmdCtx, ast)
        assertEquals(0, okRes.exitCode)
        assertTrue(okRes.lines.first().text.contains("Download:"))
        assertTrue(okRes.lines.first().text.contains("Mbps"))

        server.enqueue(MockResponse().setBodyDelay(2500, TimeUnit.MILLISECONDS).setBody("late"))
        val timeoutRes = speedCmd.execute(cmdCtx, ast)
        assertEquals(1, timeoutRes.exitCode)
        assertTrue(timeoutRes.lines.first().text.contains("timed out") || timeoutRes.lines.first().text.contains("failed"))
    }
}
