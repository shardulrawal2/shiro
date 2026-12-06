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
            message = throwable.message ?: "(no message)",
            stackTrace = sw.toString().take(12_000),
        )
        val file = crashFile(context)
        file.writeText(json.encodeToString(report), Charsets.UTF_8)
        return file
    }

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
