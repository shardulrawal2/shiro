package com.coderGtm.yantra.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AppEntity::class,
        AliasEntity::class,
        PrimarySuggestionEntity::class,
        CommandHistoryEntity::class,
        TodoEntity::class,
        NoteEntity::class,
        CustomThemeEntity::class,
        UserScriptEntity::class,
        SearchEngineEntity::class,
        ApiCacheEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class YantraDatabase : RoomDatabase() {

    abstract fun appDao(): AppDao
    abstract fun aliasDao(): AliasDao
    abstract fun primarySuggestionDao(): PrimarySuggestionDao
    abstract fun commandHistoryDao(): CommandHistoryDao
    abstract fun todoDao(): TodoDao
    abstract fun noteDao(): NoteDao
    abstract fun customThemeDao(): CustomThemeDao
    abstract fun userScriptDao(): UserScriptDao
    abstract fun searchEngineDao(): SearchEngineDao
    abstract fun apiCacheDao(): ApiCacheDao

    companion object {
        const val DATABASE_NAME = "yantra_v11.db"

        val DEFAULT_SEARCH_ENGINES = listOf(
            SearchEngineEntity("google", "https://www.google.com/search?q=%s", isDefault = true),
            SearchEngineEntity("ddg", "https://duckduckgo.com/?q=%s", isDefault = false),
            SearchEngineEntity("youtube", "https://www.youtube.com/results?search_query=%s", isDefault = false),
            SearchEngineEntity("wiki", "https://en.wikipedia.org/w/index.php?search=%s", isDefault = false),
            SearchEngineEntity("github", "https://github.com/search?q=%s", isDefault = false),
        )

        val DEFAULT_PRIMARY_SUGGESTIONS = listOf(
            PrimarySuggestionEntity("launch", "COMMAND", 0, true),
            PrimarySuggestionEntity("help", "COMMAND", 1, true),
            PrimarySuggestionEntity("call", "COMMAND", 2, true),
            PrimarySuggestionEntity("themes", "COMMAND", 3, true),
            PrimarySuggestionEntity("fonts", "COMMAND", 4, true),
            PrimarySuggestionEntity("settings", "COMMAND", 5, true),
            PrimarySuggestionEntity("list", "COMMAND", 6, true),
            PrimarySuggestionEntity("weather", "COMMAND", 7, true),
            PrimarySuggestionEntity("todo", "COMMAND", 8, true),
            PrimarySuggestionEntity("calc", "COMMAND", 9, true),
        )

        @Volatile
        private var instance: YantraDatabase? = null

        @Volatile
        private var instanceAppContext: Context? = null

        fun getInstance(context: Context): YantraDatabase {
            val appCtx = context.applicationContext
            val existing = instance
            if (existing != null && instanceAppContext === appCtx) {
                return existing
            }
            return synchronized(this) {
                val again = instance
                if (again != null && instanceAppContext === appCtx) {
                    again
                } else {
                    runCatching { again?.close() }
                    buildDatabase(appCtx, inMemory = false).also {
                        instance = it
                        instanceAppContext = appCtx
                    }
                }
            }
        }

        fun createInMemory(context: Context): YantraDatabase {
            return buildDatabase(context.applicationContext, inMemory = true)
        }

        private fun buildDatabase(context: Context, inMemory: Boolean): YantraDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context, YantraDatabase::class.java)
                    .allowMainThreadQueries()
            } else {
                Room.databaseBuilder(context, YantraDatabase::class.java, DATABASE_NAME)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
            }
            return builder
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigrationOnDowngrade(true)
                .addCallback(SeedCallback())
                .build()
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `installed_apps_v2` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `package_name` TEXT NOT NULL,
                        `activity_name` TEXT NOT NULL,
                        `app_label` TEXT NOT NULL,
                        `normalized_label` TEXT NOT NULL,
                        `category_label` TEXT NOT NULL,
                        `profile_serial` INTEGER NOT NULL,
                        `is_work_profile` INTEGER NOT NULL,
                        `is_private_space` INTEGER NOT NULL,
                        `is_clone_profile` INTEGER NOT NULL DEFAULT 0,
                        `is_pinned_shortcut` INTEGER NOT NULL,
                        `shortcut_id` TEXT NOT NULL DEFAULT '',
                        `launch_count` INTEGER NOT NULL,
                        `last_launched_at` INTEGER NOT NULL,
                        `is_hidden` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `installed_apps_v2` (
                        `id`, `package_name`, `activity_name`, `app_label`, `normalized_label`,
                        `category_label`, `profile_serial`, `is_work_profile`, `is_private_space`,
                        `is_clone_profile`, `is_pinned_shortcut`, `shortcut_id`,
                        `launch_count`, `last_launched_at`, `is_hidden`
                    )
                    SELECT
                        MIN(`id`),
                        `package_name`,
                        `activity_name`,
                        `app_label`,
                        `normalized_label`,
                        `category_label`,
                        `profile_serial`,
                        MAX(`is_work_profile`),
                        MAX(`is_private_space`),
                        0,
                        MAX(`is_pinned_shortcut`),
                        COALESCE(`shortcut_id`, ''),
                        MAX(`launch_count`),
                        MAX(`last_launched_at`),
                        MAX(`is_hidden`)
                    FROM `installed_apps`
                    GROUP BY `package_name`, `activity_name`, `profile_serial`, COALESCE(`shortcut_id`, '')
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `installed_apps`")
                db.execSQL("ALTER TABLE `installed_apps_v2` RENAME TO `installed_apps`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `idx_apps_unique_entry` ON `installed_apps` (`package_name`, `activity_name`, `profile_serial`, `shortcut_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `idx_apps_recency` ON `installed_apps` (`is_hidden`, `last_launched_at`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `idx_apps_alpha` ON `installed_apps` (`is_hidden`, `normalized_label`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `idx_apps_category` ON `installed_apps` (`category_label`, `normalized_label`)",
                )
            }
        }

        internal fun seedDefaults(db: SupportSQLiteDatabase) {
            DEFAULT_SEARCH_ENGINES.forEach { engine ->
                db.execSQL(
                    "INSERT OR IGNORE INTO search_engines (engine_key, url_template, is_default) VALUES (?, ?, ?)",
                    arrayOf<Any>(engine.engineKey, engine.urlTemplate, if (engine.isDefault) 1 else 0),
                )
            }
            DEFAULT_PRIMARY_SUGGESTIONS.forEach { suggestion ->
                db.execSQL(
                    "INSERT OR IGNORE INTO primary_suggestions (token, token_type, sort_order, is_visible) VALUES (?, ?, ?, ?)",
                    arrayOf<Any>(
                        suggestion.token,
                        suggestion.tokenType,
                        suggestion.sortOrder,
                        if (suggestion.isVisible) 1 else 0,
                    ),
                )
            }
        }

        private class SeedCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedDefaults(db)
            }
        }
    }
}
