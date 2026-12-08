package com.coderGtm.yantra.terminal

import com.coderGtm.yantra.apps.AppBlock
import com.coderGtm.yantra.data.db.PrimarySuggestionEntity
import com.coderGtm.yantra.search.FuzzyMatcher
import com.coderGtm.yantra.theme.ThemeRegistry
import java.util.Locale

enum class SuggestionKind {
    PRIMARY,
    SECONDARY_APP,
    SECONDARY_CONTACT,
    SECONDARY_ARG,
    WARNING_HINT,
}

data class SuggestionChip(
    val displayLabel: String,
    val insertionToken: String,
    val kind: SuggestionKind,
    val isBoldItalic: Boolean = false,
    val overrideLastWord: Boolean = false,
    val isCompleteOnTap: Boolean = false,
    val packageName: String? = null,
    val forcePackageDispatch: Boolean = false,
)

/**
 * Resolves live Primary (idle), Secondary (argument-aware), Duplicate-App disambiguated,
 * and Typo suggestions, tracking [SuggestionChip.isCompleteOnTap] arity cleanly.
 */
object SuggestionEngine {

    private val APP_ARGUMENT_COMMANDS = setOf("launch", "info", "uninstall")
    private val CONTACT_ARGUMENT_COMMANDS = setOf("call", "text")

    val COMPLETE_ZERO_ARG_PRIMARY_COMMANDS: Set<String> = setOf(
        "clear", "sysinfo", "battery", "flash", "lock", "location", "quote", "bored",
        "speedtest", "settings", "config", "themes", "fonts", "suggestions", "permissions",
        "backup", "tutorial", "shiro", "matrix", "list", "help", "time", "pwd", "ls", "todo", "play",
    )

    private val COMPLETE_SECONDARY_ARG_PAIRS: Map<String, Set<String>> = mapOf(
        "list" to setOf("apps", "apps -p", "contacts", "aliases", "themes", "todos", "commands"),
        "battery" to setOf("-bar"),
        "weather" to setOf("-aqi", "-d", "-f"),
        "todo" to setOf("ui", "ls", "clear"),
        "notes" to setOf("ls"),
        "flash" to setOf("on", "off"),
        "music" to setOf("play", "pause", "next", "prev"),
        "screentime" to setOf("-all"),
        "bg" to setOf("pick", "random", "system"),
        "scripts" to setOf("ls"),
        "init" to setOf("run", "edit", "on", "off"),
        "play" to setOf("orbit", "flux", "snake", "2048", "wordle", "ttt"),
        "zen" to setOf("25", "15", "45", "60"),
        "vibe" to setOf("shiro", "chill", "hype", "retro", "heartbeat", "cyber", "list"),
    )

    val KNOWN_COMMANDS: List<String> = listOf(
        "launch", "list", "help", "clear", "echo", "calc", "flash", "lock",
        "weather", "location", "todo", "timer", "sysinfo", "vibe", "cd", "ls",
        "pwd", "open", "settings", "config", "alias", "unalias", "init",
        "scripts", "run", "ai", "gupt", "backup", "sleep", "permissions",
        "tutorial", "call", "text", "email", "notify", "screentime", "battery",
        "alarm", "bluetooth", "internet", "speedtest", "time", "translate", "dict",
        "notes", "quote", "bored", "tts", "music", "search", "web", "news",
        "info", "uninstall", "theme", "themes", "fonts", "suggestions", "setclr",
        "bg", "play", "zen", "matrix", "shiro",
    )

    private val SUB_ARGUMENTS: Map<String, List<String>> = mapOf(
        "list" to listOf("apps", "apps -p", "contacts", "aliases", "themes", "todos", "commands"),
        "battery" to listOf("-bar"),
        "weather" to listOf("-aqi", "-d", "-f"),
        "todo" to listOf("ui", "add", "ls", "done", "rm", "clear"),
        "notes" to listOf("add", "ls", "view", "rm"),
        "echo" to listOf("hello", "\$USER", "\$CWD"),
        "flash" to listOf("on", "off"),
        "music" to listOf("play", "pause", "next", "prev"),
        "screentime" to listOf("-all"),
        "bg" to listOf("pick", "random", "system"),
        "search" to listOf("-e=google", "-e=ddg", "-e=youtube", "-e=wiki", "-e=github"),
        "scripts" to listOf("ls", "new", "edit", "rm"),
        "init" to listOf("run", "edit", "on", "off"),
        "play" to listOf("orbit", "flux", "snake", "2048", "wordle", "ttt"),
        "zen" to listOf("25", "15", "45", "60"),
        "vibe" to listOf("shiro", "chill", "hype", "retro", "heartbeat", "cyber", "list"),
        "help" to KNOWN_COMMANDS,
        "theme" to (ThemeRegistry.PRESETS.map { it.name } + "-1"),
    )

    fun computeSuggestions(
        input: String,
        primaryItems: List<PrimarySuggestionEntity>,
        apps: List<AppBlock>,
        contacts: List<String> = emptyList(),
        contactsFetched: Boolean = false,
        maxResults: Int = 25,
    ): List<SuggestionChip> {
        if (input.isBlank()) {
            return primaryItems
                .filter { it.isVisible }
                .sortedBy { it.sortOrder }
                .map { item ->
                    val complete = item.token.lowercase(Locale.ROOT) in COMPLETE_ZERO_ARG_PRIMARY_COMMANDS
                    SuggestionChip(
                        displayLabel = item.token,
                        insertionToken = item.token,
                        kind = SuggestionKind.PRIMARY,
                        overrideLastWord = false,
                        isCompleteOnTap = complete,
                    )
                }
        }

        val firstSpaceIdx = input.indexOf(' ')
        if (firstSpaceIdx < 0) {
            val tokenQuery = input.trim()
            val primaryTokens = primaryItems
                .filter { it.isVisible }
                .sortedBy { it.sortOrder }
                .map { it.token }
            val candidates = (primaryTokens + KNOWN_COMMANDS).distinct()
            return candidates
                .filter { FuzzyMatcher.safeContainsFilter(tokenQuery, it) }
                .take(maxResults)
                .map { token ->
                    SuggestionChip(
                        displayLabel = token,
                        insertionToken = token,
                        kind = SuggestionKind.PRIMARY,
                        overrideLastWord = false,
                        isCompleteOnTap = token.lowercase(Locale.ROOT) in COMPLETE_ZERO_ARG_PRIMARY_COMMANDS,
                    )
                }
        }

        val primaryCmd = input.substring(0, firstSpaceIdx).trim().lowercase(Locale.ROOT)
        val remainder = input.substring(firstSpaceIdx + 1)
        val trimmedArg = remainder.trim()

        return when {
            primaryCmd in APP_ARGUMENT_COMMANDS -> {
                val matchedApps = if (trimmedArg.isEmpty()) {
                    apps.take(maxResults)
                } else {
                    val ranked = FuzzyMatcher.rankApps(trimmedArg, apps, minScore = 0.25)
                        .map { it.app }
                    val regexMatched = apps.filter {
                        FuzzyMatcher.safeContainsFilter(trimmedArg, it.appLabel)
                    }
                    (ranked + regexMatched).distinctBy { it.uniqueKey() }.take(maxResults)
                }
                val countsByNormLabel = apps.groupingBy { it.normalizedLabel }.eachCount()
                matchedApps.map { app ->
                    val hasDuplicateLabel = (countsByNormLabel[app.normalizedLabel] ?: 0) > 1
                    val disambigTag = if (hasDuplicateLabel) {
                        extractDisambiguatorTag(app)
                    } else {
                        when {
                            app.isWorkProfile -> "WORK"
                            app.isPrivateSpace -> "PRIVATE"
                            app.isCloneProfile -> "CLONE"
                            else -> null
                        }
                    }
                    val display = if (disambigTag != null) "${app.appLabel} ($disambigTag)" else app.appLabel
                    SuggestionChip(
                        displayLabel = display,
                        insertionToken = app.appLabel,
                        kind = SuggestionKind.SECONDARY_APP,
                        overrideLastWord = true,
                        isCompleteOnTap = true,
                        packageName = app.packageName,
                        forcePackageDispatch = hasDuplicateLabel,
                    )
                }
            }

            primaryCmd in CONTACT_ARGUMENT_COMMANDS -> {
                if (!contactsFetched) {
                    listOf(
                        SuggestionChip(
                            displayLabel = "Contacts not loaded — grant permission or run 'list contacts'",
                            insertionToken = "",
                            kind = SuggestionKind.WARNING_HINT,
                            isBoldItalic = true,
                            overrideLastWord = false,
                            isCompleteOnTap = false,
                        ),
                    )
                } else {
                    val filtered = if (trimmedArg.isEmpty()) {
                        contacts.take(maxResults)
                    } else {
                        contacts.filter { FuzzyMatcher.safeContainsFilter(trimmedArg, it) }
                            .take(maxResults)
                    }
                    filtered.map { contact ->
                        SuggestionChip(
                            displayLabel = contact,
                            insertionToken = contact,
                            kind = SuggestionKind.SECONDARY_CONTACT,
                            overrideLastWord = true,
                            isCompleteOnTap = primaryCmd == "call",
                        )
                    }
                }
            }

            else -> {
                val normalizedRemainder = remainder.trimStart().lowercase(Locale.ROOT)
                val options = if (primaryCmd == "list" && normalizedRemainder.startsWith("apps ")) {
                    listOf("-p")
                } else {
                    SUB_ARGUMENTS[primaryCmd].orEmpty()
                }
                if (options.isEmpty()) {
                    emptyList()
                } else {
                    val trailingWord = if (remainder.endsWith(' ')) {
                        ""
                    } else {
                        remainder.substringAfterLast(' ').trim()
                    }
                    val matching = if (trailingWord.isEmpty()) {
                        options
                    } else {
                        options.filter { FuzzyMatcher.safeContainsFilter(trailingWord, it) }
                    }
                    matching.take(maxResults).map { arg ->
                        val complete = when {
                            primaryCmd == "theme" -> true
                            primaryCmd == "list" && normalizedRemainder.startsWith("apps") && arg == "-p" -> true
                            else -> COMPLETE_SECONDARY_ARG_PAIRS[primaryCmd]?.contains(arg) == true
                        }
                        SuggestionChip(
                            displayLabel = arg,
                            insertionToken = arg,
                            kind = SuggestionKind.SECONDARY_ARG,
                            overrideLastWord = true,
                            isCompleteOnTap = complete,
                        )
                    }
                }
            }
        }
    }

    internal fun extractDisambiguatorTag(app: AppBlock): String {
        if (app.isPinnedShortcut) return "PWA"
        if (app.isWorkProfile) return "WORK"
        if (app.isPrivateSpace) return "PRIVATE"
        if (app.isCloneProfile) return "CLONE"
        val segments = app.packageName.split('.').filter {
            it.isNotEmpty() && it !in setOf("com", "org", "net", "io", "android", "apps", "app")
        }
        val tag = segments.firstOrNull() ?: app.packageName.substringAfterLast('.')
        return tag.uppercase(Locale.ROOT).take(12)
    }

    /**
     * Applies a tapped suggestion chip without duplicating partial trailing keywords.
     * Returns null when tapping a non-insertable [SuggestionKind.WARNING_HINT].
     */
    fun applySuggestionChip(currentText: String, chip: SuggestionChip): String? {
        if (chip.kind == SuggestionKind.WARNING_HINT) {
            return null
        }

        if (chip.kind == SuggestionKind.PRIMARY || !chip.overrideLastWord) {
            return if (chip.isCompleteOnTap) chip.insertionToken else "${chip.insertionToken} "
        }

        val firstSpaceIdx = currentText.indexOf(' ')
        if (firstSpaceIdx < 0) {
            return "${chip.insertionToken} "
        }

        return when (chip.kind) {
            SuggestionKind.SECONDARY_APP -> {
                val primaryPart = currentText.substring(0, firstSpaceIdx)
                if (chip.forcePackageDispatch && !chip.packageName.isNullOrBlank()) {
                    "$primaryPart -p ${chip.packageName}"
                } else {
                    "$primaryPart ${chip.insertionToken}"
                }
            }

            SuggestionKind.SECONDARY_CONTACT -> {
                val primaryPart = currentText.substring(0, firstSpaceIdx)
                if (chip.isCompleteOnTap) "$primaryPart ${chip.insertionToken}" else "$primaryPart ${chip.insertionToken} "
            }

            SuggestionKind.SECONDARY_ARG -> {
                val inserted = if (currentText.endsWith(' ')) {
                    "$currentText${chip.insertionToken}"
                } else {
                    val lastSpaceIdx = currentText.lastIndexOf(' ')
                    val prefix = if (lastSpaceIdx >= 0) currentText.substring(0, lastSpaceIdx + 1) else ""
                    "$prefix${chip.insertionToken}"
                }
                if (chip.isCompleteOnTap) inserted else "$inserted "
            }

            SuggestionKind.PRIMARY,
            SuggestionKind.WARNING_HINT -> "${chip.insertionToken} "
        }
    }
}
