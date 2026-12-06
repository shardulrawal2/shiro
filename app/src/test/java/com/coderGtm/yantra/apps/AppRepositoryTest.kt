package com.coderGtm.yantra.apps

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.coderGtm.yantra.data.db.AppEntity
import com.coderGtm.yantra.data.db.YantraDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppRepositoryTest {

    private lateinit var db: YantraDatabase
    private lateinit var repository: AppRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = YantraDatabase.createInMemory(context)
        repository = AppRepository(
            db.appDao(),
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `optimistic recency launch moves Spotify from index 14 to index 0 immediately`() = runBlocking {
        val entities = (0..19).map { idx ->
            val label = if (idx == 14) "Spotify" else "App ${'A' + idx}"
            val pkg = if (idx == 14) "com.spotify.music" else "com.example.app$idx"
            AppEntity(
                packageName = pkg,
                activityName = "$pkg.MainActivity",
                appLabel = label,
                normalizedLabel = AppBlock.normalizeLabel(label),
                categoryLabel = if (idx == 14) "Audio" else "Other",
                lastLaunchedAt = (20 - idx).toLong() * 100L,
            )
        }
        repository.syncDiscoveredApps(entities, AppRepository.SORT_RECENCY)

        val initialList = repository.appsFlow.value
        assertEquals(20, initialList.size)
        val spotify = initialList.first { it.packageName == "com.spotify.music" }
        assertEquals(14, initialList.indexOf(spotify))

        repository.recordLaunchOptimistic(spotify, AppRepository.SORT_RECENCY, launchedAtMs = 9_999_999L)

        val updatedList = repository.appsFlow.value
        assertEquals("com.spotify.music", updatedList[0].packageName)
        assertEquals(1, updatedList[0].launchCount)
        assertEquals(9_999_999L, updatedList[0].lastLaunchedAt)

        // Verify persisted asynchronously into Room too
        val persisted = db.appDao().getByPackage("com.spotify.music").first()
        assertEquals(1, persisted.launchCount)
        assertEquals(9_999_999L, persisted.lastLaunchedAt)
    }

    @Test
    fun `alphabetical sort preserves alphabetical order on launch`() = runBlocking {
        val entities = listOf(
            AppEntity(packageName = "com.z", activityName = "A", appLabel = "Zeta", normalizedLabel = "zeta"),
            AppEntity(packageName = "com.a", activityName = "A", appLabel = "Alpha", normalizedLabel = "alpha"),
            AppEntity(packageName = "com.m", activityName = "A", appLabel = "Middle", normalizedLabel = "middle"),
        )
        repository.syncDiscoveredApps(entities, AppRepository.SORT_ALPHABETICAL)

        val zeta = repository.appsFlow.value.last()
        assertEquals("Zeta", zeta.appLabel)

        repository.recordLaunchOptimistic(zeta, AppRepository.SORT_ALPHABETICAL, launchedAtMs = 5_000L)

        assertEquals(listOf("Alpha", "Middle", "Zeta"), repository.appsFlow.value.map { it.appLabel })
        assertEquals(1, repository.appsFlow.value.last().launchCount)
    }

    @Test
    fun `running syncInstalledApps twice enforces uniqueness without duplicate rows`() = runBlocking {
        val batch = listOf(
            AppEntity(
                packageName = "com.whatsapp",
                activityName = "com.whatsapp.Main",
                appLabel = "WhatsApp",
                normalizedLabel = "whatsapp",
                categoryLabel = "Social",
                profileSerial = 0L,
            ),
            // Duplicate in-memory entry (e.g. from redundant OEM profile/activity query)
            AppEntity(
                packageName = "com.whatsapp",
                activityName = "com.whatsapp.Main",
                appLabel = "WhatsApp",
                normalizedLabel = "whatsapp",
                categoryLabel = "Social",
                profileSerial = 0L,
            ),
            AppEntity(
                packageName = "com.whatsapp",
                activityName = "com.whatsapp.Main",
                appLabel = "WhatsApp",
                normalizedLabel = "whatsapp",
                categoryLabel = "Social",
                profileSerial = 999L,
                isCloneProfile = true,
            ),
        )

        repository.syncDiscoveredApps(batch, AppRepository.SORT_ALPHABETICAL)
        repository.syncDiscoveredApps(batch, AppRepository.SORT_ALPHABETICAL)

        val rows = db.appDao().getAllApps()
        assertEquals(2, rows.size)
        assertEquals(2, repository.appsFlow.value.size)
        assertEquals(1, rows.count { it.profileSerial == 0L })
        assertEquals(1, rows.count { it.profileSerial == 999L && it.isCloneProfile })
    }
}
