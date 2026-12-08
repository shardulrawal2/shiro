package com.coderGtm.yantra.crash

import android.content.Context
import android.os.Build
import com.coderGtm.yantra.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Local-only crash persistence (zero remote telemetry/upload).
 * Saves `pending_crash.json` in filesDir on uncaught exception for SCR-15 display on next launch.
 */
object LocalCrashHandler {

    const val CRASH_FILE_NAME = "pending_crash.json"
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    @Serializable
    data class CrashReport(
        val timestampMs: Long,
        val versionName: String,
        val versionCode: Int,
        val sdkInt: Int,
        val threadName: String,
        val exceptionClass: String,
        val message: String,
        val stackTrace: String,
    )

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                writeCrashReport(appContext, thread.name, throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun writeCrashReport(
        context: Context,
        threadName: String,
        throwable: Throwable,
        timestampMs: Long = System.currentTimeMillis(),
    ): File {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val report = CrashReport(
            timestampMs = timestampMs,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            sdkInt = Build.VERSION.SDK_INT,
            threadName = threadName,
            exceptionClass = throwable::class.java.name,
            message = sanitizeSensitiveText(throwable.message ?: "(no message)"),
            stackTrace = sanitizeSensitiveText(sw.toString()).take(12_000),
        )
        val file = crashFile(context)
        file.writeText(json.encodeToString(report), Charsets.UTF_8)
        return file
    }

    internal fun sanitizeSensitiveText(raw: String): String =
        raw.replace(Regex("""(Bearer\s+)[A-Za-z0-9._-]+""", RegexOption.IGNORE_CASE), "$1[REDACTED]")
            .replace(Regex("""\b(sk-[A-Za-z0-9_-]{8,}|AIza[0-9A-Za-z_-]{12,})\b"""), "[REDACTED_KEY]")
            .replace(Regex("""pbkdf2\$\d+\$[0-9a-fA-F]+\$[0-9a-fA-F]+"""), "[REDACTED_HASH]")
            .replace(Regex("""(password|apiKey|secret|token)\s*[:=]\s*[^\s,;]+""", RegexOption.IGNORE_CASE), "$1=[REDACTED]")

    fun readPendingCrash(context: Context): CrashReport? {
        val file = crashFile(context)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<CrashReport>(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun clearPendingCrash(context: Context) {
        val file = crashFile(context)
        if (file.exists()) {
            file.delete()
        }
    }

    private fun crashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)
}
