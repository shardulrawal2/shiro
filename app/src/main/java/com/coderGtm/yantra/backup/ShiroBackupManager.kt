package com.coderGtm.yantra.backup

import com.coderGtm.yantra.data.db.AliasEntity
import com.coderGtm.yantra.data.db.CommandHistoryEntity
import com.coderGtm.yantra.data.db.CustomThemeEntity
import com.coderGtm.yantra.data.db.NoteEntity
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.data.db.SearchEngineEntity
import com.coderGtm.yantra.data.db.TodoEntity
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA256 + AES-256-GCM encrypted backup exporter/importer for `.shirobak`
 * (also accepts legacy `.yantrabak` archives on import).
 */
object ShiroBackupManager {

    private const val MAGIC_SHIRO = "SHIROBAK1"
    private const val MAGIC_LEGACY = "YANTRABAK1"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    @Serializable
    data class BackupPayload(
        val formatVersion: Int = 1,
        val exportedAtMs: Long,
        val prefsSnapshot: PrefsBackupDto,
        val aliases: List<AliasBackupDto>,
        val primarySuggestions: List<PrimarySuggestionBackupDto>,
        val todos: List<TodoBackupDto>,
        val notes: List<NoteBackupDto>,
        val customThemes: List<CustomThemeBackupDto>,
        val userScripts: List<UserScriptBackupDto>,
        val searchEngines: List<SearchEngineBackupDto>,
        val commandHistory: List<CommandHistoryBackupDto>,
    )

    @Serializable
    data class PrefsBackupDto(
        val theme: Int,
        val font: String,
        val fontSize: Int,
        val username: String,
        val userNamePrefix: String,
        val fullScreen: Boolean,
        val defaultWallpaper: Boolean,
        val useSystemWallpaper: Boolean,
        val initCmdLog: Boolean,
        val appSortMode: Int,
        val hideKeyboardOnEnter: Boolean,
        val autoExecuteSecondary: Boolean,
        val showCwdInPrompt: Boolean,
        val showArrowKeys: Boolean,
        val arrowKeysSize: Int,
        val swipeLeftCmd: String,
        val swipeRightCmd: String,
        val newsWebsite: String,
        val locale: String,
        val disableBlinkingCursor: Boolean,
        val aiProvider: String,
        val aiModel: String,
        val aiBaseUrl: String,
        val initScriptEnabled: Boolean,
        val onboardingCompleted: Boolean,
        val customThemeSlots: List<String>? = null,
    )

    @Serializable
    data class AliasBackupDto(val aliasName: String, val commandExpansion: String, val isDefault: Boolean, val createdAt: Long, val updatedAt: Long)

    @Serializable
    data class PrimarySuggestionBackupDto(val token: String, val tokenType: String, val sortOrder: Int, val isVisible: Boolean)

    @Serializable
    data class TodoBackupDto(val title: String, val isCompleted: Boolean, val createdAt: Long, val completedAt: Long? = null)

    @Serializable
    data class NoteBackupDto(val title: String, val body: String, val tagsCsv: String, val createdAt: Long, val updatedAt: Long)

    @Serializable
    data class CustomThemeBackupDto(
        val name: String,
        val bgHex: String,
        val cmdHex: String,
        val suggestionsHex: String,
        val inputAccentHex: String,
        val stdoutHex: String,
        val errorHex: String,
        val successHex: String,
        val warningHex: String,
        val isActive: Boolean,
        val updatedAt: Long,
    )

    @Serializable
    data class UserScriptBackupDto(val scriptName: String, val scriptType: String, val sourceCode: String, val createdAt: Long, val updatedAt: Long)

    @Serializable
    data class SearchEngineBackupDto(val engineKey: String, val urlTemplate: String, val isDefault: Boolean)

    @Serializable
    data class CommandHistoryBackupDto(val rawCommand: String, val executedAt: Long, val exitStatus: Int)

    data class RestoreSummary(
        val aliasesCount: Int,
        val todosCount: Int,
        val notesCount: Int,
        val scriptsCount: Int,
        val themesCount: Int,
    )

    suspend fun exportEncrypted(
        prefs: YantraPrefs,
        database: YantraDatabase,
        password: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        require(password.length >= 4) { "Backup password must be at least 4 characters." }
        val payload = capturePayload(prefs, database)
        val plainBytes = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
        encryptBytes(plainBytes, password)
    }

    suspend fun importEncrypted(
        encryptedBytes: ByteArray,
        password: String,
        prefs: YantraPrefs,
        database: YantraDatabase,
    ): RestoreSummary = withContext(Dispatchers.IO) {
        require(password.isNotEmpty()) { "Backup password is required." }
        val plainBytes = decryptBytes(encryptedBytes, password)
        val payload = json.decodeFromString<BackupPayload>(String(plainBytes, StandardCharsets.UTF_8))
        applyPayload(payload, prefs, database)
    }

    internal suspend fun capturePayload(prefs: YantraPrefs, db: YantraDatabase): BackupPayload {
        return BackupPayload(
            exportedAtMs = System.currentTimeMillis(),
            prefsSnapshot = PrefsBackupDto(
                theme = prefs.theme,
                font = prefs.font,
                fontSize = prefs.fontSize,
                username = prefs.username,
                userNamePrefix = prefs.userNamePrefix,
                fullScreen = prefs.fullScreen,
                defaultWallpaper = prefs.defaultWallpaper,
                useSystemWallpaper = prefs.useSystemWallpaper,
                initCmdLog = prefs.initCmdLog,
                appSortMode = prefs.appSortMode,
                hideKeyboardOnEnter = prefs.hideKeyboardOnEnter,
                autoExecuteSecondary = prefs.autoExecuteSecondary,
                showCwdInPrompt = prefs.showCwdInPrompt,
                showArrowKeys = prefs.showArrowKeys,
                arrowKeysSize = prefs.arrowKeysSize,
                swipeLeftCmd = prefs.swipeLeftCmd,
                swipeRightCmd = prefs.swipeRightCmd,
                newsWebsite = prefs.newsWebsite,
                locale = prefs.locale,
                disableBlinkingCursor = prefs.disableBlinkingCursor,
                aiProvider = prefs.aiProvider,
                aiModel = prefs.aiModel,
                aiBaseUrl = prefs.aiBaseUrl,
                initScriptEnabled = prefs.initScriptEnabled,
                onboardingCompleted = prefs.onboardingCompleted,
                customThemeSlots = prefs.getCustomThemeSlots(),
            ),
            aliases = db.aliasDao().getAll().map { AliasBackupDto(it.aliasName, it.commandExpansion, it.isDefault, it.createdAt, it.updatedAt) },
            primarySuggestions = db.primarySuggestionDao().getAll().map { PrimarySuggestionBackupDto(it.token, it.tokenType, it.sortOrder, it.isVisible) },
            todos = db.todoDao().getAll().map { TodoBackupDto(it.title, it.isCompleted, it.createdAt, it.completedAt) },
            notes = db.noteDao().getAll().map { NoteBackupDto(it.title, it.body, it.tagsCsv, it.createdAt, it.updatedAt) },
            customThemes = db.customThemeDao().getAll().map {
                CustomThemeBackupDto(it.name, it.bgHex, it.cmdHex, it.suggestionsHex, it.inputAccentHex, it.stdoutHex, it.errorHex, it.successHex, it.warningHex, it.isActive, it.updatedAt)
            },
            userScripts = db.userScriptDao().getAll().map { UserScriptBackupDto(it.scriptName, it.scriptType, it.sourceCode, it.createdAt, it.updatedAt) },
            searchEngines = db.searchEngineDao().getAll().map { SearchEngineBackupDto(it.engineKey, it.urlTemplate, it.isDefault) },
            commandHistory = db.commandHistoryDao().getRecent(200).map { CommandHistoryBackupDto(it.rawCommand, it.executedAt, it.exitStatus) },
        )
    }

    internal suspend fun applyPayload(
        payload: BackupPayload,
        prefs: YantraPrefs,
        db: YantraDatabase,
    ): RestoreSummary {
        val p = payload.prefsSnapshot
        prefs.theme = p.theme
        prefs.font = p.font.take(80)
        prefs.fontSize = p.fontSize.coerceIn(10, 32)
        prefs.username = p.username.trim().take(48).ifEmpty { YantraPrefs.DEFAULT_USERNAME }
        prefs.userNamePrefix = p.userNamePrefix.take(32)
        prefs.fullScreen = p.fullScreen
        prefs.defaultWallpaper = p.defaultWallpaper
        prefs.useSystemWallpaper = p.useSystemWallpaper
        prefs.initCmdLog = p.initCmdLog
        prefs.appSortMode = p.appSortMode.coerceIn(0, 1)
        prefs.hideKeyboardOnEnter = p.hideKeyboardOnEnter
        prefs.autoExecuteSecondary = p.autoExecuteSecondary
        prefs.showCwdInPrompt = p.showCwdInPrompt
        prefs.showArrowKeys = p.showArrowKeys
        prefs.arrowKeysSize = p.arrowKeysSize.coerceIn(32, 72)
        prefs.swipeLeftCmd = p.swipeLeftCmd.take(120)
        prefs.swipeRightCmd = p.swipeRightCmd.take(120)
        prefs.newsWebsite = sanitizeHttpUrl(p.newsWebsite) ?: YantraPrefs.DEFAULT_NEWS_WEBSITE
        prefs.locale = p.locale.take(16)
        prefs.disableBlinkingCursor = p.disableBlinkingCursor
        prefs.aiProvider = p.aiProvider.take(32)
        prefs.aiModel = p.aiModel.take(80)
        prefs.aiBaseUrl = sanitizeHttpUrl(p.aiBaseUrl).orEmpty()
        prefs.initScriptEnabled = p.initScriptEnabled
        prefs.onboardingCompleted = p.onboardingCompleted
        p.customThemeSlots?.takeIf { it.size == 8 }?.let { prefs.setCustomThemeSlots(it) }

        db.aliasDao().clearAll()
        db.aliasDao().insertAll(payload.aliases.map { AliasEntity(it.aliasName, it.commandExpansion, it.isDefault, it.createdAt, it.updatedAt) })

        if (payload.primarySuggestions.isNotEmpty()) {
            db.primarySuggestionDao().clearAll()
            db.primarySuggestionDao().upsertAll(payload.primarySuggestions.map { PrimarySuggestionEntity(it.token, it.tokenType, it.sortOrder, it.isVisible) })
        }

        db.todoDao().clearAll()
        db.todoDao().insertAll(payload.todos.map { TodoEntity(title = it.title, isCompleted = it.isCompleted, createdAt = it.createdAt, completedAt = it.completedAt) })

        db.noteDao().clearAll()
        db.noteDao().insertAll(payload.notes.map { NoteEntity(title = it.title, body = it.body, tagsCsv = it.tagsCsv, createdAt = it.createdAt, updatedAt = it.updatedAt) })

        db.customThemeDao().clearAll()
        db.customThemeDao().insertAll(
            payload.customThemes.map {
                CustomThemeEntity(name = it.name, bgHex = it.bgHex, cmdHex = it.cmdHex, suggestionsHex = it.suggestionsHex, inputAccentHex = it.inputAccentHex, stdoutHex = it.stdoutHex, errorHex = it.errorHex, successHex = it.successHex, warningHex = it.warningHex, isActive = it.isActive, updatedAt = it.updatedAt)
            },
        )

        db.userScriptDao().clearAll()
        db.userScriptDao().insertAll(payload.userScripts.map { UserScriptEntity(it.scriptName, it.scriptType, it.sourceCode, it.createdAt, it.updatedAt) })

        val safeEngines = payload.searchEngines.filter { sanitizeHttpUrl(it.urlTemplate.replace("%s", "q")) != null }
        if (safeEngines.isNotEmpty()) {
            db.searchEngineDao().clearAll()
            db.searchEngineDao().insertAll(safeEngines.map { SearchEngineEntity(it.engineKey, it.urlTemplate, it.isDefault) })
        }

        payload.commandHistory.reversed().forEach { h ->
            db.commandHistoryDao().insertAndPrune(CommandHistoryEntity(rawCommand = h.rawCommand, executedAt = h.executedAt, exitStatus = h.exitStatus))
        }

        return RestoreSummary(
            aliasesCount = payload.aliases.size,
            todosCount = payload.todos.size,
            notesCount = payload.notes.size,
            scriptsCount = payload.userScripts.size,
            themesCount = payload.customThemes.size,
        )
    }

    internal fun encryptBytes(plainBytes: ByteArray, password: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = deriveAesKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC_SHIRO.toByteArray(StandardCharsets.UTF_8))
        val cipherBytes = cipher.doFinal(plainBytes)

        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeBytes(MAGIC_SHIRO)
            out.write(salt)
            out.write(iv)
            out.writeInt(cipherBytes.size)
            out.write(cipherBytes)
        }
        return baos.toByteArray()
    }

    internal fun decryptBytes(encryptedBytes: ByteArray, password: String): ByteArray {
        val magicLen = MAGIC_SHIRO.length
        DataInputStream(ByteArrayInputStream(encryptedBytes)).use { inp ->
            val headerBytes = ByteArray(magicLen)
            inp.readFully(headerBytes)
            val header = String(headerBytes, StandardCharsets.US_ASCII)
            val legacyHeader = if (header == MAGIC_SHIRO) {
                MAGIC_SHIRO
            } else {
                // Support legacy 10-byte YANTRABAK1 header if present
                val allPrefix = String(encryptedBytes.take(MAGIC_LEGACY.length).toByteArray(), StandardCharsets.US_ASCII)
                require(allPrefix == MAGIC_LEGACY) { "Unsupported backup file format." }
                MAGIC_LEGACY
            }

            val stream = if (legacyHeader == MAGIC_LEGACY) {
                DataInputStream(ByteArrayInputStream(encryptedBytes, MAGIC_LEGACY.length, encryptedBytes.size - MAGIC_LEGACY.length))
            } else {
                inp
            }

            val salt = ByteArray(SALT_BYTES).also { stream.readFully(it) }
            val iv = ByteArray(IV_BYTES).also { stream.readFully(it) }
            val len = stream.readInt()
            require(len in 1..(16 * 1024 * 1024)) { "Corrupted backup archive length." }
            val cipherBytes = ByteArray(len).also { stream.readFully(it) }

            val key = deriveAesKey(password, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(legacyHeader.toByteArray(StandardCharsets.UTF_8))
            return try {
                cipher.doFinal(cipherBytes)
            } catch (e: AEADBadTagException) {
                throw IllegalArgumentException("Wrong backup password or corrupted backup file.", e)
            }
        }
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val chars = password.toCharArray()
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val raw = factory.generateSecret(spec).encoded
            SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun sanitizeHttpUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        return if (lower.startsWith("https://") || lower.startsWith("http://")) trimmed else null
    }
}
