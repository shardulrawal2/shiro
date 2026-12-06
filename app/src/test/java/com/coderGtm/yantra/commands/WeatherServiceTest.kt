package com.coderGtm.yantra.commands

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.commands.core.WeatherQuery
import com.coderGtm.yantra.commands.core.WeatherService
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.network.TokenBucketRateLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeatherServiceTest {

    private lateinit var db: YantraDatabase
    private lateinit var server: MockWebServer
    private lateinit var fastClient: OkHttpClient
    private var nowMs = 1_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = YantraDatabase.createInMemory(context)
        server = MockWebServer()
        server.start()
        fastClient = OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun buildService(apiKey: String = "test_key"): WeatherService {
        return WeatherService(
            apiCacheDao = db.apiCacheDao(),
            client = fastClient,
            rateLimiter = TokenBucketRateLimiter(10) { nowMs },
            apiKeyProvider = { apiKey },
            weatherApiUrl = server.url("/v1/current.json").toString(),
            openMeteoGeoUrl = server.url("/v1/search").toString(),
            openMeteoForecastUrl = server.url("/v1/forecast").toString(),
            ipGeoUrl = server.url("/ip").toString(),
            clockMs = { nowMs },
        )
    }

    @Test
    fun `weatherApi 200 OK formats details and AQI and hits 15-min cache`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "location": {"name": "Chennai", "country": "India"},
                  "current": {
                    "temp_c": 27.4, "temp_f": 81.3,
                    "condition": {"text": "Partly cloudy"},
                    "wind_kph": 14.4, "humidity": 76,
                    "feelslike_c": 30.8, "feelslike_f": 87.4,
                    "uv": 1.0,
                    "air_quality": {"us-epa-index": 2, "pm2_5": 18.4}
                  }
                }
                """.trimIndent(),
            ),
        )

        val service = buildService(apiKey = "valid_key")
        val query = WeatherQuery("Chennai", includeAqi = true, detailed = true, fahrenheit = false)
        val first = service.fetchWeather(query) as WeatherService.FetchOutcome.Success

        assertFalse(first.result.fromCache)
        val joined = first.result.lines.joinToString("\n")
        assertTrue(joined.contains("Chennai, India"))
        assertTrue(joined.contains("27.4°C"))
        assertTrue(joined.contains("AQI (US EPA): 2"))
        assertEquals(1, server.requestCount)

        nowMs += 60_000L // Within 15 min TTL
        val cached = service.fetchWeather(query) as WeatherService.FetchOutcome.Success
        assertTrue(cached.result.fromCache)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `weatherApi maps 400 location not found, 401 invalid key, and 403 quota cleanly`() = runBlocking {
        val service = buildService(apiKey = "bad_key")

        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":1006,"message":"No matching location found."}}"""))
        val r400 = service.fetchWeather(WeatherQuery("NowhereCity", false, false, false)) as WeatherService.FetchOutcome.Failure
        assertEquals("Location not found", r400.message)

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":2006,"message":"API key provided is invalid."}}"""))
        val r401 = service.fetchWeather(WeatherQuery("London", false, false, false)) as WeatherService.FetchOutcome.Failure
        assertTrue(r401.message.contains("invalid", ignoreCase = true))

        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":2007,"message":"Quota exceeded"}}"""))
        val r403 = service.fetchWeather(WeatherQuery("Paris", false, false, false)) as WeatherService.FetchOutcome.Failure
        assertTrue(r403.message.contains("quota", ignoreCase = true))
    }

    @Test
    fun `keyless open-meteo fallback succeeds when WEATHER_API_KEY is blank`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"results":[{"name":"Tokyo","country":"Japan","latitude":35.6895,"longitude":139.6917}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"current":{"temperature_2m":19.5,"relative_humidity_2m":60,"apparent_temperature":18.9,"weather_code":1,"wind_speed_10m":11.2}}""",
            ),
        )

        val service = buildService(apiKey = "")
        val res = service.fetchWeather(WeatherQuery("Tokyo", includeAqi = true, detailed = true, fahrenheit = false))
        assertTrue(res is WeatherService.FetchOutcome.Success)
        val success = (res as WeatherService.FetchOutcome.Success).result
        assertTrue(success.lines.joinToString("\n").contains("Tokyo, Japan"))
        assertTrue(success.lines.joinToString("\n").contains("19.5°C"))
        assertNotNull(success.warningNote)
    }

    @Test
    fun `network drop returns clean offline timeout message`() = runBlocking {
        server.shutdown()
        val service = buildService(apiKey = "")
        val res = service.fetchWeather(WeatherQuery("Berlin", false, false, false))
        assertTrue(res is WeatherService.FetchOutcome.Failure)
        assertTrue((res as WeatherService.FetchOutcome.Failure).message.contains("Network timeout"))
    }
}
