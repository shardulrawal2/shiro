package com.coderGtm.yantra.terminal

import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEngineTest {

    private fun app(label: String, pkg: String = "com.example.${label.lowercase()}") = AppBlock(
        id = 1L,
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

    @Test
    fun `idle input shows only visible ordered primary suggestions`() {
        val primaries = listOf(
            PrimarySuggestionEntity("clear", "COMMAND", 2, isVisible = true),
            PrimarySuggestionEntity("hidden_cmd", "COMMAND", 1, isVisible = false),
            PrimarySuggestionEntity("launch", "COMMAND", 0, isVisible = true),
        )

        val chips = SuggestionEngine.computeSuggestions("", primaries, emptyList())
        assertEquals(listOf("launch", "clear"), chips.map { it.displayLabel })
        assertTrue(chips.all { it.kind == SuggestionKind.PRIMARY })
    }

    @Test
    fun `tapping secondary app chip replaces partial token without duplication`() {
        val apps = listOf(app("Spotify", "com.spotify.music"), app("Google Maps"))
        val chips = SuggestionEngine.computeSuggestions("launch spo", emptyList(), apps)
        assertTrue(chips.isNotEmpty())
        val spotifyChip = chips.first()
        assertEquals("Spotify", spotifyChip.insertionToken)
        assertTrue(spotifyChip.overrideLastWord)

        val replaced = SuggestionEngine.applySuggestionChip("launch spo", spotifyChip)
        assertEquals("launch Spotify", replaced)

        val multiWordChips = SuggestionEngine.computeSuggestions("launch google ma", emptyList(), apps)
        val mapsChip = multiWordChips.first { it.insertionToken == "Google Maps" }
        assertEquals("launch Google Maps", SuggestionEngine.applySuggestionChip("launch google ma", mapsChip))
    }

    @Test
    fun `tapping secondary sub-arg chip replaces only trailing word`() {
        val chips = SuggestionEngine.computeSuggestions("list ap", emptyList(), emptyList())
        val appsChip = chips.first { it.insertionToken == "apps" }
        assertEquals("list apps", SuggestionEngine.applySuggestionChip("list ap", appsChip))

        val flagChips = SuggestionEngine.computeSuggestions("list apps -", emptyList(), emptyList())
        val pFlagChip = flagChips.first { it.insertionToken == "-p" }
        assertEquals("list apps -p", SuggestionEngine.applySuggestionChip("list apps -", pFlagChip))
    }

    @Test
    fun `call without fetched contacts returns BOLD_ITALIC warning hint`() {
        val chips = SuggestionEngine.computeSuggestions(
            input = "call alice",
            primaryItems = emptyList(),
            apps = emptyList(),
            contacts = emptyList(),
            contactsFetched = false,
        )
        assertEquals(1, chips.size)
        val hint = chips.first()
        assertEquals(SuggestionKind.WARNING_HINT, hint.kind)
        assertTrue(hint.isBoldItalic)
        assertNull(SuggestionEngine.applySuggestionChip("call alice", hint))
    }

    @Test
    fun `hostile regex chars in secondary query never crash suggestion engine`() {
        val apps = listOf(app("Spotify"), app("Calc [Pro]"))
        val chips = SuggestionEngine.computeSuggestions("launch [*(", emptyList(), apps)
        assertTrue(chips.isEmpty())

        val bracketChips = SuggestionEngine.computeSuggestions("launch [Pro", emptyList(), apps)
        assertEquals("Calc [Pro]", bracketChips.first().insertionToken)
    }
}
