package com.coderGtm.yantra.ai

import com.coderGtm.yantra.network.HttpClientProvider
import com.coderGtm.yantra.network.TokenBucketRateLimiter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale

enum class AiProvider(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val defaultEndpoint: String,
) {
    OPENAI("openai", "OpenAI", "gpt-4o-mini", "https://api.openai.com/v1/chat/completions"),
    DEEPSEEK("deepseek", "DeepSeek", "deepseek-chat", "https://api.deepseek.com/chat/completions"),
    ANTHROPIC("anthropic", "Anthropic Claude", "claude-3-5-haiku-latest", "https://api.anthropic.com/v1/messages"),
    GEMINI("gemini", "Google Gemini", "gemini-2.5-flash", "https://generativelanguage.googleapis.com/v1beta/models"),
    CUSTOM("custom", "Custom OpenAI-Compatible", "gpt-4o-mini", "https://api.openai.com/v1/chat/completions");

    companion object {
        fun fromId(raw: String): AiProvider =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) } ?: OPENAI
    }
}

@Serializable
private data class OpenAiMessage(
    val role: String = "assistant",
    val content: String? = null,
    @SerialName("reasoning_content")
    val reasoningContent: String? = null,
)

@Serializable
private data class OpenAiChatRequest(
    val model: String,
    val messages: List<OpenAiRequestMessage>,
)

@Serializable
private data class OpenAiRequestMessage(
    val role: String,
    val content: String,
)

@Serializable
private data class OpenAiChoice(
    val message: OpenAiMessage? = null,
)

@Serializable
private data class OpenAiChatResponse(
    val choices: List<OpenAiChoice> = emptyList(),
)

@Serializable
private data class AnthropicRequest(
    val model: String,
    @SerialName("max_tokens")
    val maxTokens: Int = 1024,
    val system: String,
    val messages: List<OpenAiRequestMessage>,
)

@Serializable
private data class AnthropicContentBlock(
    val type: String = "",
    val text: String? = null,
)

@Serializable
private data class AnthropicResponse(
    val content: List<AnthropicContentBlock> = emptyList(),
)

@Serializable
private data class GeminiPart(
    val text: String? = null,
)

@Serializable
private data class GeminiContent(
    val parts: List<GeminiPart> = emptyList(),
)

@Serializable
private data class GeminiRequest(
    val contents: List<GeminiContent>,
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null,
)

@Serializable
private data class GeminiResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
)

@Serializable
private data class ApiErrorEnvelope(
    val error: ApiErrorBody? = null,
)

@Serializable
private data class ApiErrorBody(
    val message: String? = null,
)

class AiClient(
    private val keyStore: AiKeyStorage,
    private val client: OkHttpClient = HttpClientProvider.aiClient,
    private val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(12),
    private val customEndpointOverride: String? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    sealed class AiResult {
        data class Success(
            val markdown: String,
            val provider: AiProvider,
            val model: String,
        ) : AiResult()

        data class Error(val message: String) : AiResult()
    }

    suspend fun ask(
        prompt: String,
        providerId: String,
        modelOverride: String = "",
        baseUrlOverride: String = "",
    ): AiResult {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return AiResult.Error("Usage: ai <prompt> | ai config")

        val provider = AiProvider.fromId(providerId)
        val apiKey = keyStore.getApiKey(provider.id)
        if (apiKey.isNullOrBlank()) {
            return AiResult.Error(
                "No API key configured for ${provider.displayName}. Run 'ai config' to add your BYOK key.",
            )
        }
        if (!rateLimiter.tryAcquire()) {
            return AiResult.Error("AI rate limit reached (12/min). Wait a moment before retrying.")
        }

        val model = modelOverride.trim().ifEmpty { provider.defaultModel }
        val configuredUrl = (customEndpointOverride ?: baseUrlOverride).trim()

        return withContext(Dispatchers.IO) {
            try {
                val request = buildRequest(provider, model, apiKey, cleanPrompt, configuredUrl)
                client.newCall(request).execute().use { resp ->
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val apiMsg = runCatching {
                            json.decodeFromString<ApiErrorEnvelope>(rawBody).error?.message
                        }.getOrNull()
                        val hint = when (resp.code) {
                            401, 403 -> "Invalid or unauthorized API key for ${provider.displayName}."
                            429 -> "Rate limited or quota exceeded by ${provider.displayName}."
                            else -> apiMsg ?: "HTTP ${resp.code} from ${provider.displayName}"
                        }
                        return@withContext AiResult.Error(hint)
                    }
                    val text = parseResponse(provider, rawBody)
                    if (text.isBlank()) {
                        AiResult.Error("${provider.displayName} returned an empty response.")
                    } else {
                        AiResult.Success(text.trim(), provider, model)
                    }
                }
            } catch (e: Exception) {
                AiResult.Error("AI request failed: ${e.message ?: "network error"}")
            }
        }
    }

    private fun buildRequest(
        provider: AiProvider,
        model: String,
        apiKey: String,
        prompt: String,
        customUrl: String,
    ): Request {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        return when (provider) {
            AiProvider.OPENAI, AiProvider.DEEPSEEK, AiProvider.CUSTOM -> {
                val endpoint = customUrl.ifEmpty { provider.defaultEndpoint }
                val payload = json.encodeToString(
                    OpenAiChatRequest(
                        model = model,
                        messages = listOf(
                            OpenAiRequestMessage("system", SYSTEM_PROMPT),
                            OpenAiRequestMessage("user", prompt),
                        ),
                    ),
                )
                Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .post(payload.toRequestBody(mediaType))
                    .build()
            }

            AiProvider.ANTHROPIC -> {
                val endpoint = customUrl.ifEmpty { provider.defaultEndpoint }
                val payload = json.encodeToString(
                    AnthropicRequest(
                        model = model,
                        system = SYSTEM_PROMPT,
                        messages = listOf(OpenAiRequestMessage("user", prompt)),
                    ),
                )
                Request.Builder()
                    .url(endpoint)
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", "2023-06-01")
                    .post(payload.toRequestBody(mediaType))
                    .build()
            }

            AiProvider.GEMINI -> {
                val base = customUrl.ifEmpty { provider.defaultEndpoint }.trimEnd('/')
                val endpoint = if (base.contains(":generateContent")) {
                    base
                } else {
                    "$base/$model:generateContent"
                }
                val payload = json.encodeToString(
                    GeminiRequest(
                        contents = listOf(
                            GeminiContent(parts = listOf(GeminiPart("$SYSTEM_PROMPT\n\nUser: $prompt"))),
                        ),
                    ),
                )
                Request.Builder()
                    .url(endpoint)
                    .addHeader("x-goog-api-key", apiKey)
                    .post(payload.toRequestBody(mediaType))
                    .build()
            }
        }
    }

    internal fun parseResponse(provider: AiProvider, rawBody: String): String {
        return when (provider) {
            AiProvider.OPENAI, AiProvider.DEEPSEEK, AiProvider.CUSTOM -> {
                val parsed = json.decodeFromString<OpenAiChatResponse>(rawBody)
                val msg = parsed.choices.firstOrNull()?.message ?: return ""
                val content = msg.content?.trim().orEmpty()
                val reasoning = msg.reasoningContent?.trim().orEmpty()
                when {
                    content.isNotEmpty() && reasoning.isNotEmpty() ->
                        "_Reasoning:_\n$reasoning\n\n$content"
                    content.isNotEmpty() -> content
                    reasoning.isNotEmpty() -> reasoning
                    else -> ""
                }
            }

            AiProvider.ANTHROPIC -> {
                val parsed = json.decodeFromString<AnthropicResponse>(rawBody)
                parsed.content
                    .mapNotNull { it.text?.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n\n")
            }

            AiProvider.GEMINI -> {
                val parsed = json.decodeFromString<GeminiResponse>(rawBody)
                parsed.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.mapNotNull { it.text?.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.joinToString("\n\n")
                    .orEmpty()
            }
        }
    }

    companion object {
        private const val SYSTEM_PROMPT =
            "You are Shiro, a concise, helpful terminal assistant inside an Android CLI launcher. Format code and steps cleanly in Markdown."

        fun isValidCustomEndpoint(url: String): Boolean {
            val clean = url.trim().lowercase(Locale.ROOT)
            return clean.startsWith("https://") ||
                clean.startsWith("http://localhost") ||
                clean.startsWith("http://127.0.0.1") ||
                clean.startsWith("http://10.0.2.2")
        }
    }
}
