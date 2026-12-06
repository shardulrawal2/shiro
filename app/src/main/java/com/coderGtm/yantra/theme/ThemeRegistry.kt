package com.coderGtm.yantra.theme

import android.graphics.Color
import com.coderGtm.yantra.prefs.YantraPrefs
import java.util.Locale

data class ThemePalette(
    val id: Int,
    val name: String,
    val isDark: Boolean,
    val slots: List<String>,
    val category: String = "Classic",
)

data class ResolvedTheme(
    val palette: ThemePalette,
    val colors: IntArray,
) {
    val background: Int get() = colors[ThemeRegistry.SLOT_BACKGROUND]
    val commandEcho: Int get() = colors[ThemeRegistry.SLOT_COMMAND_ECHO]
    val suggestionsText: Int get() = colors[ThemeRegistry.SLOT_SUGGESTIONS]
    val promptAccent: Int get() = colors[ThemeRegistry.SLOT_PROMPT_ACCENT]
    val stdout: Int get() = colors[ThemeRegistry.SLOT_STDOUT]
    val error: Int get() = colors[ThemeRegistry.SLOT_ERROR]
    val success: Int get() = colors[ThemeRegistry.SLOT_SUCCESS]
    val warning: Int get() = colors[ThemeRegistry.SLOT_WARNING]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResolvedTheme) return false
        return palette == other.palette && colors.contentEquals(other.colors)
    }

    override fun hashCode(): Int {
        return 31 * palette.hashCode() + colors.contentHashCode()
    }
}

/**
 * Registry of all 19 built-in Yantra terminal palettes plus custom 8-slot theme validation.
 */
object ThemeRegistry {
    const val CUSTOM_THEME_ID = -1
    const val SLOT_COUNT = 8

    const val SLOT_BACKGROUND = 0
    const val SLOT_COMMAND_ECHO = 1
    const val SLOT_SUGGESTIONS = 2
    const val SLOT_PROMPT_ACCENT = 3
    const val SLOT_STDOUT = 4
    const val SLOT_ERROR = 5
    const val SLOT_SUCCESS = 6
    const val SLOT_WARNING = 7

    val SLOT_LABELS: List<String> = listOf(
        "Background Canvas & Suggestions Bar",
        "Command Echo (Mode 1)",
        "Suggestions Chip Text (Mode 2)",
        "Prompt, Input, Cursor & Arrows (Mode 3)",
        "Normal Stdout (Mode 4)",
        "Error Stderr (Mode 5)",
        "Success Output (Mode 6)",
        "Warning / Header / Divider (Mode 7)",
    )

    private val HEX_COLOR_REGEX = Regex("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")

    val PRESETS: List<ThemePalette> = listOf(
        // Design Movements
        ThemePalette(
            id = 21,
            name = "Bauhaus",
            isDark = true,
            category = "Design Movements",
            slots = listOf("#141414", "#B0BEC5", "#1E88E5", "#FDD835", "#F5F5F5", "#E53935", "#1E88E5", "#FDD835"),
        ),
        ThemePalette(
            id = 22,
            name = "Swiss Typographic",
            isDark = false,
            category = "Design Movements",
            slots = listOf("#FAFAFA", "#525252", "#E60012", "#0A0A0A", "#141414", "#E60012", "#1B5E20", "#E60012"),
        ),
        ThemePalette(
            id = 23,
            name = "Neo-Brutalist",
            isDark = false,
            category = "Design Movements",
            slots = listOf("#F4F1EA", "#333333", "#0047FF", "#111111", "#111111", "#D90429", "#0047FF", "#D9B300"),
        ),
        ThemePalette(
            id = 24,
            name = "Wabi-Sabi Paper",
            isDark = false,
            category = "Design Movements",
            slots = listOf("#F5F0E6", "#8D6E63", "#5B7A4B", "#2B2B2B", "#2B2B2B", "#C85A32", "#5B7A4B", "#C85A32"),
        ),
        ThemePalette(
            id = 25,
            name = "Nordic Minimal",
            isDark = true,
            category = "Design Movements",
            slots = listOf("#2E3440", "#81A1C1", "#88C0D0", "#ECEFF4", "#D8DEE9", "#BF616A", "#A3BE8C", "#EBCB8B"),
        ),
        // Retro & Sci-Fi
        ThemePalette(
            id = 26,
            name = "Synthwave 84",
            isDark = true,
            category = "Retro & Sci-Fi",
            slots = listOf("#0D0221", "#B39DDB", "#05D9E8", "#FF2A85", "#F5F3FF", "#FF2A85", "#05D9E8", "#F9F871"),
        ),
        ThemePalette(
            id = 27,
            name = "Pip-Boy CRT",
            isDark = true,
            category = "Retro & Sci-Fi",
            slots = listOf("#031005", "#33CC55", "#66FF99", "#33FF66", "#99FFB3", "#FFB000", "#33FF66", "#FFB000"),
        ),
        ThemePalette(
            id = 28,
            name = "Amber P3 CRT",
            isDark = true,
            category = "Retro & Sci-Fi",
            slots = listOf("#0A0600", "#C88A00", "#FFD54F", "#FFB000", "#FFE082", "#FF5722", "#FFD54F", "#FFB000"),
        ),
        // Signature & Modern Classics
        ThemePalette(
            id = 29,
            name = "Shiro Signature",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#0B0F17", "#8E9BAE", "#4FC3F7", "#FFFFFF", "#F0F4F8", "#FF8A80", "#69F0AE", "#FFD54F"),
        ),
        ThemePalette(
            id = 30,
            name = "Catppuccin Mocha",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#1E1E2E", "#9399B2", "#CBA6F7", "#B4BEFE", "#CDD6F4", "#F38BA8", "#A6E3A1", "#FAB387"),
        ),
        // Core & Developer Classics (Original 19)
        ThemePalette(
            id = 0,
            name = "Dark",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#000000", "#8E95A0", "#CFD8DC", "#FFFFFF", "#F5F7FA", "#FF5252", "#00E676", "#FFD740"),
        ),
        ThemePalette(
            id = 18,
            name = "Light / E-Ink",
            isDark = false,
            category = "Signature & Modern",
            slots = listOf("#FFFFFF", "#616161", "#424242", "#000000", "#1F1F1F", "#B71C1C", "#1B5E20", "#E65100"),
        ),
        ThemePalette(
            id = 1,
            name = "Hacker",
            isDark = true,
            category = "Retro & Sci-Fi",
            slots = listOf("#000000", "#00FF41", "#00C853", "#2FF589", "#A5D6A7", "#FF1744", "#00E676", "#EEFF41"),
        ),
        ThemePalette(
            id = 7,
            name = "Dracula",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#282A36", "#F8F8F2", "#8BE9FD", "#BD93F9", "#F8F8F2", "#FF5555", "#50FA7B", "#FFB86C"),
        ),
        ThemePalette(
            id = 3,
            name = "Gruvbox",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#282828", "#EBDBB2", "#83A598", "#FABD2F", "#D5C4A1", "#FB4934", "#B8BB26", "#FE8019"),
        ),
        ThemePalette(
            id = 19,
            name = "Everforest",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#2D353B", "#D3C6AA", "#7FBBB3", "#A7C080", "#D3C6AA", "#E67E80", "#A7C080", "#DBBC7F"),
        ),
        ThemePalette(
            id = 20,
            name = "PowerShell",
            isDark = true,
            category = "Retro & Sci-Fi",
            slots = listOf("#012456", "#EEEDF0", "#61D6D6", "#F9F1A5", "#CCCCCC", "#E74856", "#16C60C", "#F9F1A5"),
        ),
        ThemePalette(
            id = 17,
            name = "Ubuntu",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#300A24", "#EEEEEC", "#8AE234", "#E95420", "#D3D7CF", "#EF2929", "#8AE234", "#FCE94F"),
        ),
        ThemePalette(
            id = 9,
            name = "Monokai",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#272822", "#F8F8F2", "#66D9EF", "#F92672", "#F8F8F2", "#F92672", "#A6E22E", "#E6DB74"),
        ),
        ThemePalette(
            id = 4,
            name = "Solarized",
            isDark = true,
            category = "Signature & Modern",
            slots = listOf("#002B36", "#FDF6E3", "#2AA198", "#268BD2", "#93A1A1", "#DC322F", "#859900", "#B58900"),
        ),
        ThemePalette(
            id = 2,
            name = "Ocean",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#0B1622", "#E6F1FF", "#64FFDA", "#38BDF8", "#CBD5E1", "#FF6B6B", "#4ADE80", "#FACC15"),
        ),
        ThemePalette(
            id = 5,
            name = "Material",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#1E232A", "#ECEFF4", "#88C0D0", "#81A1C1", "#D8DEE9", "#BF616A", "#A3BE8C", "#EBCB8B"),
        ),
        ThemePalette(
            id = 6,
            name = "Green",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#041207", "#D9F99D", "#4ADE80", "#22C55E", "#BBF7D0", "#F87171", "#86EFAC", "#FDE047"),
        ),
        ThemePalette(
            id = 8,
            name = "Red",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#160608", "#FFE4E6", "#FDA4AF", "#F43F5E", "#FECDD3", "#FF453A", "#69F0AE", "#FBBF24"),
        ),
        ThemePalette(
            id = 10,
            name = "Blue",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#061224", "#EFF6FF", "#93C5FD", "#3B82F6", "#DBEAFE", "#F87171", "#4ADE80", "#FCD34D"),
        ),
        ThemePalette(
            id = 11,
            name = "Yellow",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#141103", "#FEFCE8", "#FDE047", "#EAB308", "#FEF08A", "#F87171", "#86EFAC", "#FB923C"),
        ),
        ThemePalette(
            id = 12,
            name = "Purple",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#130921", "#F5F3FF", "#C4B5FD", "#A855F7", "#DDD6FE", "#FB7185", "#4ADE80", "#FBBF24"),
        ),
        ThemePalette(
            id = 13,
            name = "Orange",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#1A0D04", "#FFF7ED", "#FDBA74", "#F97316", "#FED7AA", "#F87171", "#4ADE80", "#FACC15"),
        ),
        ThemePalette(
            id = 14,
            name = "Pink",
            isDark = true,
            category = "Color Palettes",
            slots = listOf("#1A0814", "#FDF2F8", "#F9A8D4", "#EC4899", "#FBCFE8", "#FB7185", "#4ADE80", "#FDE047"),
        ),
    )

    val DEFAULT_THEME: ThemePalette = PRESETS.first { it.id == 0 }

    const val SECRET_GOLDEN_SHIRO_ID = 999

    val GOLDEN_SHIRO_THEME = ThemePalette(
        id = SECRET_GOLDEN_SHIRO_ID,
        name = "Golden Shiro",
        isDark = true,
        category = "Secret",
        slots = listOf("#0A0800", "#FFE082", "#FFD700", "#FFD700", "#FFF8E1", "#FF5252", "#00F5D4", "#FFD700"),
    )

    val SECRET_THEMES: List<ThemePalette> = listOf(GOLDEN_SHIRO_THEME)

    fun findById(id: Int): ThemePalette? =
        PRESETS.firstOrNull { it.id == id } ?: SECRET_THEMES.firstOrNull { it.id == id }

    fun findByName(name: String): ThemePalette? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        return PRESETS.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            ?: PRESETS.firstOrNull {
                it.name.replace(" ", "").replace("/", "").equals(
                    trimmed.replace(" ", "").replace("/", ""),
                    ignoreCase = true,
                )
            }
    }

    fun normalizeHexColor(input: String): String? {
        val cleaned = input.trim().let { if (it.startsWith("#")) it else "#$it" }
        return if (HEX_COLOR_REGEX.matches(cleaned)) {
            cleaned.uppercase(Locale.US)
        } else {
            null
        }
    }

    fun formatArgbHex(color: Int, includeAlpha: Boolean = false): String {
        return if (includeAlpha) {
            String.format(Locale.US, "#%08X", color)
        } else {
            String.format(Locale.US, "#%06X", 0xFFFFFF and color)
        }
    }

    fun parseHexColorToArgb(hex: String): Int {
        val normalized = normalizeHexColor(hex)
            ?: throw IllegalArgumentException("Invalid hex color: $hex")
        val rawValue = normalized.substring(1).toLong(16)
        return if (normalized.length == 7) {
            (0xFF000000L or rawValue).toInt()
        } else {
            rawValue.toInt()
        }
    }

    fun parseAndValidatePalette(
        slots: List<String>,
        validateWithAndroidColor: Boolean = true,
    ): IntArray {
        require(slots.size == SLOT_COUNT) {
            "Expected $SLOT_COUNT theme color slots, got ${slots.size}"
        }
        return IntArray(SLOT_COUNT) { index ->
            val rawHex = slots[index]
            val normalized = normalizeHexColor(rawHex)
                ?: throw IllegalArgumentException("Invalid hex color at slot $index: $rawHex")
            if (validateWithAndroidColor) {
                Color.parseColor(normalized)
            } else {
                parseHexColorToArgb(normalized)
            }
        }
    }

    fun resolveActivePalette(
        prefs: YantraPrefs,
        validateWithAndroidColor: Boolean = true,
    ): ResolvedTheme {
        val themeId = prefs.theme
        val candidate = if (themeId == CUSTOM_THEME_ID) {
            val customSlots = prefs.getCustomThemeSlots()
            if (customSlots != null) {
                ThemePalette(
                    id = CUSTOM_THEME_ID,
                    name = "Custom",
                    isDark = isColorDark(parseHexColorToArgb(customSlots[SLOT_BACKGROUND])),
                    slots = customSlots,
                )
            } else {
                DEFAULT_THEME
            }
        } else {
            findById(themeId) ?: DEFAULT_THEME
        }

        return try {
            val colors = parseAndValidatePalette(candidate.slots, validateWithAndroidColor)
            ResolvedTheme(candidate, colors)
        } catch (_: IllegalArgumentException) {
            val fallbackColors = parseAndValidatePalette(DEFAULT_THEME.slots, validateWithAndroidColor)
            ResolvedTheme(DEFAULT_THEME, fallbackColors)
        }
    }

    fun isColorDark(argbColor: Int): Boolean {
        val r = (argbColor ushr 16) and 0xFF
        val g = (argbColor ushr 8) and 0xFF
        val b = argbColor and 0xFF
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return luminance < 0.5
    }
}
