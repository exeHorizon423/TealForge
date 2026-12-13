package ai.antigem.forge.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Talks to a provider directly from the app; no Linux environment or local server is involved. It has its own client:
 * no logging or inspector interceptors see the key, and redirects are not followed, so a key or a custom header can't
 * be carried to another host.
 */
object ApiClient {
    private val http by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()
    }

    suspend fun chat(p: ProviderConfig, turns: List<ChatTurn>): Result<String> = call(p, needModel = true) {
        ApiAdapters.reply(p.format, send(ApiAdapters.chat(p, turns), p))
    }

    suspend fun models(p: ProviderConfig): Result<List<String>> = call(p, needModel = false) {
        ApiAdapters.modelIds(p.format, send(ApiAdapters.models(p), p)).ifEmpty { error("The server listed no models.") }
    }

    private suspend fun <T> call(p: ProviderConfig, needModel: Boolean, block: () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            val problem = ApiAdapters.problem(p, needModel)
            if (problem != null) Result.failure(IllegalArgumentException(problem))
            else try {
                Result.success(block())
            } catch (e: IOException) {
                Result.failure(IOException("Could not reach the server: ${redact(e.message.orEmpty(), p)}"))
            } catch (e: RuntimeException) {
                Result.failure(IllegalStateException(redact(e.message.orEmpty(), p)))
            }
        }

    private fun send(spec: HttpSpec, p: ProviderConfig): String {
        val builder = Request.Builder().url(spec.url)
        spec.headers.forEach { (k, v) -> builder.header(k, v) }
        spec.body?.let { builder.post(it.toRequestBody("application/json".toMediaType())) }
        http.newCall(builder.build()).execute().use { response ->
            // cap what is read: a wrong URL can point at a huge file
            val body = response.peekBody(4L * 1024 * 1024).string()
            if (!response.isSuccessful) error("HTTP ${response.code}: ${body.take(400)}")
            return body
        }
    }

    fun redact(text: String, p: ProviderConfig): String {
        var out = text
        if (p.apiKey.length >= 4) out = out.replace(p.apiKey, "•••")
        p.headers.lines().map { it.substringAfter(':', "").trim() }.filter { it.length >= 4 }
            .forEach { out = out.replace(it, "•••") }
        return out
    }
}
