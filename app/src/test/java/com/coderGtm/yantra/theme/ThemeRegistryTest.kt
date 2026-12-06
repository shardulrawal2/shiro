package com.coderGtm.yantra.theme

import com.coderGtm.yantra.prefs.YantraPrefs
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeRegistryTest {

    @Test
    fun `all 19 built-in theme palettes parse cleanly into 8 valid ARGB colors`() {
        val expectedNames = setOf(
            "Dark",
            "Light / E-Ink",
            "Hacker",
            "Dracula",
            "Gruvbox",
            "Everforest",
            "PowerShell",
            "Ubuntu",
            "Monokai",
            "Solarized",
            "Ocean",
            "Material",
            "Green",
            "Red",
            "Blue",
            "Yellow",
            "Purple",
            "Orange",
            "Pink",
            "Bauhaus",
            "Swiss Typographic",
            "Neo-Brutalist",
            "Wabi-Sabi Paper",
            "Nordic Minimal",
            "Synthwave 84",
            "Pip-Boy CRT",
            "Amber P3 CRT",
            "Shiro Signature",
            "Catppuccin Mocha",
        )

        assertEquals(29, ThemeRegistry.PRESETS.size)
        assertEquals(expectedNames, ThemeRegistry.PRESETS.map { it.name }.toSet())
        assertEquals(29, ThemeRegistry.PRESETS.map { it.id }.toSet().size)

        ThemeRegistry.PRESETS.forEach { palette ->
            assertEquals("Palette ${palette.name} must have 8 slots", 8, palette.slots.size)
            val androidParsed = ThemeRegistry.parseAndValidatePalette(
                palette.slots,
                validateWithAndroidColor = true,
            )
            val pureParsed = ThemeRegistry.parseAndValidatePalette(
                palette.slots,
                validateWithAndroidColor = false,
            )
            assertEquals(8, androidParsed.size)
            assertTrue(
                "Android Color.parseColor and pure parser must agree for ${palette.name}",
                androidParsed.contentEquals(pureParsed),
            )
        }
    }

    @Test
    fun `normalizeHexColor handles 6 and 8 digit formats and rejects invalid input`() {
        assertEquals("#00E676", ThemeRegistry.normalizeHexColor("00e676"))
        assertEquals("#00E676", ThemeRegistry.normalizeHexColor(" #00e676 "))
        assertEquals("#80112233", ThemeRegistry.normalizeHexColor("80112233"))
        assertEquals("#80112233", ThemeRegistry.normalizeHexColor("#80112233"))

        assertNull(ThemeRegistry.normalizeHexColor(""))
        assertNull(ThemeRegistry.normalizeHexColor("#12345"))
        assertNull(ThemeRegistry.normalizeHexColor("#1234567"))
        assertNull(ThemeRegistry.normalizeHexColor("#GGGGGG"))
    }

    @Test
    fun `resolveActivePalette resolves custom theme and falls back safely when missing`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = YantraPrefs(context).apply { resetToDefaults() }

        // Custom selected without saved slots falls back to Dark
        prefs.theme = ThemeRegistry.CUSTOM_THEME_ID
        val fallback = ThemeRegistry.resolveActivePalette(prefs)
        assertEquals(0, fallback.palette.id)
        assertEquals("Dark", fallback.palette.name)

        // Valid custom slots resolve cleanly
        val customSlots = listOf(
            "#101010", "#FFFFFF", "#AAAAAA", "#00FFAA",
            "#DDDDDD", "#FF4444", "#44FF88", "#FFCC00",
        )
        prefs.setCustomThemeSlots(customSlots)
        val resolvedCustom = ThemeRegistry.resolveActivePalette(prefs)
        assertEquals(ThemeRegistry.CUSTOM_THEME_ID, resolvedCustom.palette.id)
        assertEquals("Custom", resolvedCustom.palette.name)
        assertEquals(0xFF101010.toInt(), resolvedCustom.background)
        assertEquals(0xFF00FFAA.toInt(), resolvedCustom.promptAccent)
    }

    @Test
    fun `findByName matches presets case-insensitively`() {
        assertNotNull(ThemeRegistry.findByName("everforest"))
        assertNotNull(ThemeRegistry.findByName("PowerShell"))
        assertNotNull(ThemeRegistry.findByName("Light / E-Ink"))
        assertNull(ThemeRegistry.findByName("nonexistent_theme"))
    }
}
