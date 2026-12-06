package com.coderGtm.yantra.commands.core

import com.coderGtm.yantra.BuildConfig
import com.coderGtm.yantra.data.db.ApiCacheDao
import com.coderGtm.yantra.data.db.ApiCacheEntity
import com.coderGtm.yantra.network.HttpClientProvider
import com.coderGtm.yantra.network.TokenBucketRateLimiter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

data class WeatherQuery(
    val city: String,
    val includeAqi: Boolean,
    val detailed: Boolean,
    val fahrenheit: Boolean,
)

data class WeatherDisplayResult(
    val lines: List<String>,
    val warningNote: String? = null,
    val fromCache: Boolean = false,
)

@Serializable
data class CachedWeatherPayload(
    val cityLabel: String,
    val condition: String,
    val tempC: Double,
    val tempF: Double,
    val feelsLikeC: Double,
    val feelsLikeF: Double,
    val humidity: Int,
    val windKph: Double,
    val uv: Double? = null,
    val epaIndex: Int? = null,
    val pm25: Double? = null,
)

@Serializable
private data class WeatherApiResponse(
    val location: WeatherApiLocation? = null,
    val current: WeatherApiCurrent? = null,
    val error: WeatherApiError? = null,
)

@Serializable
private data class WeatherApiLocation(
    val name: String = "",
    val region: String = "",
    val country: String = "",
)

@Serializable
private data class WeatherApiCurrent(
    @SerialName("temp_c") val tempC: Double = 0.0,
    @SerialName("temp_f") val tempF: Double = 0.0,
    val condition: WeatherApiCondition? = null,
    @SerialName("wind_kph") val windKph: Double = 0.0,
    val humidity: Int = 0,
    @SerialName("feelslike_c") val feelsLikeC: Double = 0.0,
    @SerialName("feelslike_f") val feelsLikeF: Double = 0.0,
    val uv: Double = 0.0,
    @SerialName("air_quality") val airQuality: WeatherApiAqi? = null,
)

@Serializable
private data class WeatherApiCondition(val text: String = "")

@Serializable
private data class WeatherApiAqi(
    @SerialName("us-epa-index") val usEpaIndex: Int? = null,
    @SerialName("pm2_5") val pm25: Double? = null,
)

@Serializable
private data class WeatherApiError(val code: Int = 0, val message: String = "")

@Serializable
private data class OpenMeteoGeoResponse(
    val results: List<OpenMeteoGeoItem>? = null,
)

@Serializable
private data class OpenMeteoGeoItem(
    val name: String = "",
    val country: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
)

@Serializable
private data class OpenMeteoForecastResponse(
    val current: OpenMeteoCurrent? = null,
)

@Serializable
private data class OpenMeteoCurrent(
    @SerialName("temperature_2m") val temperature2m: Double = 0.0,
    @SerialName("relative_humidity_2m") val humidity: Int = 0,
    @SerialName("apparent_temperature") val apparentTemp: Double = 0.0,
    @SerialName("weather_code") val weatherCode: Int = 0,
    @SerialName("wind_speed_10m") val windSpeed10m: Double = 0.0,
)

@Serializable
private data class IpWhoResponse(
    val success: Boolean = false,
    val city: String = "",
    val country: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
)

/**
 * Weather client using WeatherAPI.com when configured, with automatic keyless Open-Meteo
 * fallback when WEATHER_API_KEY is omitted, 15-minute Room caching, and 10 req/min rate limit.
 */
class WeatherService(
    private val apiCacheDao: ApiCacheDao,
    private val client: OkHttpClient = HttpClientProvider.utilityClient,
    private val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(10),
    private val apiKeyProvider: () -> String = { BuildConfig.WEATHER_API_KEY },
    private val weatherApiUrl: String = "https://api.weatherapi.com/v1/current.json",
    private val openMeteoGeoUrl: String = "https://geocoding-api.open-meteo.com/v1/search",
    private val openMeteoForecastUrl: String = "https://api.open-meteo.com/v1/forecast",
    private val ipGeoUrl: String = "https://ipwho.is/",
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true }

    sealed class FetchOutcome {
        data class Success(val result: WeatherDisplayResult) : FetchOutcome()
        data class Failure(val message: String) : FetchOutcome()
    }

    suspend fun fetchWeather(query: WeatherQuery, langTag: String = "en"): FetchOutcome =
        withContext(Dispatchers.IO) {
            val apiKey = apiKeyProvider().trim()
            val normalizedCity = query.city.trim().lowercase(Locale.ROOT).ifEmpty { "auto" }
            val cacheKey = "weather:${if (apiKey.isNotEmpty()) "wa" else "om"}:$normalizedCity:aqi=${query.includeAqi}"
            val now = clockMs()

            val cached = apiCacheDao.getFresh(cacheKey, now)
            if (cached != null) {
                runCatching {
                    val payload = json.decodeFromString<CachedWeatherPayload>(cached.payloadJson)
                    val warning = if (apiKey.isEmpty() && query.includeAqi) {
                        "Note: AQI telemetry requires a WeatherAPI key in local.properties."
                    } else {
                        null
                    }
                    return@withContext FetchOutcome.Success(
                        formatOutput(payload, query, warning, fromCache = true),
                    )
                }
            }

            if (!rateLimiter.tryAcquire()) {
                return@withContext FetchOutcome.Failure("Weather rate limit reached (10 req/min). Wait a moment and retry.")
            }

            try {
                if (apiKey.isNotEmpty()) {
                    fetchFromWeatherApi(apiKey, query, langTag, cacheKey, now)
                } else {
                    fetchFromOpenMeteo(query, cacheKey, now)
                }
            } catch (_: IOException) {
                FetchOutcome.Failure("Network timeout. Check your connection and retry.")
            } catch (e: Exception) {
                FetchOutcome.Failure(e.message ?: "Failed to retrieve weather data.")
            }
        }

    private suspend fun fetchFromWeatherApi(
        apiKey: String,
        query: WeatherQuery,
        langTag: String,
        cacheKey: String,
        nowMs: Long,
    ): FetchOutcome {
        val qParam = query.city.trim().ifEmpty { "auto:ip" }
        val url = weatherApiUrl.toHttpUrl().newBuilder()
            .addQueryParameter("key", apiKey)
            .addQueryParameter("q", qParam)
            .addQueryParameter("aqi", if (query.includeAqi) "yes" else "no")
            .addQueryParameter("lang", langTag.ifBlank { "en" })
            .build()

        val request = Request.Builder().url(url).get().build()
        HttpClientProvider.executeGetWithBackoff(client, request).use { response ->
            val bodyStr = response.body?.string().orEmpty()
            val parsed = runCatching { json.decodeFromString<WeatherApiResponse>(bodyStr) }.getOrNull()

            if (!response.isSuccessful) {
                val errCode = parsed?.error?.code
                val msg = when {
                    errCode == 1006 -> "Location not found"
                    response.code == 401 || errCode == 1002 || errCode == 2006 ->
                        "WeatherAPI key is invalid or missing."
                    response.code == 403 || errCode == 2007 || errCode == 2008 ->
                        "WeatherAPI monthly quota exceeded or key disabled."
                    response.code == 400 -> parsed?.error?.message?.ifBlank { "Invalid weather query." } ?: "Invalid weather query."
                    else -> "Weather service error (HTTP ${response.code})."
                }
                return FetchOutcome.Failure(msg)
            }

            val loc = parsed?.location
            val cur = parsed?.current
                ?: return FetchOutcome.Failure("WeatherAPI returned an empty payload.")
            val cityLabel = listOf(loc?.name.orEmpty(), loc?.country.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(", ")
                .ifBlank { qParam }

            val payload = CachedWeatherPayload(
                cityLabel = cityLabel,
                condition = cur.condition?.text?.ifBlank { "Unknown" } ?: "Unknown",
                tempC = cur.tempC,
                tempF = cur.tempF,
                feelsLikeC = cur.feelsLikeC,
                feelsLikeF = cur.feelsLikeF,
                humidity = cur.humidity,
                windKph = cur.windKph,
                uv = cur.uv,
                epaIndex = cur.airQuality?.usEpaIndex,
                pm25 = cur.airQuality?.pm25,
            )
            cachePayload(cacheKey, payload, nowMs)
            return FetchOutcome.Success(formatOutput(payload, query, warningNote = null, fromCache = false))
        }
    }

    private suspend fun fetchFromOpenMeteo(
        query: WeatherQuery,
        cacheKey: String,
        nowMs: Long,
    ): FetchOutcome {
        val (lat, lon, label) = if (query.city.isNotBlank()) {
            val geoUrl = openMeteoGeoUrl.toHttpUrl().newBuilder()
                .addQueryParameter("name", query.city.trim())
                .addQueryParameter("count", "1")
                .build()
            val geoReq = Request.Builder().url(geoUrl).get().build()
            HttpClientProvider.executeGetWithBackoff(client, geoReq).use { resp ->
                if (!resp.isSuccessful) {
                    return FetchOutcome.Failure("Geocoding lookup failed (HTTP ${resp.code}).")
                }
                val body = resp.body?.string().orEmpty()
                val geo = json.decodeFromString<OpenMeteoGeoResponse>(body)
                val first = geo.results?.firstOrNull()
                    ?: return FetchOutcome.Failure("Location not found")
                val resolvedLabel = listOf(first.name, first.country)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                Triple(first.latitude, first.longitude, resolvedLabel)
            }
        } else {
            val ipReq = Request.Builder().url(ipGeoUrl).get().build()
            HttpClientProvider.executeGetWithBackoff(client, ipReq).use { resp ->
                if (!resp.isSuccessful) {
                    return FetchOutcome.Failure("Specify a city name: weather <city>")
                }
                val ipInfo = json.decodeFromString<IpWhoResponse>(resp.body?.string().orEmpty())
                if (!ipInfo.success) {
                    return FetchOutcome.Failure("Specify a city name: weather <city>")
                }
                val resolvedLabel = listOf(ipInfo.city, ipInfo.country)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                    .ifBlank { "Current Location" }
                Triple(ipInfo.latitude, ipInfo.longitude, resolvedLabel)
            }
        }

        val forecastUrl = openMeteoForecastUrl.toHttpUrl().newBuilder()
            .addQueryParameter("latitude", lat.toString())
            .addQueryParameter("longitude", lon.toString())
            .addQueryParameter(
                "current",
                "temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m",
            )
            .build()

        val forecastReq = Request.Builder().url(forecastUrl).get().build()
        HttpClientProvider.executeGetWithBackoff(client, forecastReq).use { resp ->
            if (!resp.isSuccessful) {
                return FetchOutcome.Failure("Open-Meteo service error (HTTP ${resp.code}).")
            }
            val parsed = json.decodeFromString<OpenMeteoForecastResponse>(resp.body?.string().orEmpty())
            val cur = parsed.current
                ?: return FetchOutcome.Failure("Open-Meteo returned empty forecast.")
            val tempC = cur.temperature2m
            val tempF = (tempC * 9.0 / 5.0) + 32.0
            val feelsC = cur.apparentTemp
            val feelsF = (feelsC * 9.0 / 5.0) + 32.0

            val payload = CachedWeatherPayload(
                cityLabel = label,
                condition = mapWmoCode(cur.weatherCode),
                tempC = tempC,
                tempF = tempF,
                feelsLikeC = feelsC,
                feelsLikeF = feelsF,
                humidity = cur.humidity,
                windKph = cur.windSpeed10m,
            )
            cachePayload(cacheKey, payload, nowMs)
            val warning = if (query.includeAqi) {
                "Note: AQI telemetry requires a WeatherAPI key in local.properties."
            } else {
                null
            }
            return FetchOutcome.Success(formatOutput(payload, query, warningNote = warning, fromCache = false))
        }
    }

    private suspend fun cachePayload(
        cacheKey: String,
        payload: CachedWeatherPayload,
        nowMs: Long,
    ) {
        apiCacheDao.put(
            ApiCacheEntity(
                cacheKey = cacheKey,
                payloadJson = json.encodeToString(payload),
                fetchedAt = nowMs,
                expiresAt = nowMs + CACHE_TTL_MS,
            ),
        )
    }

    private fun formatOutput(
        payload: CachedWeatherPayload,
        query: WeatherQuery,
        warningNote: String?,
        fromCache: Boolean,
    ): WeatherDisplayResult {
        val unit = if (query.fahrenheit) "°F" else "°C"
        val temp = if (query.fahrenheit) payload.tempF else payload.tempC
        val feels = if (query.fahrenheit) payload.feelsLikeF else payload.feelsLikeC
        val cacheBadge = if (fromCache) " [cached]" else ""

        val lines = mutableListOf(
            "Weather: ${payload.cityLabel}$cacheBadge",
            String.format(Locale.US, "+ Condition: %s | Temp: %.1f%s", payload.condition, temp, unit),
        )

        if (query.detailed) {
            val uvPart = payload.uv?.let { String.format(Locale.US, " | UV: %.1f", it) }.orEmpty()
            lines.add(
                String.format(
                    Locale.US,
                    "+ Feels like: %.1f%s | Humidity: %d%% | Wind: %.1f kph%s",
                    feels,
                    unit,
                    payload.humidity,
                    payload.windKph,
                    uvPart,
                ),
            )
        }

        if (query.includeAqi && (payload.epaIndex != null || payload.pm25 != null)) {
            lines.add(
                String.format(
                    Locale.US,
                    "+ AQI (US EPA): %s | PM2.5: %s",
                    payload.epaIndex?.toString() ?: "N/A",
                    payload.pm25?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A",
                ),
            )
        }

        return WeatherDisplayResult(lines = lines, warningNote = warningNote, fromCache = fromCache)
    }

    private fun mapWmoCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Partly cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Cloudy"
    }

    companion object {
        const val CACHE_TTL_MS = 15L * 60L * 1000L
    }
}
