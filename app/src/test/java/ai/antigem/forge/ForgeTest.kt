package ai.antigem.forge

import ai.antigem.forge.api.ApiAdapters
import ai.antigem.forge.api.ApiClient
import ai.antigem.forge.api.ApiFormat
import ai.antigem.forge.api.ChatTurn
import ai.antigem.forge.api.ProviderConfig
import ai.antigem.forge.env.RootfsIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgeTest {
    private fun provider(format: ApiFormat, url: String = "https://api.example.com", key: String = "sk-secret123") =
        ProviderConfig("1", "p", url, format.defaultEndpoint, key, "m1", format)

    private val hi = listOf(ChatTurn(true, "hi"))

    @Test fun openAiRequest() {
        assertEquals(
            "https://api.example.com/v1/messages",
            ApiAdapters.chat(provider(ApiFormat.ANTHROPIC, "https://api.example.com/v1"), hi).url
        )
        val s = ApiAdapters.chat(provider(ApiFormat.OPENAI, "https://api.example.com/v1/"), hi)
        assertEquals("https://api.example.com/v1/chat/completions", s.url)
        assertEquals("Bearer sk-secret123", s.headers["Authorization"])
        assertTrue(s.body!!.contains("\"messages\""))
    }

    @Test fun anthropicRequest() {
        val s = ApiAdapters.chat(provider(ApiFormat.ANTHROPIC), hi)
        assertEquals("sk-secret123", s.headers["x-api-key"])
        assertNotNull(s.headers["anthropic-version"])
        assertNull(s.headers["Authorization"])
        assertTrue(s.body!!.contains("\"max_tokens\""))
    }

    @Test fun geminiKeyIsNotInTheUrl() {
        val s = ApiAdapters.chat(provider(ApiFormat.GEMINI), hi)
        assertEquals("https://api.example.com/v1beta/models/m1:generateContent", s.url)
        assertFalse(s.url.contains("secret"))
        assertEquals("sk-secret123", s.headers["x-goog-api-key"])
    }

    @Test fun replies() {
        assertEquals("a", ApiAdapters.reply(ApiFormat.OPENAI, """{"choices":[{"message":{"content":"a"}}]}"""))
        assertEquals("b", ApiAdapters.reply(ApiFormat.ANTHROPIC, """{"content":[{"type":"text","text":"b"}]}"""))
        assertEquals("c", ApiAdapters.reply(ApiFormat.GEMINI, """{"candidates":[{"content":{"parts":[{"text":"c"}]}}]}"""))
        assertEquals("d", ApiAdapters.reply(ApiFormat.OLLAMA, """{"message":{"content":"d"}}"""))
        assertTrue(runCatching { ApiAdapters.reply(ApiFormat.OPENAI, "<html>") }.isFailure)
    }

    @Test fun modelLists() {
        assertEquals(listOf("x"), ApiAdapters.modelIds(ApiFormat.OPENAI, """{"data":[{"id":"x"}]}"""))
        assertEquals(listOf("y"), ApiAdapters.modelIds(ApiFormat.OPENAI, """[{"id":"y"}]"""))
        assertEquals(listOf("z"), ApiAdapters.modelIds(ApiFormat.GEMINI, """{"models":[{"name":"models/z"}]}"""))
    }

    @Test fun noKeyOverPublicHttp() {
        assertNotNull(ApiAdapters.problem(provider(ApiFormat.OPENAI, "http://api.example.com")))
        assertNull(ApiAdapters.problem(provider(ApiFormat.OLLAMA, "http://192.168.1.5:11434")))
        assertNull(ApiAdapters.problem(provider(ApiFormat.OLLAMA, "http://127.0.0.1:11434", "")))
        assertNotNull(ApiAdapters.problem(provider(ApiFormat.OPENAI, "http://10.example.com")))
    }

    @Test fun errorsHideTheKey() {
        assertFalse(ApiClient.redact("bad key sk-secret123", provider(ApiFormat.OPENAI)).contains("secret"))
    }

    @Test fun newestRootfsComesFromTheChecksumList() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val sums = "$a *ubuntu-base-24.04.3-base-arm64.tar.gz\n$b *ubuntu-base-24.04.4-base-arm64.tar.gz\n$a *ubuntu-base-24.04.4-base-amd64.tar.gz"
        assertEquals(b, RootfsIndex.newest(sums, "24.04", "arm64")!!.sha256)
        assertNull(RootfsIndex.newest(sums, "24.04", "riscv64"))
    }
}
