package com.coderGtm.yantra.search

import com.coderGtm.yantra.apps.AppBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

class FuzzyMatcherTest {

    private fun makeApp(index: Int, label: String, pkg: String = "com.example.app$index"): AppBlock {
        return AppBlock(
            id = index.toLong(),
            packageName = pkg,
            activityName = "$pkg.MainActivity",
            appLabel = label,
            normalizedLabel = AppBlock.normalizeLabel(label),
            categoryLabel = "Other",
            profileSerial = 0L,
            isWorkProfile = false,
            isPrivateSpace = false,
            isPinnedShortcut = false,
            shortcutId = "",
            launchCount = 0,
            lastLaunchedAt = 0L,
            isHidden = false,
        )
    }

    @Test
    fun `launch spot ranks Spotify highest deterministically`() {
        val apps = listOf(
            makeApp(1, "Settings"),
            makeApp(2, "YouTube"),
            makeApp(3, "SpotHero Parking"),
            makeApp(4, "Spotify", "com.spotify.music"),
            makeApp(5, "Spaceflight Now"),
            makeApp(6, "Google Maps"),
        )

        val ranked = FuzzyMatcher.rankApps("spot", apps)
        assertTrue(ranked.isNotEmpty())
        assertEquals("Spotify", ranked.first().app.appLabel)
        assertEquals("Spotify", FuzzyMatcher.findBestApp("spot", apps)?.appLabel)
    }

    @Test
    fun `fuzzy matching 500 apps completes in under 5 ms`() {
        val apps500 = (1..499).map { idx ->
            makeApp(idx, "Utility App Number $idx")
        } + makeApp(500, "Spotify", "com.spotify.music")

        // Warm up JIT
        repeat(10) {
            FuzzyMatcher.rankApps("spot", apps500)
            FuzzyMatcher.findBestApp("spot", apps500)
        }

        var bestMatch: AppBlock? = null
        val elapsedNanos = measureNanoTime {
            bestMatch = FuzzyMatcher.findBestApp("spot", apps500)
        }
        val elapsedMs = elapsedNanos / 1_000_000.0

        assertNotNull(bestMatch)
        assertEquals("Spotify", bestMatch?.appLabel)
        assertTrue("Expected <= 5.0 ms over 500 apps, took $elapsedMs ms", elapsedMs <= 5.0)
    }

    @Test
    fun `regex special character fuzzing never throws PatternSyntaxException`() {
        val hostileQueries = listOf(
            "[",
            "(",
            "*",
            "\\",
            "+",
            "?",
            "^",
            "$",
            "[(*\\+?^$",
            "((unclosed",
            "foo\\bar",
            ".*+",
        )

        hostileQueries.forEach { query ->
            val regex = FuzzyMatcher.buildSafeSearchRegex(query)
            assertNotNull(regex)
            assertTrue(FuzzyMatcher.safeContainsFilter(query, "prefix $query suffix"))
            assertFalse(FuzzyMatcher.safeContainsFilter(query, "Spotify"))
        }
    }

    @Test
    fun `acronym and diacritic normalization matching works`() {
        val apps = listOf(
            makeApp(1, "Google Maps"),
            makeApp(2, "YouTube"),
            makeApp(3, "YouTube Music"),
            makeApp(4, "Pokémon GO"),
            makeApp(5, "Settings"),
        )

        assertEquals("Google Maps", FuzzyMatcher.findBestApp("gm", apps)?.appLabel)
        assertEquals("YouTube Music", FuzzyMatcher.findBestApp("ytm", apps)?.appLabel)
        assertEquals("Pokémon GO", FuzzyMatcher.findBestApp("pokemon", apps)?.appLabel)
    }
}
