package com.coderGtm.yantra.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.data.db.AliasEntity
import com.coderGtm.yantra.data.db.ApiCacheEntity
import com.coderGtm.yantra.data.db.AppEntity
import com.coderGtm.yantra.data.db.CustomThemeEntity
import com.coderGtm.yantra.data.db.NoteEntity
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.data.db.SearchEngineEntity
import com.coderGtm.yantra.data.db.TodoEntity
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.data.repository.HistoryRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YantraDatabaseTest {

    private lateinit var db: YantraDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = YantraDatabase.createInMemory(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `initial database creation seeds search engines and primary suggestions`() = runBlocking {
        val engines = db.searchEngineDao().getAll()
        assertEquals(setOf("google", "ddg", "youtube", "wiki", "github"), engines.map { it.engineKey }.toSet())
        assertEquals("google", db.searchEngineDao().getDefault()?.engineKey)

        val suggestions = db.primarySuggestionDao().getVisible()
        assertEquals(10, suggestions.size)
        assertEquals("launch", suggestions.first().token)
    }

    @Test
    fun `crud across all 10 room daos succeeds`() = runBlocking {
        val now = 1_796_476_500_000L

        // 1. AppDao
        val appId = db.appDao().upsert(
            AppEntity(
                packageName = "com.spotify.music",
                activityName = "com.spotify.music.MainActivity",
                appLabel = "Spotify",
                normalizedLabel = "spotify",
                categoryLabel = "Audio",
            ),
        )
        assertTrue(appId > 0)
        assertEquals(1, db.appDao().getVisibleAppsAlpha().size)

        // 2. AliasDao
        db.aliasDao().upsert(AliasEntity("yts", "search -e=youtube", isDefault = false, createdAt = now, updatedAt = now))
        assertEquals("search -e=youtube", db.aliasDao().findByName("YTS")?.commandExpansion)
        assertEquals(1, db.aliasDao().deleteByName("yts"))

        // 3. PrimarySuggestionDao
        db.primarySuggestionDao().upsert(PrimarySuggestionEntity("termux", "COMMAND", 10, isVisible = true))
        assertTrue(db.primarySuggestionDao().getVisible().any { it.token == "termux" })

        // 4. CommandHistoryDao
        db.commandHistoryDao().insertAndPrune(
            com.coderGtm.yantra.data.db.CommandHistoryEntity(rawCommand = "echo hi", executedAt = now, exitStatus = 0),
        )
        assertEquals("echo hi", db.commandHistoryDao().getRecent().first().rawCommand)

        // 5. TodoDao
        val todoId = db.todoDao().insert(TodoEntity(title = "Ship Phase 2", createdAt = now))
        val todo = db.todoDao().getAll().first { it.id == todoId }
        db.todoDao().update(todo.copy(isCompleted = true, completedAt = now + 1000))
        assertEquals(1, db.todoDao().clearCompleted())

        // 6. NoteDao
        val noteId = db.noteDao().insert(NoteEntity(title = "Ideas", body = "CLI launcher notes", tagsCsv = "dev", createdAt = now, updatedAt = now))
        assertNotNull(db.noteDao().getById(noteId))
        assertEquals(1, db.noteDao().deleteById(noteId))

        // 7. CustomThemeDao
        db.customThemeDao().upsert(
            CustomThemeEntity(
                name = "Matrix",
                bgHex = "#000000",
                cmdHex = "#00FF41",
                suggestionsHex = "#00C853",
                inputAccentHex = "#2FF589",
                stdoutHex = "#A5D6A7",
                errorHex = "#FF1744",
                successHex = "#00E676",
                warningHex = "#EEFF41",
                isActive = true,
                updatedAt = now,
            ),
        )
        assertEquals("Matrix", db.customThemeDao().getActive()?.name)

        // 8. UserScriptDao
        db.userScriptDao().upsert(UserScriptEntity("init", "INIT", "echo READY", createdAt = now, updatedAt = now))
        assertEquals("echo READY", db.userScriptDao().getByName("init")?.sourceCode)

        // 9. SearchEngineDao
        db.searchEngineDao().upsert(SearchEngineEntity("arch", "https://wiki.archlinux.org/index.php?search=%s", false))
        assertNotNull(db.searchEngineDao().findByKey("arch"))

        // 10. ApiCacheDao
        db.apiCacheDao().put(ApiCacheEntity("weather:chennai", "{\"temp\":27}", fetchedAt = now, expiresAt = now + 900_000L))
        assertNotNull(db.apiCacheDao().getFresh("weather:chennai", now + 1000L))
        assertNull(db.apiCacheDao().getFresh("weather:chennai", now + 900_001L))
    }

    @Test
    fun `history repository caps at 500 entries and navigates cursor cleanly`() = runBlocking {
        val repo = HistoryRepository(db.commandHistoryDao(), maxEntries = 500)

        for (i in 1..520) {
            repo.recordCommand("cmd_$i", executedAtMs = i.toLong())
        }

        val all = repo.getAllRecent()
        assertEquals(500, all.size)
        assertEquals("cmd_520", all.first())
        assertEquals("cmd_21", all.last())
        assertEquals(500, db.commandHistoryDao().getRecent(600).size)

        // Cursor navigation: ▲ steps up from newest, ▼ steps down and -1 returns ""
        assertEquals("cmd_520", repo.stepUp())
        assertEquals(0, repo.currentCursor)
        assertEquals("cmd_519", repo.stepUp())
        assertEquals(1, repo.currentCursor)
        assertEquals("cmd_520", repo.stepDown())
        assertEquals(0, repo.currentCursor)
        assertEquals("", repo.stepDown())
        assertEquals(-1, repo.currentCursor)
    }
}
