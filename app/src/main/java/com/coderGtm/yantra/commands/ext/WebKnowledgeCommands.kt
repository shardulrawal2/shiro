package com.coderGtm.yantra.commands.ext

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.coderGtm.yantra.commands.CommandContext
import com.coderGtm.yantra.commands.CommandHandler
import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.commands.ParsedCommandAST
import com.coderGtm.yantra.data.db.ApiCacheDao
import com.coderGtm.yantra.data.db.ApiCacheEntity
import com.coderGtm.yantra.data.db.NoteEntity
import com.coderGtm.yantra.network.HttpClientProvider
import com.coderGtm.yantra.network.TokenBucketRateLimiter
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

class SearchCommand : CommandHandler {
    override val name = "search"
    override val category = "Web"
    override val summary = "Search the web using a configured engine (-e=google|ddg|youtube|wiki|github)"
    override val usage = "search [-e=<engine>] <query>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = ast.positionalArgs.joinToString(" ").trim()
        if (query.isEmpty()) return CommandOutcome.error("Usage: $usage")

        val engineKey = ast.flagValue("e")
        val template = withContext(Dispatchers.IO) {
            val dao = ctx.database.searchEngineDao()
            val chosen = if (!engineKey.isNullOrBlank()) dao.findByKey(engineKey) else dao.getDefault()
            chosen?.urlTemplate ?: "https://www.google.com/search?q=%s"
        }

        val intent = buildSearchIntent(ctx, template, query)
        return try {
            ctx.context.startActivity(intent)
            CommandOutcome.success("Searching for '$query'...")
        } catch (_: Exception) {
            CommandOutcome.error("No browser installed to open search query.")
        }
    }

    internal fun buildSearchIntent(ctx: CommandContext, urlTemplate: String, query: String): Intent {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val targetUrl = if (urlTemplate.contains("%s")) {
            urlTemplate.replace("%s", encoded)
        } else {
            "$urlTemplate$encoded"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }

        // Resolve explicit browser (avoiding Google QuickSearchBox Home-button hijack)
        val resolveFlags = PackageManager.MATCH_DEFAULT_ONLY
        val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.context.packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(resolveFlags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            ctx.context.packageManager.queryIntentActivities(intent, resolveFlags)
        }
        val nonGoogleBox = candidates.firstOrNull {
            it.activityInfo?.packageName != "com.google.android.googlequicksearchbox"
        }
        if (nonGoogleBox != null) {
            intent.setPackage(nonGoogleBox.activityInfo.packageName)
        }
        return intent
    }
}

class WebCommand : CommandHandler {
    override val name = "web"
    override val category = "Web"
    override val summary = "Open a URL in the default browser"
    override val usage = "web <url>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val raw = ast.positionalArgs.joinToString("").trim()
        if (raw.isEmpty()) return CommandOutcome.error("Usage: $usage")
        val normalized = if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            raw
        } else {
            "https://$raw"
        }

        val uri = validateWebUri(normalized)
            ?: return CommandOutcome.error("Invalid URL: $raw")
        return try {
            ctx.context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            CommandOutcome.success("Opening $uri...")
        } catch (_: Exception) {
            CommandOutcome.error("No browser available to open $uri.")
        }
    }

    companion object {
        fun validateWebUri(url: String): Uri? {
            return runCatching {
                val uri = Uri.parse(url.trim())
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                val host = uri.host
                if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank() && host.contains('.')) {
                    uri
                } else if ((scheme == "http" || scheme == "https") && (host == "localhost" || host == "127.0.0.1")) {
                    uri
                } else {
                    null
                }
            }.getOrNull()
        }
    }
}

class NewsCommand : CommandHandler {
    override val name = "news"
    override val category = "Web"
    override val summary = "Open configured news website in browser"
    override val usage = "news"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val configured = ctx.prefs.newsWebsite.trim()
        val uri = WebCommand.validateWebUri(configured)
            ?: return CommandOutcome.error("Invalid newsWebsite URL '$configured'. Update it in Settings.")
        return try {
            ctx.context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            CommandOutcome.success("Opening news: $uri")
        } catch (_: Exception) {
            CommandOutcome.error("No browser available to open news URL.")
        }
    }
}

class TimeCommand : CommandHandler {
    override val name = "time"
    override val category = "Utilities"
    override val summary = "Display local or world clock time (e.g., time tokyo, time UTC)"
    override val usage = "time [city|timezone]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val query = ast.positionalArgs.joinToString(" ").trim()
        val timeZone = if (query.isEmpty()) {
            TimeZone.getDefault()
        } else {
            resolveTimeZone(query) ?: return CommandOutcome.error("Unknown timezone or city '$query'.")
        }

        val formatter = SimpleDateFormat("EEE, MMM dd yyyy — HH:mm:ss z (Z)", Locale.US).apply {
            this.timeZone = timeZone
        }
        val formatted = formatter.format(Date())
        return CommandOutcome.ok(
            CommandOutputLine("World Clock [${timeZone.id}]:", ConsoleOutputMode.WARNING),
            CommandOutputLine("+ $formatted", ConsoleOutputMode.SUCCESS),
        )
    }

    companion object {
        private val CITY_ALIASES = mapOf(
            "utc" to "UTC",
            "gmt" to "GMT",
            "est" to "America/New_York",
            "edt" to "America/New_York",
            "pst" to "America/Los_Angeles",
            "pdt" to "America/Los_Angeles",
            "cet" to "Europe/Paris",
            "ny" to "America/New_York",
            "nyc" to "America/New_York",
            "new_york" to "America/New_York",
            "la" to "America/Los_Angeles",
            "los_angeles" to "America/Los_Angeles",
            "sf" to "America/Los_Angeles",
            "chicago" to "America/Chicago",
            "toronto" to "America/Toronto",
            "london" to "Europe/London",
            "paris" to "Europe/Paris",
            "berlin" to "Europe/Berlin",
            "india" to "Asia/Kolkata",
            "ist" to "Asia/Kolkata",
            "chennai" to "Asia/Kolkata",
            "delhi" to "Asia/Kolkata",
            "mumbai" to "Asia/Kolkata",
            "bengaluru" to "Asia/Kolkata",
            "bangalore" to "Asia/Kolkata",
            "kolkata" to "Asia/Kolkata",
            "tokyo" to "Asia/Tokyo",
            "jst" to "Asia/Tokyo",
            "seoul" to "Asia/Seoul",
            "singapore" to "Asia/Singapore",
            "hong_kong" to "Asia/Hong_Kong",
            "sydney" to "Australia/Sydney",
            "dubai" to "Asia/Dubai",
        )

        private val GMT_OFFSET_REGEX = Regex("^GMT[+-]\\d{1,2}(:\\d{2})?$", RegexOption.IGNORE_CASE)

        fun resolveTimeZone(query: String): TimeZone? {
            val clean = query.trim()
            if (clean.isEmpty()) return null
            val key = clean.lowercase(Locale.ROOT)
            val underscorized = clean.replace(' ', '_').lowercase(Locale.ROOT)

            CITY_ALIASES[key]?.let { alias ->
                return TimeZone.getTimeZone(alias)
            }
            CITY_ALIASES[underscorized]?.let { alias ->
                return TimeZone.getTimeZone(alias)
            }

            if (GMT_OFFSET_REGEX.matches(clean)) {
                return TimeZone.getTimeZone(clean.uppercase(Locale.ROOT))
            }

            val available = TimeZone.getAvailableIDs()
            val exact = available.firstOrNull { it.equals(clean, ignoreCase = true) }
            if (exact != null) return TimeZone.getTimeZone(exact)

            val suffixMatch = available.firstOrNull { id ->
                val lower = id.lowercase(Locale.ROOT)
                lower.endsWith("/$underscorized") || lower == underscorized
            }
            if (suffixMatch != null) return TimeZone.getTimeZone(suffixMatch)

            val partialMatch = available.firstOrNull { id ->
                id.lowercase(Locale.ROOT).contains(underscorized)
            } ?: return null
            return TimeZone.getTimeZone(partialMatch)
        }
    }
}

@Serializable
private data class DictEntry(
    val word: String = "",
    val phonetic: String? = null,
    val meanings: List<DictMeaning> = emptyList(),
)

@Serializable
private data class DictMeaning(
    val partOfSpeech: String = "",
    val definitions: List<DictDefinition> = emptyList(),
)

@Serializable
private data class DictDefinition(
    val definition: String = "",
)

class DictionaryService(
    private val apiCacheDao: ApiCacheDao,
    private val client: OkHttpClient = HttpClientProvider.utilityClient,
    private val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(10),
    private val baseUrl: String = "https://api.dictionaryapi.dev/api/v2/entries/en/",
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true }

    sealed class DictResult {
        data class Found(val lines: List<String>, val fromCache: Boolean) : DictResult()
        data class NotFound(val message: String) : DictResult()
    }

    suspend fun lookup(word: String): DictResult = withContext(Dispatchers.IO) {
        val cleanWord = word.trim()
        val cacheKey = "dict:${cleanWord.lowercase(Locale.ROOT)}"
        val now = clockMs()

        val cached = apiCacheDao.getFresh(cacheKey, now)
        if (cached != null) {
            runCatching {
                return@withContext DictResult.Found(parseFormattedLines(cleanWord, cached.payloadJson), fromCache = true)
            }
        }

        if (!rateLimiter.tryAcquire()) {
            return@withContext DictResult.NotFound("Dictionary rate limit reached. Wait a moment and retry.")
        }

        val encoded = URLEncoder.encode(cleanWord, "UTF-8").replace("+", "%20")
        val url = if (baseUrl.endsWith("/")) "$baseUrl$encoded" else "$baseUrl/$encoded"
        val request = Request.Builder().url(url).get().build()

        return@withContext try {
            HttpClientProvider.executeGetWithBackoff(client, request).use { resp ->
                if (resp.code == 404) {
                    return@withContext DictResult.NotFound("No Definitions Found for '$cleanWord'.")
                }
                if (!resp.isSuccessful) {
                    return@withContext DictResult.NotFound("Dictionary error (HTTP ${resp.code}).")
                }
                val body = resp.body?.string().orEmpty()
                val lines = parseFormattedLines(cleanWord, body)
                apiCacheDao.put(
                    ApiCacheEntity(
                        cacheKey = cacheKey,
                        payloadJson = body,
                        fetchedAt = now,
                        expiresAt = now + SEVEN_DAYS_MS,
                    ),
                )
                DictResult.Found(lines, fromCache = false)
            }
        } catch (_: Exception) {
            DictResult.NotFound("Network error looking up '$cleanWord'.")
        }
    }

    private fun parseFormattedLines(word: String, bodyJson: String): List<String> {
        val entries = json.decodeFromString<List<DictEntry>>(bodyJson)
        val first = entries.firstOrNull() ?: return listOf("No definitions found for '$word'.")
        val phoneticPart = first.phonetic?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
        val out = mutableListOf("${first.word}$phoneticPart")
        var count = 0
        for (meaning in first.meanings) {
            for (def in meaning.definitions) {
                if (count >= 3) break
                out.add("+ (${meaning.partOfSpeech}) ${def.definition}")
                count++
            }
            if (count >= 3) break
        }
        return out
    }

    companion object {
        const val SEVEN_DAYS_MS = 7L * 24L * 3600L * 1000L
    }
}

class DictCommand(
    private val service: DictionaryService,
) : CommandHandler {
    override val name = "dict"
    override val category = "Knowledge"
    override val summary = "Look up English word definitions (7-day cache)"
    override val usage = "dict <word>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val word = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        if (word.isEmpty()) return CommandOutcome.error("Usage: $usage")

        return when (val res = service.lookup(word)) {
            is DictionaryService.DictResult.Found -> {
                val out = res.lines.mapIndexed { idx, line ->
                    val mode = if (idx == 0) ConsoleOutputMode.WARNING else ConsoleOutputMode.STDOUT
                    CommandOutputLine(line, mode)
                }
                CommandOutcome(0, out)
            }
            is DictionaryService.DictResult.NotFound -> CommandOutcome.error(res.message)
        }
    }
}

@Serializable
private data class MyMemoryResponse(
    val responseData: MyMemoryData? = null,
    val responseStatus: Int = 200,
)

@Serializable
private data class MyMemoryData(
    val translatedText: String = "",
)

@Serializable
private data class LibreTranslateResponse(
    val translatedText: String = "",
)

class TranslateService(
    private val client: OkHttpClient = HttpClientProvider.utilityClient,
    private val myMemoryUrl: String = "https://api.mymemory.translated.net/get",
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translate(
        targetLang: String,
        text: String,
        sourceLang: String = "en",
        customLibreEndpoint: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!customLibreEndpoint.isNullOrBlank()) {
                val payload = """{"q":${jsonString(text)},"source":${jsonString(sourceLang)},"target":${jsonString(targetLang)},"format":"text"}"""
                val req = Request.Builder()
                    .url(customLibreEndpoint)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Translation failed (HTTP ${resp.code})")
                    val parsed = json.decodeFromString<LibreTranslateResponse>(resp.body?.string().orEmpty())
                    parsed.translatedText.ifBlank { error("Empty translation response.") }
                }
            } else {
                val effectiveSrc = if (sourceLang.equals(targetLang, ignoreCase = true)) "Autodetect" else sourceLang
                val url = myMemoryUrl.toHttpUrl().newBuilder()
                    .addQueryParameter("q", text)
                    .addQueryParameter("langpair", "$effectiveSrc|$targetLang")
                    .build()
                val req = Request.Builder().url(url).get().build()
                HttpClientProvider.executeGetWithBackoff(client, req).use { resp ->
                    if (!resp.isSuccessful) error("Translation failed (HTTP ${resp.code})")
                    val parsed = json.decodeFromString<MyMemoryResponse>(resp.body?.string().orEmpty())
                    parsed.responseData?.translatedText?.ifBlank { null }
                        ?: error("Translation returned empty text.")
                }
            }
        }
    }

    private fun jsonString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
}

class TranslateCommand(
    private val service: TranslateService,
) : CommandHandler {
    override val name = "translate"
    override val category = "Knowledge"
    override val summary = "Translate text (default keyless MyMemory, optional -libre=<url>)"
    override val usage = "translate [-src=en] [-libre=<url>] <targetLang> <text>"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val targetLang = ast.positionalArgs.firstOrNull()?.trim().orEmpty()
        val text = ast.positionalArgs.drop(1).joinToString(" ").trim()
        if (targetLang.isEmpty() || text.isEmpty()) {
            return CommandOutcome.error("Usage: $usage")
        }
        val sourceLang = ast.flagValue("src") ?: "en"
        val libreUrl = ast.flagValue("libre")

        return service.translate(targetLang, text, sourceLang, libreUrl).fold(
            onSuccess = { translated ->
                CommandOutcome.ok(
                    CommandOutputLine("Translated ($targetLang):", ConsoleOutputMode.WARNING),
                    CommandOutputLine(translated, ConsoleOutputMode.SUCCESS),
                )
            },
            onFailure = { err ->
                CommandOutcome.error(err.message ?: "Translation failed.")
            },
        )
    }
}

class NotesCommand : CommandHandler {
    override val name = "notes"
    override val category = "Productivity"
    override val summary = "Manage local terminal notes (add | ls | view <id> | rm <id>)"
    override val usage = "notes [add <title> :: <body> | ls | view <id> | rm <id>]"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val sub = ast.positionalArgs.firstOrNull()?.lowercase(Locale.ROOT) ?: "ls"
        val dao = ctx.database.noteDao()
        val now = System.currentTimeMillis()

        return when (sub) {
            "ls", "list" -> {
                val all = withContext(Dispatchers.IO) { dao.getAll() }
                if (all.isEmpty()) return CommandOutcome.info("No notes yet. Create one: notes add <title> :: <body>")
                val lines = mutableListOf(CommandOutputLine("Notes (${all.size}):", ConsoleOutputMode.WARNING))
                all.forEach { n -> lines.add(CommandOutputLine("+ #${n.id}: ${n.title}", ConsoleOutputMode.STDOUT)) }
                CommandOutcome(0, lines)
            }
            "add" -> {
                val rawBody = ast.rawArgRemainder.removePrefix("add").trim()
                if (rawBody.isEmpty()) return CommandOutcome.error("Usage: notes add <title> :: <body>")
                val splitIdx = rawBody.indexOf("::")
                val (title, body) = if (splitIdx >= 0) {
                    rawBody.substring(0, splitIdx).trim() to rawBody.substring(splitIdx + 2).trim()
                } else {
                    rawBody.take(40) to rawBody
                }
                val id = withContext(Dispatchers.IO) {
                    dao.insert(NoteEntity(title = title.ifEmpty { "Untitled" }, body = body, createdAt = now, updatedAt = now))
                }
                CommandOutcome.success("Saved note #$id: $title")
            }
            "view" -> {
                val id = ast.positionalArgs.getOrNull(1)?.toLongOrNull()
                    ?: return CommandOutcome.error("Usage: notes view <id>")
                val note = withContext(Dispatchers.IO) { dao.getById(id) }
                    ?: return CommandOutcome.error("Note #$id not found.")
                CommandOutcome.ok(
                    CommandOutputLine("Note #${note.id}: ${note.title}", ConsoleOutputMode.WARNING),
                    CommandOutputLine(note.body, ConsoleOutputMode.STDOUT),
                )
            }
            "rm", "del" -> {
                val id = ast.positionalArgs.getOrNull(1)?.toLongOrNull()
                    ?: return CommandOutcome.error("Usage: notes rm <id>")
                val deleted = withContext(Dispatchers.IO) { dao.deleteById(id) }
                if (deleted > 0) CommandOutcome.success("Deleted note #$id.") else CommandOutcome.error("Note #$id not found.")
            }
            else -> CommandOutcome.error("Usage: $usage")
        }
    }
}

@Serializable
private data class ZenQuoteEntry(
    val q: String = "",
    val a: String = "",
)

class QuoteService(
    private val client: OkHttpClient = HttpClientProvider.utilityClient,
    private val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(10),
    private val apiCacheDao: ApiCacheDao? = null,
    private val batchEndpointUrl: String = DEFAULT_BATCH_URL,
    private val randomEndpointUrl: String = DEFAULT_RANDOM_URL,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val randomPicker: (Int) -> Int = { size -> Random.nextInt(size) },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val poolLock = Any()
    private val unseenPool = ArrayList<Pair<String, String>>()
    private var cachedBatchRaw: String? = null
    private var inMemoryExpiresAtMs: Long = 0L

    data class QuoteResult(
        val quote: String,
        val author: String,
        val fromOfflineFallback: Boolean,
        val source: String = if (fromOfflineFallback) "offline" else "zenquotes.io",
    )

    suspend fun getRandomQuote(): QuoteResult = withContext(Dispatchers.IO) {
        val now = clockMs()

        // 1. Reuse in-memory unseen pool if still within TTL and non-empty.
        synchronized(poolLock) {
            if (unseenPool.isNotEmpty() && now < inMemoryExpiresAtMs) {
                val chosen = popNextLocked()
                return@withContext QuoteResult(chosen.first, chosen.second, fromOfflineFallback = false, source = "zenquotes.io")
            }
        }

        // 2. Check 6-hour Room api_cache for the cached ZenQuotes 50-quote batch.
        val dbCached = apiCacheDao?.getFresh(CACHE_KEY_BATCH, now)
        if (dbCached != null) {
            val parsedBatch = parseZenQuotesArray(dbCached.payloadJson)
            if (parsedBatch.isNotEmpty()) {
                synchronized(poolLock) {
                    if (cachedBatchRaw != dbCached.payloadJson || unseenPool.isEmpty()) {
                        unseenPool.clear()
                        unseenPool.addAll(parsedBatch)
                        cachedBatchRaw = dbCached.payloadJson
                    }
                    inMemoryExpiresAtMs = dbCached.expiresAt
                    val chosen = popNextLocked()
                    return@withContext QuoteResult(chosen.first, chosen.second, fromOfflineFallback = false, source = "zenquotes.io")
                }
            }
        }

        if (!rateLimiter.tryAcquire()) {
            return@withContext pickOfflineQuote()
        }

        // 3. Fetch fresh batch of 50 quotes from ZenQuotes.io.
        val batchBody = fetchJsonString(batchEndpointUrl)
        val freshBatch = batchBody?.let(::parseZenQuotesArray).orEmpty()
        if (freshBatch.isNotEmpty() && batchBody != null) {
            apiCacheDao?.put(
                ApiCacheEntity(
                    cacheKey = CACHE_KEY_BATCH,
                    payloadJson = batchBody,
                    fetchedAt = now,
                    expiresAt = now + SIX_HOURS_MS,
                ),
            )
            synchronized(poolLock) {
                unseenPool.clear()
                unseenPool.addAll(freshBatch)
                cachedBatchRaw = batchBody
                inMemoryExpiresAtMs = now + SIX_HOURS_MS
                val chosen = popNextLocked()
                return@withContext QuoteResult(chosen.first, chosen.second, fromOfflineFallback = false, source = "zenquotes.io")
            }
        }

        // 4. Secondary fallback to ZenQuotes /api/random endpoint.
        val singleBody = fetchJsonString(randomEndpointUrl)
        val singleQuote = singleBody?.let(::parseZenQuotesArray)?.firstOrNull()
        if (singleQuote != null) {
            return@withContext QuoteResult(singleQuote.first, singleQuote.second, fromOfflineFallback = false, source = "zenquotes.io")
        }

        // 5. Curated offline fallback pool.
        pickOfflineQuote()
    }

    private fun popNextLocked(): Pair<String, String> {
        val idx = randomPicker(unseenPool.size).coerceIn(0, unseenPool.lastIndex)
        return unseenPool.removeAt(idx)
    }

    private suspend fun fetchJsonString(url: String): String? {
        return try {
            val request = Request.Builder().url(url).get().build()
            HttpClientProvider.executeGetWithBackoff(client, request).use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseZenQuotesArray(bodyJson: String): List<Pair<String, String>> {
        return runCatching {
            json.decodeFromString<List<ZenQuoteEntry>>(bodyJson)
                .mapNotNull { entry ->
                    val q = entry.q.trim()
                    if (q.isEmpty()) null else q to entry.a.trim().ifEmpty { "Unknown" }
                }
        }.getOrDefault(emptyList())
    }

    private fun pickOfflineQuote(): QuoteResult {
        val chosen = OFFLINE_QUOTES[randomPicker(OFFLINE_QUOTES.size).coerceIn(0, OFFLINE_QUOTES.lastIndex)]
        return QuoteResult(chosen.first, chosen.second, fromOfflineFallback = true, source = "offline")
    }

    companion object {
        const val DEFAULT_BATCH_URL = "https://zenquotes.io/api/quotes"
        const val DEFAULT_RANDOM_URL = "https://zenquotes.io/api/random"
        const val CACHE_KEY_BATCH = "zenquotes:batch"
        const val SIX_HOURS_MS = 6L * 3600L * 1000L

        val OFFLINE_QUOTES = listOf(
            "Simplicity is prerequisite for reliability." to "Edsger W. Dijkstra",
            "Perfection is achieved not when there is nothing more to add, but when there is nothing left to take away." to "Antoine de Saint-Exupéry",
            "Programs must be written for people to read, and only incidentally for machines to execute." to "Harold Abelson",
            "Do one thing and do it well." to "Doug McIlroy",
            "Focus is a matter of deciding what things you are not going to do." to "John Carmack",
            "Talk is cheap. Show me the code." to "Linus Torvalds",
            "Premature optimization is the root of all evil." to "Donald Knuth",
            "Make it work, make it right, make it fast." to "Kent Beck",
            "Simplicity is about subtracting the obvious and adding the meaningful." to "John Maeda",
            "The simplest way to achieve simplicity is through thoughtful reduction." to "John Maeda",
            "Good design is as little design as possible." to "Dieter Rams",
            "Controlling complexity is the essence of computer programming." to "Brian Kernighan",
            "The best way to predict the future is to invent it." to "Alan Kay",
            "A ship in port is safe, but that's not what ships are built for." to "Grace Hopper",
            "There are two ways to write error-free programs; only the third one works." to "Alan J. Perlis",
            "First, solve the problem. Then, write the code." to "John Johnson",
            "You have power over your mind—not outside events. Realize this, and you will find strength." to "Marcus Aurelius",
            "Luck is what happens when preparation meets opportunity." to "Seneca",
            "No man is free who is not master of himself." to "Epictetus",
            "Nature does not hurry, yet everything is accomplished." to "Lao Tzu",
        )
    }
}

class QuoteCommand(
    private val quoteService: QuoteService,
) : CommandHandler {
    override val name = "quote"
    override val category = "Knowledge"
    override val summary = "Fetch an inspiring quote (ZenQuotes.io 6h cache + offline fallback)"
    override val usage = "quote"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val res = quoteService.getRandomQuote()
        val attribution = "  \u2014 ${res.author}  (${res.source})"
        return CommandOutcome.ok(
            CommandOutputLine("\u201C${res.quote}\u201D", ConsoleOutputMode.STDOUT, isItalic = true),
            CommandOutputLine(attribution, ConsoleOutputMode.SUCCESS),
        )
    }
}

@Serializable
private data class BoredResponse(
    val activity: String = "",
    val type: String = "",
    val participants: Int = 1,
)

class BoredService(
    private val client: OkHttpClient = HttpClientProvider.utilityClient,
    private val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(10),
    private val endpointUrl: String = "https://bored-api.appbrewery.com/random",
) {
    private val json = Json { ignoreUnknownKeys = true }

    data class BoredActivityResult(
        val activity: String,
        val category: String,
        val fromOfflineFallback: Boolean,
    )

    suspend fun getRandomActivity(): BoredActivityResult = withContext(Dispatchers.IO) {
        if (!rateLimiter.tryAcquire()) {
            return@withContext pickOfflineFallback()
        }
        try {
            val req = Request.Builder().url(endpointUrl).get().build()
            HttpClientProvider.executeGetWithBackoff(client, req, maxRetries = 1).use { resp ->
                if (!resp.isSuccessful) return@withContext pickOfflineFallback()
                val parsed = json.decodeFromString<BoredResponse>(resp.body?.string().orEmpty())
                if (parsed.activity.isBlank()) return@withContext pickOfflineFallback()
                BoredActivityResult(
                    activity = parsed.activity,
                    category = parsed.type.ifBlank { "general" },
                    fromOfflineFallback = false,
                )
            }
        } catch (_: Exception) {
            pickOfflineFallback()
        }
    }

    private fun pickOfflineFallback(): BoredActivityResult {
        val (activity, cat) = OFFLINE_ACTIVITIES.random()
        return BoredActivityResult(activity, cat, fromOfflineFallback = true)
    }

    companion object {
        val OFFLINE_ACTIVITIES: List<Pair<String, String>> = listOf(
            "Take a 15-minute walk without looking at your phone" to "relaxation",
            "Organize your desktop or downloads folder" to "busywork",
            "Sketch a quick UI wireframe on paper" to "diy",
            "Write a short 3-bullet journal entry about today" to "relaxation",
            "Learn 5 keyboard shortcuts for your main code editor" to "education",
            "Brew a cup of tea or coffee mindfully" to "cooking",
            "Stretch your shoulders, neck, and wrists for 5 minutes" to "recreational",
            "Read one technical article or chapter from a book" to "education",
            "Clean your keyboard and phone screen" to "busywork",
            "Practice typing drills for 5 minutes" to "education",
            "Plan tomorrow's top 3 priorities with 'todo add'" to "productivity",
            "Try solving a classic algorithm puzzle on paper" to "education",
            "Cook a simple meal from scratch" to "cooking",
            "Listen to an album start-to-finish with eyes closed" to "music",
            "Call a friend or family member you haven't spoken to recently" to "social",
            "Do 20 push-ups or squats to reset your energy" to "recreational",
            "Backup important personal files and notes" to "busywork",
            "Look outside and spot 3 details you never noticed before" to "relaxation",
            "Write a custom Shiro CLI alias for your most frequent workflow" to "productivity",
            "Learn 5 words in a new language using 'translate'" to "education",
        )
    }
}

class BoredCommand(
    private val service: BoredService,
) : CommandHandler {
    override val name = "bored"
    override val category = "Knowledge"
    override val summary = "Suggest a random activity when bored (online + offline fallback)"
    override val usage = "bored"

    override suspend fun execute(ctx: CommandContext, ast: ParsedCommandAST): CommandOutcome {
        val result = service.getRandomActivity()
        val tag = if (result.fromOfflineFallback) " [offline]" else ""
        return CommandOutcome.ok(
            CommandOutputLine("Idea [${result.category}]$tag:", ConsoleOutputMode.WARNING),
            CommandOutputLine(result.activity, ConsoleOutputMode.SUCCESS),
        )
    }
}
