package com.coderGtm.yantra.prefs

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import java.io.File

/**
 * Synchronous wrapper around SharedPreferences("yantraSP") implementing all 28 baseline keys
 * plus custom 8-slot theme persistence and resilient preference loading.
 */
class YantraPrefs(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = openPrefsSafely(appContext)

    var theme: Int
        get() = prefs.getInt(KEY_THEME, DEFAULT_THEME)
        set(value) {
            if (isKonamiActive && value != SECRET_GOLDEN_SHIRO_ID) {
                prefs.edit()
                    .putBoolean(KEY_KONAMI_ACTIVE, false)
                    .putString(KEY_USER_NAME_PREFIX, preKonamiPrefix)
                    .putInt(KEY_THEME, value)
                    .apply()
            } else {
                prefs.edit().putInt(KEY_THEME, value).apply()
            }
        }

    var font: String
        get() = prefs.getString(KEY_FONT, DEFAULT_FONT) ?: DEFAULT_FONT
        set(value) = prefs.edit().putString(KEY_FONT, value).apply()

    var fontSize: Int
        get() = prefs.getInt(KEY_FONT_SIZE, DEFAULT_FONT_SIZE)
        set(value) = prefs.edit().putInt(KEY_FONT_SIZE, value.coerceIn(10, 32)).apply()

    var username: String
        get() = prefs.getString(KEY_USERNAME, DEFAULT_USERNAME) ?: DEFAULT_USERNAME
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var userNamePrefix: String
        get() = prefs.getString(KEY_USER_NAME_PREFIX, DEFAULT_USER_NAME_PREFIX) ?: DEFAULT_USER_NAME_PREFIX
        set(value) = prefs.edit().putString(KEY_USER_NAME_PREFIX, value).apply()

    var fullScreen: Boolean
        get() = prefs.getBoolean(KEY_FULL_SCREEN, DEFAULT_FULL_SCREEN)
        set(value) = prefs.edit().putBoolean(KEY_FULL_SCREEN, value).apply()

    var defaultWallpaper: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_WALLPAPER, DEFAULT_DEFAULT_WALLPAPER)
        set(value) = prefs.edit().putBoolean(KEY_DEFAULT_WALLPAPER, value).apply()

    var useSystemWallpaper: Boolean
        get() = prefs.getBoolean(KEY_USE_SYSTEM_WALLPAPER, DEFAULT_USE_SYSTEM_WALLPAPER)
        set(value) = prefs.edit().putBoolean(KEY_USE_SYSTEM_WALLPAPER, value).apply()

    var initCmdLog: Boolean
        get() = prefs.getBoolean(KEY_INIT_CMD_LOG, DEFAULT_INIT_CMD_LOG)
        set(value) = prefs.edit().putBoolean(KEY_INIT_CMD_LOG, value).apply()

    var appSortMode: Int
        get() = prefs.getInt(KEY_APP_SORT_MODE, DEFAULT_APP_SORT_MODE)
        set(value) = prefs.edit().putInt(KEY_APP_SORT_MODE, value).apply()

    var hideKeyboardOnEnter: Boolean
        get() = prefs.getBoolean(KEY_HIDE_KEYBOARD_ON_ENTER, DEFAULT_HIDE_KEYBOARD_ON_ENTER)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_KEYBOARD_ON_ENTER, value).apply()

    var autoExecuteSecondary: Boolean
        get() = prefs.getBoolean(KEY_AUTO_EXECUTE_SECONDARY, DEFAULT_AUTO_EXECUTE_SECONDARY)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_EXECUTE_SECONDARY, value).apply()

    var showCwdInPrompt: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CWD_IN_PROMPT, DEFAULT_SHOW_CWD_IN_PROMPT)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_CWD_IN_PROMPT, value).apply()

    var showArrowKeys: Boolean
        get() = prefs.getBoolean(KEY_SHOW_ARROW_KEYS, DEFAULT_SHOW_ARROW_KEYS)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_ARROW_KEYS, value).apply()

    var arrowKeysSize: Int
        get() = prefs.getInt(KEY_ARROW_KEYS_SIZE, DEFAULT_ARROW_KEYS_SIZE)
        set(value) = prefs.edit().putInt(KEY_ARROW_KEYS_SIZE, value).apply()

    var swipeLeftCmd: String
        get() = prefs.getString(KEY_SWIPE_LEFT_CMD, DEFAULT_SWIPE_LEFT_CMD) ?: DEFAULT_SWIPE_LEFT_CMD
        set(value) = prefs.edit().putString(KEY_SWIPE_LEFT_CMD, value).apply()

    var swipeRightCmd: String
        get() = prefs.getString(KEY_SWIPE_RIGHT_CMD, DEFAULT_SWIPE_RIGHT_CMD) ?: DEFAULT_SWIPE_RIGHT_CMD
        set(value) = prefs.edit().putString(KEY_SWIPE_RIGHT_CMD, value).apply()

    var newsWebsite: String
        get() = prefs.getString(KEY_NEWS_WEBSITE, DEFAULT_NEWS_WEBSITE) ?: DEFAULT_NEWS_WEBSITE
        set(value) = prefs.edit().putString(KEY_NEWS_WEBSITE, value).apply()

    var appLockPswd: String
        get() = prefs.getString(KEY_APP_LOCK_PSWD, DEFAULT_APP_LOCK_PSWD) ?: DEFAULT_APP_LOCK_PSWD
        set(value) = prefs.edit().putString(KEY_APP_LOCK_PSWD, value).apply()

    var locale: String
        get() = prefs.getString(KEY_LOCALE, DEFAULT_LOCALE) ?: DEFAULT_LOCALE
        set(value) = prefs.edit().putString(KEY_LOCALE, value).apply()

    var disableBlinkingCursor: Boolean
        get() = prefs.getBoolean(KEY_DISABLE_BLINKING_CURSOR, DEFAULT_DISABLE_BLINKING_CURSOR)
        set(value) = prefs.edit().putBoolean(KEY_DISABLE_BLINKING_CURSOR, value).apply()

    var numCommandsEntered: Long
        get() = prefs.getLong(KEY_NUM_COMMANDS_ENTERED, DEFAULT_NUM_COMMANDS_ENTERED)
        set(value) = prefs.edit().putLong(KEY_NUM_COMMANDS_ENTERED, value).apply()

    var aiProvider: String
        get() = prefs.getString(KEY_AI_PROVIDER, DEFAULT_AI_PROVIDER) ?: DEFAULT_AI_PROVIDER
        set(value) = prefs.edit().putString(KEY_AI_PROVIDER, value).apply()

    var aiModel: String
        get() = prefs.getString(KEY_AI_MODEL, DEFAULT_AI_MODEL) ?: DEFAULT_AI_MODEL
        set(value) = prefs.edit().putString(KEY_AI_MODEL, value).apply()

    var aiBaseUrl: String
        get() = prefs.getString(KEY_AI_BASE_URL, DEFAULT_AI_BASE_URL) ?: DEFAULT_AI_BASE_URL
        set(value) = prefs.edit().putString(KEY_AI_BASE_URL, value).apply()

    var initScriptEnabled: Boolean
        get() = prefs.getBoolean(KEY_INIT_SCRIPT_ENABLED, DEFAULT_INIT_SCRIPT_ENABLED)
        set(value) = prefs.edit().putBoolean(KEY_INIT_SCRIPT_ENABLED, value).apply()

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, DEFAULT_ONBOARDING_COMPLETED)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, value).apply()

    var autoScrollOnOutput: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SCROLL_ON_OUTPUT, DEFAULT_AUTO_SCROLL_ON_OUTPUT)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SCROLL_ON_OUTPUT, value).apply()

    var shiroPetCount: Int
        get() = prefs.getInt(KEY_SHIRO_PET_COUNT, DEFAULT_SHIRO_PET_COUNT)
        set(value) = prefs.edit().putInt(KEY_SHIRO_PET_COUNT, value.coerceAtLeast(0)).apply()

    var snakeHighScore: Int
        get() = prefs.getInt(KEY_SNAKE_HIGH_SCORE, DEFAULT_SNAKE_HIGH_SCORE)
        set(value) = prefs.edit().putInt(KEY_SNAKE_HIGH_SCORE, value.coerceAtLeast(0)).apply()

    var game2048BestScore: Int
        get() = prefs.getInt(KEY_GAME_2048_BEST_SCORE, 0)
        set(value) = prefs.edit().putInt(KEY_GAME_2048_BEST_SCORE, value.coerceAtLeast(0)).apply()

    var wordlePlayed: Int
        get() = prefs.getInt(KEY_WORDLE_PLAYED, 0)
        set(value) = prefs.edit().putInt(KEY_WORDLE_PLAYED, value.coerceAtLeast(0)).apply()

    var wordleWins: Int
        get() = prefs.getInt(KEY_WORDLE_WINS, 0)
        set(value) = prefs.edit().putInt(KEY_WORDLE_WINS, value.coerceAtLeast(0)).apply()

    var wordleStreak: Int
        get() = prefs.getInt(KEY_WORDLE_STREAK, 0)
        set(value) = prefs.edit().putInt(KEY_WORDLE_STREAK, value.coerceAtLeast(0)).apply()

    var wordleBestStreak: Int
        get() = prefs.getInt(KEY_WORDLE_BEST_STREAK, 0)
        set(value) = prefs.edit().putInt(KEY_WORDLE_BEST_STREAK, value.coerceAtLeast(0)).apply()

    var tttWins: Int
        get() = prefs.getInt(KEY_TTT_WINS, 0)
        set(value) = prefs.edit().putInt(KEY_TTT_WINS, value.coerceAtLeast(0)).apply()

    var tttDraws: Int
        get() = prefs.getInt(KEY_TTT_DRAWS, 0)
        set(value) = prefs.edit().putInt(KEY_TTT_DRAWS, value.coerceAtLeast(0)).apply()

    var tttLosses: Int
        get() = prefs.getInt(KEY_TTT_LOSSES, 0)
        set(value) = prefs.edit().putInt(KEY_TTT_LOSSES, value.coerceAtLeast(0)).apply()

    var arcadeMuted: Boolean
        get() = prefs.getBoolean(KEY_ARCADE_MUTED, false)
        set(value) = prefs.edit().putBoolean(KEY_ARCADE_MUTED, value).apply()

    var matrixMuted: Boolean
        get() = prefs.getBoolean(KEY_MATRIX_MUTED, false)
        set(value) = prefs.edit().putBoolean(KEY_MATRIX_MUTED, value).apply()

    var zenSoundMode: Int
        get() = prefs.getInt(KEY_ZEN_SOUND_MODE, 0)
        set(value) = prefs.edit().putInt(KEY_ZEN_SOUND_MODE, value.coerceIn(0, 3)).apply()

    var zenSoundVolume: Int
        get() = prefs.getInt(KEY_ZEN_SOUND_VOLUME, 45)
        set(value) = prefs.edit().putInt(KEY_ZEN_SOUND_VOLUME, value.coerceIn(0, 100)).apply()

    var zenTotalMinutes: Int
        get() = prefs.getInt(KEY_ZEN_TOTAL_MINUTES, 0)
        set(value) = prefs.edit().putInt(KEY_ZEN_TOTAL_MINUTES, value.coerceAtLeast(0)).apply()

    var zenSessionsCompleted: Int
        get() = prefs.getInt(KEY_ZEN_SESSIONS_COMPLETED, 0)
        set(value) = prefs.edit().putInt(KEY_ZEN_SESSIONS_COMPLETED, value.coerceAtLeast(0)).apply()

    var showShiroCorner: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SHIRO_CORNER, DEFAULT_SHOW_SHIRO_CORNER)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_SHIRO_CORNER, value).apply()

    var requireBiometricForCalls: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_CALLS, true)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_CALLS, value).apply()

    var privacyShieldEnabled: Boolean
        get() = prefs.getBoolean(KEY_PRIVACY_SHIELD, false)
        set(value) = prefs.edit().putBoolean(KEY_PRIVACY_SHIELD, value).apply()

    var appLockFailedAttempts: Int
        get() = prefs.getInt(KEY_APPLOCK_FAILS, 0)
        set(value) = prefs.edit().putInt(KEY_APPLOCK_FAILS, value.coerceAtLeast(0)).apply()

    var appLockLockoutUntilMs: Long
        get() = prefs.getLong(KEY_APPLOCK_LOCKOUT_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_APPLOCK_LOCKOUT_UNTIL, value.coerceAtLeast(0L)).apply()

    var orbitHighScore: Int
        get() = prefs.getInt(KEY_ORBIT_HIGH_SCORE, 0)
        set(value) = prefs.edit().putInt(KEY_ORBIT_HIGH_SCORE, value.coerceAtLeast(0)).apply()

    var fluxSolvedCount: Int
        get() = prefs.getInt(KEY_FLUX_SOLVED_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_FLUX_SOLVED_COUNT, value.coerceAtLeast(0)).apply()

    var fluxBestStreak: Int
        get() = prefs.getInt(KEY_FLUX_BEST_STREAK, 0)
        set(value) = prefs.edit().putInt(KEY_FLUX_BEST_STREAK, value.coerceAtLeast(0)).apply()

    var isKonamiActive: Boolean
        get() = prefs.getBoolean(KEY_KONAMI_ACTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_KONAMI_ACTIVE, value).apply()

    var preKonamiThemeId: Int
        get() = prefs.getInt(KEY_PRE_KONAMI_THEME, DEFAULT_THEME)
        set(value) = prefs.edit().putInt(KEY_PRE_KONAMI_THEME, value).apply()

    var preKonamiPrefix: String
        get() = prefs.getString(KEY_PRE_KONAMI_PREFIX, DEFAULT_USER_NAME_PREFIX) ?: DEFAULT_USER_NAME_PREFIX
        set(value) = prefs.edit().putString(KEY_PRE_KONAMI_PREFIX, value).apply()

    fun activateKonami(goldenThemeId: Int = SECRET_GOLDEN_SHIRO_ID) {
        if (!isKonamiActive) {
            preKonamiThemeId = theme
            preKonamiPrefix = userNamePrefix
        }
        val nextPrefix = if (preKonamiPrefix.contains("\u265B")) preKonamiPrefix else "\u265B $preKonamiPrefix"
        prefs.edit()
            .putBoolean(KEY_KONAMI_ACTIVE, true)
            .putInt(KEY_THEME, goldenThemeId)
            .putString(KEY_USER_NAME_PREFIX, nextPrefix)
            .apply()
    }

    fun deactivateKonami(): Boolean {
        if (!isKonamiActive) return false
        val restoreTheme = preKonamiThemeId
        val restorePrefix = preKonamiPrefix
        prefs.edit()
            .putBoolean(KEY_KONAMI_ACTIVE, false)
            .putInt(KEY_THEME, restoreTheme)
            .putString(KEY_USER_NAME_PREFIX, restorePrefix)
            .apply()
        return true
    }

    fun recordZenSession(minutesCompleted: Int) {
        if (minutesCompleted > 0) {
            zenTotalMinutes += minutesCompleted
        }
        zenSessionsCompleted += 1
    }

    fun incrementShiroPetCount(): Int {
        val next = shiroPetCount + 1
        shiroPetCount = next
        return next
    }

    fun incrementNumOfCommandsEntered(): Long {
        val next = numCommandsEntered + 1L
        prefs.edit().putLong(KEY_NUM_COMMANDS_ENTERED, next).apply()
        return next
    }

    fun getCustomThemeSlots(): List<String>? {
        val raw = prefs.getString(KEY_CUSTOM_THEME_SLOTS, null) ?: return null
        return try {
            val array = JSONArray(raw)
            if (array.length() != 8) return null
            List(8) { index -> array.getString(index) }
        } catch (_: Exception) {
            null
        }
    }

    fun setCustomThemeSlots(slots: List<String>) {
        require(slots.size == 8) { "Custom theme must contain exactly 8 hex color slots" }
        val array = JSONArray()
        slots.forEach { array.put(it) }
        prefs.edit().putString(KEY_CUSTOM_THEME_SLOTS, array.toString()).apply()
    }

    fun resetToDefaults() {
        prefs.edit().clear().apply()
    }

    private fun openPrefsSafely(context: Context): SharedPreferences {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { sp ->
                // Trigger synchronous XML parse so corrupt files are detected immediately.
                sp.all
            }
        } catch (_: Exception) {
            archiveCorruptPrefsFile(context)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun archiveCorruptPrefsFile(context: Context) {
        try {
            val dataDir = context.applicationInfo?.dataDir ?: return
            val prefsFile = File(File(dataDir, "shared_prefs"), "$PREFS_NAME.xml")
            if (prefsFile.exists()) {
                val backupFile = File(prefsFile.parentFile, "$PREFS_NAME.corrupt.${System.currentTimeMillis()}.bak")
                prefsFile.renameTo(backupFile)
            }
        } catch (_: Exception) {
            // Best-effort cleanup if storage directory is unavailable in test runners.
        }
    }

    companion object {
        const val PREFS_NAME = "yantraSP"

        const val KEY_THEME = "theme"
        const val KEY_FONT = "font"
        const val KEY_FONT_SIZE = "fontSize"
        const val KEY_USERNAME = "username"
        const val KEY_USER_NAME_PREFIX = "userNamePrefix"
        const val KEY_FULL_SCREEN = "fullScreen"
        const val KEY_DEFAULT_WALLPAPER = "defaultWallpaper"
        const val KEY_USE_SYSTEM_WALLPAPER = "useSystemWallpaper"
        const val KEY_INIT_CMD_LOG = "initCmdLog"
        const val KEY_APP_SORT_MODE = "appSortMode"
        const val KEY_HIDE_KEYBOARD_ON_ENTER = "hideKeyboardOnEnter"
        const val KEY_AUTO_EXECUTE_SECONDARY = "autoExecuteSecondary"
        const val KEY_SHOW_CWD_IN_PROMPT = "showCwdInPrompt"
        const val KEY_SHOW_ARROW_KEYS = "showArrowKeys"
        const val KEY_ARROW_KEYS_SIZE = "arrowKeysSize"
        const val KEY_SWIPE_LEFT_CMD = "swipeLeftCmd"
        const val KEY_SWIPE_RIGHT_CMD = "swipeRightCmd"
        const val KEY_NEWS_WEBSITE = "newsWebsite"
        const val KEY_APP_LOCK_PSWD = "appLockPswd"
        const val KEY_LOCALE = "locale"
        const val KEY_DISABLE_BLINKING_CURSOR = "disableBlinkingCursor"
        const val KEY_NUM_COMMANDS_ENTERED = "numCommandsEntered"
        const val KEY_AI_PROVIDER = "aiProvider"
        const val KEY_AI_MODEL = "aiModel"
        const val KEY_AI_BASE_URL = "aiBaseUrl"
        const val KEY_INIT_SCRIPT_ENABLED = "initScriptEnabled"
        const val KEY_ONBOARDING_COMPLETED = "onboardingCompleted"
        const val KEY_AUTO_SCROLL_ON_OUTPUT = "autoScrollOnOutput"
        const val KEY_SHIRO_PET_COUNT = "shiroPetCount"
        const val KEY_SNAKE_HIGH_SCORE = "snakeHighScore"
        const val KEY_GAME_2048_BEST_SCORE = "game2048BestScore"
        const val KEY_WORDLE_PLAYED = "wordlePlayed"
        const val KEY_WORDLE_WINS = "wordleWins"
        const val KEY_WORDLE_STREAK = "wordleStreak"
        const val KEY_WORDLE_BEST_STREAK = "wordleBestStreak"
        const val KEY_TTT_WINS = "tttWins"
        const val KEY_TTT_DRAWS = "tttDraws"
        const val KEY_TTT_LOSSES = "tttLosses"
        const val KEY_ARCADE_MUTED = "arcadeMuted"
        const val KEY_MATRIX_MUTED = "matrixMuted"
        const val KEY_ZEN_SOUND_MODE = "zenSoundMode"
        const val KEY_ZEN_SOUND_VOLUME = "zenSoundVolume"
        const val KEY_ZEN_TOTAL_MINUTES = "zenTotalMinutes"
        const val KEY_ZEN_SESSIONS_COMPLETED = "zenSessionsCompleted"
        const val KEY_SHOW_SHIRO_CORNER = "showShiroCorner"
        const val KEY_BIOMETRIC_CALLS = "requireBiometricForCalls"
        const val KEY_PRIVACY_SHIELD = "privacyShieldEnabled"
        const val KEY_APPLOCK_FAILS = "appLockFailedAttempts"
        const val KEY_APPLOCK_LOCKOUT_UNTIL = "appLockLockoutUntilMs"
        const val KEY_ORBIT_HIGH_SCORE = "orbitHighScore"
        const val KEY_FLUX_SOLVED_COUNT = "fluxSolvedCount"
        const val KEY_FLUX_BEST_STREAK = "fluxBestStreak"
        const val KEY_KONAMI_ACTIVE = "isKonamiActive"
        const val KEY_PRE_KONAMI_THEME = "preKonamiThemeId"
        const val KEY_PRE_KONAMI_PREFIX = "preKonamiPrefix"
        private const val KEY_CUSTOM_THEME_SLOTS = "customThemeSlotsJson"

        const val SECRET_GOLDEN_SHIRO_ID = 999
        const val DEFAULT_SHOW_SHIRO_CORNER = true

        const val DEFAULT_THEME = 0
        const val DEFAULT_FONT = "Source Code Pro"
        const val DEFAULT_FONT_SIZE = 16
        const val DEFAULT_USERNAME = "shiro"
        const val DEFAULT_USER_NAME_PREFIX = ""
        const val DEFAULT_FULL_SCREEN = false
        const val DEFAULT_DEFAULT_WALLPAPER = true
        const val DEFAULT_USE_SYSTEM_WALLPAPER = false
        const val DEFAULT_INIT_CMD_LOG = false
        const val DEFAULT_APP_SORT_MODE = 0
        const val DEFAULT_HIDE_KEYBOARD_ON_ENTER = false
        const val DEFAULT_AUTO_EXECUTE_SECONDARY = false
        const val DEFAULT_SHOW_CWD_IN_PROMPT = false
        const val DEFAULT_SHOW_ARROW_KEYS = true
        const val DEFAULT_ARROW_KEYS_SIZE = 42
        const val DEFAULT_SWIPE_LEFT_CMD = ""
        const val DEFAULT_SWIPE_RIGHT_CMD = ""
        const val DEFAULT_NEWS_WEBSITE = "https://news.google.com/"
        const val DEFAULT_APP_LOCK_PSWD = ""
        const val DEFAULT_LOCALE = "system"
        const val DEFAULT_DISABLE_BLINKING_CURSOR = false
        const val DEFAULT_NUM_COMMANDS_ENTERED = 0L
        const val DEFAULT_AI_PROVIDER = "openai"
        const val DEFAULT_AI_MODEL = ""
        const val DEFAULT_AI_BASE_URL = ""
        const val DEFAULT_INIT_SCRIPT_ENABLED = true
        const val DEFAULT_ONBOARDING_COMPLETED = false
        const val DEFAULT_AUTO_SCROLL_ON_OUTPUT = true
        const val DEFAULT_SHIRO_PET_COUNT = 0
        const val DEFAULT_SNAKE_HIGH_SCORE = 0
    }
}
