package com.coderGtm.yantra.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.data.db.AliasEntity
import com.coderGtm.yantra.data.db.NoteEntity
import com.coderGtm.yantra.data.db.TodoEntity
import com.coderGtm.yantra.data.db.UserScriptEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShiroBackupManagerTest {

    private lateinit var context: Context
    private lateinit var db: YantraDatabase
    private lateinit var prefs: YantraPrefs

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = YantraDatabase.createInMemory(context)
        prefs = YantraPrefs(context).apply { resetToDefaults() }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `encrypted shirobak export and import restores prefs and room tables`() = runBlocking {
        val now = 1_000_000L
        prefs.username = "shiro_pro"
        prefs.theme = 7
        prefs.swipeLeftCmd = "battery -bar"
        db.aliasDao().upsert(AliasEntity("b", "battery -bar", isDefault = false, now, now))
        db.noteDao().insert(NoteEntity(title = "Keys", body = "Encrypted ok", createdAt = now, updatedAt = now))
        db.todoDao().insert(TodoEntity(title = "Verify backup", createdAt = now))
        db.userScriptDao().upsert(UserScriptEntity("boot", "USER", "shiro.print('ok')", now, now))

        val encrypted = ShiroBackupManager.exportEncrypted(prefs, db, "StrongPass!42")
        assertTrue(String(encrypted.take(9).toByteArray()) == "SHIROBAK1")

        // Wipe local state completely before restore
        prefs.resetToDefaults()
        db.aliasDao().clearAll()
        db.noteDao().clearAll()
        db.todoDao().clearAll()
        db.userScriptDao().clearAll()

        val summary = ShiroBackupManager.importEncrypted(encrypted, "StrongPass!42", prefs, db)
        assertEquals(1, summary.aliasesCount)
        assertEquals(1, summary.notesCount)
        assertEquals(1, summary.todosCount)
        assertEquals(1, summary.scriptsCount)
        assertEquals("shiro_pro", prefs.username)
        assertEquals(7, prefs.theme)
        assertEquals("battery -bar", prefs.swipeLeftCmd)
        assertEquals("Encrypted ok", db.noteDao().getAll().first().body)
    }

    @Test
    fun `wrong password rejects AEAD decryption cleanly`() = runBlocking {
        val encrypted = ShiroBackupManager.exportEncrypted(prefs, db, "CorrectHorse99")
        var failed = false
        try {
            ShiroBackupManager.importEncrypted(encrypted, "WrongPass", prefs, db)
        } catch (e: IllegalArgumentException) {
            failed = e.message?.contains("Wrong backup password") == true
        }
        assertTrue(failed)
    }
}
