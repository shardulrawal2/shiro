package com.coderGtm.yantra.ai

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class AiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private lateinit var keyStore: InMemoryAiKeyStore

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(1, TimeUnit.SECONDS)
            .build()
        keyStore = InMemoryAiKeyStore()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `deepseek handles null reasoning_content and null content safely`() = runBlocking {
        keyStore.setApiKey("deepseek", "sk-ds-test")
        val ai = AiClient(
            keyStore = keyStore,
            client = client,
            customEndpointOverride = server.url("/chat/completions").toString(),
        )

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"role":"assistant","content":"Hello from DeepSeek","reasoning_content":null}}]}""",
            ),
        )
        val ok = ai.ask("hi", "deepseek") as AiClient.AiResult.Success
        assertEquals("Hello from DeepSeek", ok.markdown)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"role":"assistant","content":null,"reasoning_content":"Thinking fallback"}}]}""",
            ),
        )
        val reasoningOnly = ai.ask("think", "deepseek") as AiClient.AiResult.Success
        assertEquals("Thinking fallback", reasoningOnly.markdown)
    }

    @Test
    fun `anthropic gemini and openai error paths behave cleanly`() = runBlocking {
        keyStore.setApiKey("anthropic", "sk-ant-test")
        keyStore.setApiKey("gemini", "gem-test")

        val ai = AiClient(
            keyStore = keyStore,
            client = client,
            customEndpointOverride = server.url("/v1").toString(),
        )

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"content":[{"type":"text","text":"**Claude** answer"}]}""",
            ),
        )
        val antRes = ai.ask("hi", "anthropic") as AiClient.AiResult.Success
        assertEquals("**Claude** answer", antRes.markdown)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"content":{"parts":[{"text":"Gemini response"}]}}]}""",
            ),
        )
        val gemRes = ai.ask("hi", "gemini") as AiClient.AiResult.Success
        assertEquals("Gemini response", gemRes.markdown)

        val missingKey = ai.ask("hi", "openai") as AiClient.AiResult.Error
        assertTrue(missingKey.message.contains("No API key configured"))

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Bad key"}}"""))
        val unauthorized = ai.ask("hi", "anthropic") as AiClient.AiResult.Error
        assertTrue(unauthorized.message.contains("Invalid or unauthorized API key"))
    }
}
