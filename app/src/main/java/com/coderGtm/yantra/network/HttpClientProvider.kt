package com.coderGtm.yantra.network

import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/**
 * Sliding-window token-bucket rate limiter protecting shared public API quotas.
 */
class TokenBucketRateLimiter(
    private val maxRequestsPerMinute: Int = 10,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val timestamps = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clockMs()
        val windowStart = now - 60_000L
        while (timestamps.isNotEmpty() && timestamps.first() <= windowStart) {
            timestamps.removeFirst()
        }
        if (timestamps.size >= maxRequestsPerMinute) {
            return false
        }
        timestamps.addLast(now)
        return true
    }
}

object HttpClientProvider {

    val utilityClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    val aiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Executes an idempotent GET request with exponential backoff + jitter (max 2 retries, cap 4s).
     * Never used for non-idempotent POST /chat/completions billing endpoints.
     */
    suspend fun executeGetWithBackoff(
        client: OkHttpClient,
        request: Request,
        maxRetries: Int = 2,
        baseDelayMs: Long = 500L,
        maxDelayMs: Long = 4000L,
    ): Response {
        var attempt = 0
        var lastError: IOException? = null
        while (attempt <= maxRetries) {
            try {
                val response = client.newCall(request).execute()
                if (response.code == 429 || response.code >= 500) {
                    if (attempt < maxRetries) {
                        response.close()
                        delay(computeBackoffDelay(attempt, baseDelayMs, maxDelayMs))
                        attempt++
                        continue
                    }
                }
                return response
            } catch (e: IOException) {
                lastError = e
                if (attempt >= maxRetries) break
                delay(computeBackoffDelay(attempt, baseDelayMs, maxDelayMs))
                attempt++
            }
        }
        throw lastError ?: IOException("Network request failed.")
    }

    private fun computeBackoffDelay(attempt: Int, baseMs: Long, maxMs: Long): Long {
        val exp = baseMs * (1L shl attempt)
        val jitter = Random.nextLong(0L, 150L)
        return min(exp + jitter, maxMs)
    }
}
