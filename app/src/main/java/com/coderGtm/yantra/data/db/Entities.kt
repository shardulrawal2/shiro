package com.coderGtm.yantra.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "installed_apps",
    indices = [
        Index(
            name = "idx_apps_unique_entry",
            value = ["package_name", "activity_name", "profile_serial", "shortcut_id"],
            unique = true,
        ),
        Index(name = "idx_apps_recency", value = ["is_hidden", "last_launched_at"]),
        Index(name = "idx_apps_alpha", value = ["is_hidden", "normalized_label"]),
        Index(name = "idx_apps_category", value = ["category_label", "normalized_label"]),
    ],
)
data class AppEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "activity_name")
    val activityName: String,
    @ColumnInfo(name = "app_label")
    val appLabel: String,
    @ColumnInfo(name = "normalized_label")
    val normalizedLabel: String,
    @ColumnInfo(name = "category_label")
    val categoryLabel: String = "Other",
    @ColumnInfo(name = "profile_serial")
    val profileSerial: Long = 0L,
    @ColumnInfo(name = "is_work_profile")
    val isWorkProfile: Boolean = false,
    @ColumnInfo(name = "is_private_space")
    val isPrivateSpace: Boolean = false,
    @ColumnInfo(name = "is_clone_profile", defaultValue = "0")
    val isCloneProfile: Boolean = false,
    @ColumnInfo(name = "is_pinned_shortcut")
    val isPinnedShortcut: Boolean = false,
    @ColumnInfo(name = "shortcut_id", defaultValue = "")
    val shortcutId: String = "",
    @ColumnInfo(name = "launch_count")
    val launchCount: Int = 0,
    @ColumnInfo(name = "last_launched_at")
    val lastLaunchedAt: Long = 0L,
    @ColumnInfo(name = "is_hidden")
    val isHidden: Boolean = false,
)

@Entity(tableName = "aliases")
data class AliasEntity(
    @PrimaryKey
    @ColumnInfo(name = "alias_name")
    val aliasName: String,
    @ColumnInfo(name = "command_expansion")
    val commandExpansion: String,
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(
    tableName = "primary_suggestions",
    indices = [
        Index(name = "idx_suggestions_order", value = ["is_visible", "sort_order"]),
    ],
)
data class PrimarySuggestionEntity(
    @PrimaryKey
    @ColumnInfo(name = "token")
    val token: String,
    @ColumnInfo(name = "token_type")
    val tokenType: String,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @ColumnInfo(name = "is_visible")
    val isVisible: Boolean = true,
)

@Entity(
    tableName = "command_history",
    indices = [
        Index(name = "idx_history_recent", value = ["executed_at"]),
    ],
)
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "raw_command")
    val rawCommand: String,
    @ColumnInfo(name = "executed_at")
    val executedAt: Long,
    @ColumnInfo(name = "exit_status")
    val exitStatus: Int = 0,
)

@Entity(
    tableName = "todos",
    indices = [
        Index(name = "idx_todos_status", value = ["is_completed", "created_at"]),
    ],
)
data class TodoEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean = false,
    @ColumnInfo(name = "priority")
    val priority: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
)

@Entity(
    tableName = "notes",
    indices = [
        Index(name = "idx_notes_updated", value = ["updated_at"]),
    ],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "tags_csv")
    val tagsCsv: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(
    tableName = "custom_themes",
    indices = [
        Index(name = "idx_custom_themes_name", value = ["name"], unique = true),
    ],
)
data class CustomThemeEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "theme_id")
    val themeId: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "bg_hex")
    val bgHex: String,
    @ColumnInfo(name = "cmd_hex")
    val cmdHex: String,
    @ColumnInfo(name = "suggestions_hex")
    val suggestionsHex: String,
    @ColumnInfo(name = "input_accent_hex")
    val inputAccentHex: String,
    @ColumnInfo(name = "stdout_hex")
    val stdoutHex: String,
    @ColumnInfo(name = "error_hex")
    val errorHex: String,
    @ColumnInfo(name = "success_hex")
    val successHex: String,
    @ColumnInfo(name = "warning_hex")
    val warningHex: String,
    @ColumnInfo(name = "is_active")
    val isActive: Boolean = false,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(tableName = "user_scripts")
data class UserScriptEntity(
    @PrimaryKey
    @ColumnInfo(name = "script_name")
    val scriptName: String,
    @ColumnInfo(name = "script_type")
    val scriptType: String,
    @ColumnInfo(name = "source_code")
    val sourceCode: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(tableName = "search_engines")
data class SearchEngineEntity(
    @PrimaryKey
    @ColumnInfo(name = "engine_key")
    val engineKey: String,
    @ColumnInfo(name = "url_template")
    val urlTemplate: String,
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,
)

@Entity(
    tableName = "api_cache",
    indices = [
        Index(name = "idx_api_cache_expiry", value = ["expires_at"]),
    ],
)
data class ApiCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "fetched_at")
    val fetchedAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long,
)
