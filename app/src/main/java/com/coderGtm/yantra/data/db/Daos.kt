package com.coderGtm.yantra.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM installed_apps WHERE is_hidden = 0 ORDER BY normalized_label ASC")
    suspend fun getVisibleAppsAlpha(): List<AppEntity>

    @Query("SELECT * FROM installed_apps WHERE is_hidden = 0 ORDER BY last_launched_at DESC, normalized_label ASC")
    suspend fun getVisibleAppsRecency(): List<AppEntity>

    @Query("SELECT * FROM installed_apps")
    suspend fun getAllApps(): List<AppEntity>

    @Query("SELECT * FROM installed_apps WHERE package_name = :packageName")
    suspend fun getByPackage(packageName: String): List<AppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(apps: List<AppEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: AppEntity): Long

    @Update
    suspend fun update(app: AppEntity)

    @Query("UPDATE installed_apps SET launch_count = launch_count + 1, last_launched_at = :launchedAt WHERE id = :id")
    suspend fun recordLaunch(id: Long, launchedAt: Long)

    @Query("DELETE FROM installed_apps WHERE package_name = :packageName AND profile_serial = :profileSerial")
    suspend fun deleteByPackageAndProfile(packageName: String, profileSerial: Long)

    @Query("DELETE FROM installed_apps WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM installed_apps")
    suspend fun clearAll()
}

@Dao
interface AliasDao {
    @Query("SELECT * FROM aliases ORDER BY alias_name ASC")
    suspend fun getAll(): List<AliasEntity>

    @Query("SELECT * FROM aliases ORDER BY alias_name ASC")
    fun observeAll(): Flow<List<AliasEntity>>

    @Query("SELECT * FROM aliases WHERE LOWER(alias_name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): AliasEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alias: AliasEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(aliases: List<AliasEntity>)

    @Query("DELETE FROM aliases WHERE LOWER(alias_name) = LOWER(:name)")
    suspend fun deleteByName(name: String): Int

    @Query("DELETE FROM aliases")
    suspend fun clearAll()
}

@Dao
interface PrimarySuggestionDao {
    @Query("SELECT * FROM primary_suggestions ORDER BY sort_order ASC")
    suspend fun getAll(): List<PrimarySuggestionEntity>

    @Query("SELECT * FROM primary_suggestions WHERE is_visible = 1 ORDER BY sort_order ASC")
    suspend fun getVisible(): List<PrimarySuggestionEntity>

    @Query("SELECT * FROM primary_suggestions WHERE is_visible = 1 ORDER BY sort_order ASC")
    fun observeVisible(): Flow<List<PrimarySuggestionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PrimarySuggestionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PrimarySuggestionEntity>)

    @Query("DELETE FROM primary_suggestions WHERE token = :token")
    suspend fun deleteByToken(token: String)

    @Query("DELETE FROM primary_suggestions")
    suspend fun clearAll()
}

@Dao
interface CommandHistoryDao {
    @Query("SELECT * FROM command_history ORDER BY executed_at DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 500): List<CommandHistoryEntity>

    @Insert
    suspend fun insert(entry: CommandHistoryEntity): Long

    @Query(
        "DELETE FROM command_history WHERE id NOT IN (" +
            "SELECT id FROM command_history ORDER BY executed_at DESC, id DESC LIMIT :maxEntries" +
            ")",
    )
    suspend fun pruneBeyond(maxEntries: Int = 500)

    @Transaction
    suspend fun insertAndPrune(entry: CommandHistoryEntity, maxEntries: Int = 500): Long {
        val insertedId = insert(entry)
        pruneBeyond(maxEntries)
        return insertedId
    }

    @Query("DELETE FROM command_history")
    suspend fun clearAll()
}

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos ORDER BY is_completed ASC, priority DESC, created_at ASC")
    suspend fun getAll(): List<TodoEntity>

    @Insert
    suspend fun insert(todo: TodoEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(todos: List<TodoEntity>)

    @Update
    suspend fun update(todo: TodoEntity)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM todos WHERE is_completed = 1")
    suspend fun clearCompleted(): Int

    @Query("DELETE FROM todos")
    suspend fun clearAll()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY updated_at DESC")
    suspend fun getAll(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NoteEntity?

    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(notes: List<NoteEntity>)

    @Update
    suspend fun update(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM notes")
    suspend fun clearAll()
}

@Dao
interface CustomThemeDao {
    @Query("SELECT * FROM custom_themes ORDER BY updated_at DESC")
    suspend fun getAll(): List<CustomThemeEntity>

    @Query("SELECT * FROM custom_themes WHERE is_active = 1 LIMIT 1")
    suspend fun getActive(): CustomThemeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(theme: CustomThemeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(themes: List<CustomThemeEntity>)

    @Query("DELETE FROM custom_themes WHERE name = :name")
    suspend fun deleteByName(name: String): Int

    @Query("DELETE FROM custom_themes")
    suspend fun clearAll()
}

@Dao
interface UserScriptDao {
    @Query("SELECT * FROM user_scripts ORDER BY script_type ASC, script_name ASC")
    suspend fun getAll(): List<UserScriptEntity>

    @Query("SELECT * FROM user_scripts WHERE script_name = :name LIMIT 1")
    suspend fun getByName(name: String): UserScriptEntity?

    @Query("SELECT * FROM user_scripts WHERE script_type = :type ORDER BY script_name ASC")
    suspend fun getByType(type: String): List<UserScriptEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(script: UserScriptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(scripts: List<UserScriptEntity>)

    @Query("DELETE FROM user_scripts WHERE script_name = :name")
    suspend fun deleteByName(name: String): Int

    @Query("DELETE FROM user_scripts")
    suspend fun clearAll()
}

@Dao
interface SearchEngineDao {
    @Query("SELECT * FROM search_engines ORDER BY is_default DESC, engine_key ASC")
    suspend fun getAll(): List<SearchEngineEntity>

    @Query("SELECT * FROM search_engines WHERE LOWER(engine_key) = LOWER(:key) LIMIT 1")
    suspend fun findByKey(key: String): SearchEngineEntity?

    @Query("SELECT * FROM search_engines WHERE is_default = 1 LIMIT 1")
    suspend fun getDefault(): SearchEngineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(engine: SearchEngineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(engines: List<SearchEngineEntity>)

    @Query("DELETE FROM search_engines")
    suspend fun clearAll()
}

@Dao
interface ApiCacheDao {
    @Query("SELECT * FROM api_cache WHERE cache_key = :key AND expires_at > :nowMs LIMIT 1")
    suspend fun getFresh(key: String, nowMs: Long): ApiCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: ApiCacheEntity)

    @Query("DELETE FROM api_cache WHERE expires_at <= :nowMs")
    suspend fun pruneExpired(nowMs: Long): Int

    @Query("DELETE FROM api_cache")
    suspend fun clearAll()
}
