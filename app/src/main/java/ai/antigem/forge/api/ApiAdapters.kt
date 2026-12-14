package ai.antigem.forge.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The wire formats that are not compatible with each other; each has its own adapter below. */
enum class ApiFormat(val label: String, val defaultEndpoint: String) {
    OPENAI("OpenAI compatible", "/chat/completions"),
    ANTHROPIC("Anthropic compatible", "/v1/messages"),
    GEMINI("Google Gemini", "/v1beta/models/{model}:generateContent"),
    OLLAMA("Ollama", "/api/chat")
}

@Serializable
data class ProviderConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val endpoint: String,
    val apiKey: String = "",
    val model: String = "",
    val format: ApiFormat = ApiFormat.OPENAI,
    /** One "Header-Name: value" per line. */
    val headers: String = ""
)

data class Preset(val name: String, val baseUrl: String, val format: ApiFormat)

val PRESETS = listOf(
    Preset("OpenAI", "https://api.openai.com/v1", ApiFormat.OPENAI),
    Preset("Anthropic", "https://api.anthropic.com", ApiFormat.ANTHROPIC),
    Preset("OpenRouter", "https://openrouter.ai/api/v1", ApiFormat.OPENAI),
    Preset("Google Gemini", "https://generativelanguage.googleapis.com", ApiFormat.GEMINI),
    Preset("Groq", "https://api.groq.com/openai/v1", ApiFormat.OPENAI),
    Preset("Together AI", "https://api.together.xyz/v1", ApiFormat.OPENAI),
    Preset("Ollama", "http://127.0.0.1:11434", ApiFormat.OLLAMA),
    Preset("Custom", "", ApiFormat.OPENAI)
)

data class ChatTurn(val fromUser: Boolean, val text: String)

data class HttpSpec(val url: String, val headers: Map<String, String>, val body: String?)

object ApiAdapters {
    private const val MAX_TOKENS = 1024
    private val json = Json { ignoreUnknownKeys = true }

    /** Why this configuration must not be sent, or null when it is fine. */
    fun problem(p: ProviderConfig, needModel: Boolean = true): String? {
        val url = p.baseUrl.trim()
        val m = Regex("^(https?)://(\\[[0-9a-fA-F:]+]|[^/:?#\\s@]+)(:\\d+)?(/[^\\s]*)?$").find(url)
            ?: return "Enter a base URL such as https://api.example.com/v1"
        val (scheme, host) = m.destructured
        if (scheme == "http" && !isLocalHost(host) && (p.apiKey.isNotBlank() || p.headers.isNotBlank()))
            return "Refusing to send a key over unencrypted http. Use https, or a local network address."
        if (p.endpoint.contains("://") || (p.endpoint.isNotEmpty() && !p.endpoint.startsWith("/")))
            return "The endpoint is a path and starts with /"
        if (needModel && p.model.isBlank()) return "Enter a model ID"
        headerLines(p).forEach { line ->
            val i = line.indexOf(':')
            val name = if (i > 0) line.substring(0, i).trim() else ""
            if (!name.matches(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]+"))) return "Each custom header is written as Name: value"
            if (line.substring(i + 1).any { it.code !in 32..126 }) return "Header values must be plain ASCII"
        }
        if (p.apiKey.any { it.code !in 33..126 }) return "The API key contains spaces or unusual characters"
        return null
    }

    fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "[::1]") return true
        val n = host.split('.').map { it.toIntOrNull() ?: return false }
        if (n.size != 4 || n.any { it !in 0..255 }) return false
        return n[0] == 127 || n[0] == 10 || (n[0] == 192 && n[1] == 168) || (n[0] == 172 && n[1] in 16..31)
    }

    private fun headerLines(p: ProviderConfig) = p.headers.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun headers(p: ProviderConfig): Map<String, String> {
        val h = linkedMapOf<String, String>()
        if (p.apiKey.isNotBlank()) when (p.format) {
            ApiFormat.OPENAI, ApiFormat.OLLAMA -> h["Authorization"] = "Bearer ${p.apiKey}"
            ApiFormat.ANTHROPIC -> h["x-api-key"] = p.apiKey
            // a header, never the ?key= query: query strings end up in server and proxy logs
            ApiFormat.GEMINI -> h["x-goog-api-key"] = p.apiKey
        }
        if (p.format == ApiFormat.ANTHROPIC) h["anthropic-version"] = "2023-06-01"
        headerLines(p).forEach { line ->
            val name = line.substringBefore(':').trim()
            h.keys.removeAll { it.equals(name, ignoreCase = true) }
            h[name] = line.substringAfter(':').trim()
        }
        return h
    }

    private fun base(p: ProviderConfig): String {
        val url = p.baseUrl.trim().trimEnd('/')
        // Anthropic paths start with /v1 themselves, while providers usually print their base URL with it
        return if (p.format == ApiFormat.ANTHROPIC) url.removeSuffix("/v1") else url
    }

    fun chat(p: ProviderConfig, turns: List<ChatTurn>): HttpSpec {
        val model = p.model.trim()
        val endpoint = p.endpoint.trim().ifEmpty { p.format.defaultEndpoint }
            .replace("{model}", model.removePrefix("models/"))
        val body = buildJsonObject {
            when (p.format) {
                ApiFormat.GEMINI -> putJsonArray("contents") {
                    turns.forEach { t ->
                        addJsonObject {
                            put("role", if (t.fromUser) "user" else "model")
                            putJsonArray("parts") { addJsonObject { put("text", t.text) } }
                        }
                    }
                }
                else -> {
                    put("model", model)
                    putJsonArray("messages") {
                        turns.forEach { t ->
                            addJsonObject { put("role", if (t.fromUser) "user" else "assistant"); put("content", t.text) }
                        }
                    }
                    if (p.format == ApiFormat.ANTHROPIC) put("max_tokens", MAX_TOKENS)
                    if (p.format == ApiFormat.OLLAMA) put("stream", false)
                }
            }
        }
        return HttpSpec(base(p) + endpoint, headers(p), body.toString())
    }

    fun models(p: ProviderConfig): HttpSpec {
        val path = when (p.format) {
            ApiFormat.OPENAI -> "/models"
            ApiFormat.ANTHROPIC -> "/v1/models"
            ApiFormat.GEMINI -> "/v1beta/models"
            ApiFormat.OLLAMA -> "/api/tags"
        }
        return HttpSpec(base(p) + path, headers(p), null)
    }

    private fun JsonElement?.obj() = this as? JsonObject
    private fun JsonElement?.arr() = this as? JsonArray
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.contentOrNull

    /** The reply text, or an IllegalStateException saying what was wrong with the answer. */
    fun reply(format: ApiFormat, body: String): String {
        val root = runCatching { json.parseToJsonElement(body).obj() }.getOrNull()
            ?: error("The server did not answer with JSON. Check the base URL and endpoint.")
        val text = when (format) {
            ApiFormat.OPENAI -> root["choices"].arr()?.firstOrNull().obj()?.get("message").obj()?.get("content").str()
            ApiFormat.ANTHROPIC -> root["content"].arr()?.mapNotNull { it.obj()?.get("text").str() }?.joinToString("")
            ApiFormat.GEMINI -> root["candidates"].arr()?.firstOrNull().obj()?.get("content").obj()?.get("parts").arr()
                ?.mapNotNull { it.obj()?.get("text").str() }?.joinToString("")
            ApiFormat.OLLAMA -> root["message"].obj()?.get("content").str()
        }
        return text?.takeIf { it.isNotEmpty() } ?: error("The answer has no text in the ${format.label} format.")
    }

    fun modelIds(format: ApiFormat, body: String): List<String> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
        val list = root.arr() ?: root.obj()?.let { it["data"].arr() ?: it["models"].arr() } ?: return emptyList()
        val key = if (format == ApiFormat.OPENAI || format == ApiFormat.ANTHROPIC) "id" else "name"
        return list.mapNotNull { it.obj()?.get(key).str()?.removePrefix("models/") }.distinct().sorted()
    }
}
