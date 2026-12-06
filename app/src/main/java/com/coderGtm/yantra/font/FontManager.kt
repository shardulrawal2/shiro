package com.coderGtm.yantra.font

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.OpenableColumns
import androidx.core.content.res.ResourcesCompat
import androidx.core.provider.FontRequest
import androidx.core.provider.FontsContractCompat
import com.coderGtm.yantra.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

enum class FontSource {
    BUNDLED,
    GOOGLE_FONTS,
    IMPORTED,
}

data class FontOption(
    val name: String,
    val source: FontSource,
    val googleQuery: String? = null,
    val fileName: String? = null,
)

/**
 * Manages bundled Source Code Pro synchronous font hydration, asynchronous Google Fonts
 * provider resolution, and scoped-storage (.ttf/.otf) custom font import.
 */
object FontManager {

    const val DEFAULT_FONT_NAME = "Source Code Pro"
    private const val FONTS_DIR = "fonts"
    private const val MAX_FONT_BYTES = 15L * 1024L * 1024L

    private val GOOGLE_FONT_AUTHORITY = "com.google.android.gms.fonts"
    private val GOOGLE_FONT_PACKAGE = "com.google.android.gms"

    val GOOGLE_MONOSPACE_PRESETS: List<FontOption> = listOf(
        FontOption(DEFAULT_FONT_NAME, FontSource.BUNDLED),
        FontOption("JetBrains Mono", FontSource.GOOGLE_FONTS, "name=JetBrains Mono"),
        FontOption("Fira Code", FontSource.GOOGLE_FONTS, "name=Fira Code"),
        FontOption("Roboto Mono", FontSource.GOOGLE_FONTS, "name=Roboto Mono"),
        FontOption("IBM Plex Mono", FontSource.GOOGLE_FONTS, "name=IBM Plex Mono"),
        FontOption("Space Mono", FontSource.GOOGLE_FONTS, "name=Space Mono"),
        FontOption("Ubuntu Mono", FontSource.GOOGLE_FONTS, "name=Ubuntu Mono"),
        FontOption("Inconsolata", FontSource.GOOGLE_FONTS, "name=Inconsolata"),
    )

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var fontHandler: Handler? = null

    fun getDefaultTypeface(context: Context): Typeface {
        typefaceCache[DEFAULT_FONT_NAME]?.let { return it }
        val loaded = try {
            ResourcesCompat.getFont(context, R.font.source_code_pro)
        } catch (_: Exception) {
            null
        } ?: Typeface.MONOSPACE
        typefaceCache[DEFAULT_FONT_NAME] = loaded
        return loaded
    }

    fun listAvailableFonts(context: Context): List<FontOption> {
        val imported = getFontsDir(context)
            .listFiles()
            ?.filter { it.isFile && hasSupportedFontExtension(it.name) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { file ->
                FontOption(
                    name = file.name,
                    source = FontSource.IMPORTED,
                    fileName = file.name,
                )
            }
            .orEmpty()

        return GOOGLE_MONOSPACE_PRESETS + imported
    }

    fun resolveTypefaceAsync(
        context: Context,
        fontName: String,
        onLoaded: (Typeface) -> Unit,
    ) {
        val normalizedName = fontName.trim()
        val defaultTf = getDefaultTypeface(context)
        if (normalizedName.isEmpty() || normalizedName.equals(DEFAULT_FONT_NAME, ignoreCase = true)) {
            onLoaded(defaultTf)
            return
        }

        typefaceCache[normalizedName]?.let { cached ->
            onLoaded(cached)
            return
        }

        val importedFile = resolveSafeImportedFile(context, normalizedName)
        if (importedFile != null && importedFile.exists()) {
            try {
                val customTf = Typeface.createFromFile(importedFile)
                typefaceCache[normalizedName] = customTf
                onLoaded(customTf)
            } catch (_: Exception) {
                onLoaded(defaultTf)
            }
            return
        }

        val googlePreset = GOOGLE_MONOSPACE_PRESETS.firstOrNull {
            it.source == FontSource.GOOGLE_FONTS && it.name.equals(normalizedName, ignoreCase = true)
        }

        if (googlePreset?.googleQuery == null) {
            onLoaded(defaultTf)
            return
        }

        val request = FontRequest(
            GOOGLE_FONT_AUTHORITY,
            GOOGLE_FONT_PACKAGE,
            googlePreset.googleQuery,
            R.array.com_google_android_gms_fonts_certs,
        )

        @Suppress("DEPRECATION")
        FontsContractCompat.requestFont(
            context.applicationContext,
            request,
            object : FontsContractCompat.FontRequestCallback() {
                override fun onTypefaceRetrieved(typeface: Typeface) {
                    typefaceCache[googlePreset.name] = typeface
                    mainHandler.post { onLoaded(typeface) }
                }

                override fun onTypefaceRequestFailed(reason: Int) {
                    mainHandler.post { onLoaded(defaultTf) }
                }
            },
            getBackgroundFontHandler(),
        )
    }

    suspend fun importCustomFont(context: Context, uri: Uri): Result<FontOption> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawDisplayName = queryDisplayName(context, uri)
                    ?: throw IllegalArgumentException("Could not determine font filename.")
                if (!hasSupportedFontExtension(rawDisplayName)) {
                    throw IllegalArgumentException("Only .ttf and .otf font files are supported.")
                }

                val safeName = sanitizeFileName(rawDisplayName)
                val fontsDir = getFontsDir(context)
                val targetFile = resolveSafeChild(fontsDir, safeName)
                    ?: throw SecurityException("Invalid font path.")
                val tempFile = resolveSafeChild(fontsDir, ".tmp_${System.nanoTime()}_$safeName")
                    ?: throw SecurityException("Invalid temporary font path.")

                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(8192)
                            var totalRead = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                totalRead += read
                                if (totalRead > MAX_FONT_BYTES) {
                                    throw IllegalArgumentException("Font file exceeds 15 MB limit.")
                                }
                                output.write(buffer, 0, read)
                            }
                            output.flush()
                        }
                    } ?: throw IllegalStateException("Unable to open selected font stream.")

                    if (!isValidFontHeader(tempFile)) {
                        throw IllegalArgumentException("File is not a valid TTF/OTF font.")
                    }

                    // Ensure Android's native Typeface parser accepts the file before committing it.
                    val parsedTypeface = Typeface.createFromFile(tempFile)
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    typefaceCache[safeName] = parsedTypeface

                    FontOption(
                        name = safeName,
                        source = FontSource.IMPORTED,
                        fileName = safeName,
                    )
                } catch (e: Throwable) {
                    tempFile.delete()
                    throw e
                }
            }
        }

    fun deleteImportedFont(context: Context, fileName: String): Boolean {
        val target = resolveSafeImportedFile(context, fileName) ?: return false
        typefaceCache.remove(fileName)
        return target.exists() && target.delete()
    }

    internal fun hasSupportedFontExtension(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".ttf") || lower.endsWith(".otf")
    }

    internal fun sanitizeFileName(raw: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = leaf.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return if (cleaned.isBlank() || cleaned.startsWith(".")) {
            "custom_font_${System.currentTimeMillis()}.ttf"
        } else {
            cleaned
        }
    }

    internal fun isValidFontHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 12L) return false
        val header = ByteArray(4)
        file.inputStream().use { stream ->
            if (stream.read(header) != 4) return false
        }
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        val ascii = String(header, Charsets.US_ASCII)
        val isTrueType = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
        return isTrueType || ascii == "OTTO" || ascii == "true" || ascii == "typ1" || ascii == "ttcf"
    }

    private fun getFontsDir(context: Context): File {
        val dir = File(context.filesDir, FONTS_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun resolveSafeImportedFile(context: Context, fileName: String): File? {
        return resolveSafeChild(getFontsDir(context), fileName)
    }

    private fun resolveSafeChild(parentDir: File, childName: String): File? {
        val cleanLeaf = childName.trim()
        if (cleanLeaf.isEmpty() || cleanLeaf.contains('/') || cleanLeaf.contains('\\') || cleanLeaf == "." || cleanLeaf == "..") {
            return null
        }
        val candidate = File(parentDir, cleanLeaf)
        return try {
            val parentCanonical = parentDir.canonicalPath
            val candidateCanonical = candidate.canonicalPath
            if (candidateCanonical.startsWith(parentCanonical + File.separator)) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        return cursor.getString(idx)
                    }
                }
            }
        return uri.lastPathSegment
    }

    private fun getBackgroundFontHandler(): Handler {
        fontHandler?.let { return it }
        synchronized(this) {
            fontHandler?.let { return it }
            val thread = HandlerThread("yantra-font-loader").apply { start() }
            return Handler(thread.looper).also { fontHandler = it }
        }
    }
}
