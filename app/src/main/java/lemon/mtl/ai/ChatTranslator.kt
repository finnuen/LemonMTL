package lemon.mtl.ai

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

/**
 * One client for every OpenAI-compatible chat API (OpenAI, DeepSeek,
 * OpenRouter, Groq, Mistral, xAI, Together and any custom base URL).
 *
 * The page image is not sent: most of these providers need a vision model and
 * a different request shape, and the surrounding text already carries the
 * continuity the prompt asks for.
 */
class ChatTranslator(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    private val session: String = "",
) : Translator {

    override val label: String = "Chat"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** OpenCode Go routes by session and asks clients to name themselves. */
    private val openCode: Boolean
        get() = baseUrl.contains("opencode.ai", ignoreCase = true)

    private fun prepare(connection: HttpURLConnection) {
        connection.setRequestProperty("User-Agent", USER_AGENT)
        if (openCode && session.isNotBlank()) {
            connection.setRequestProperty("x-opencode-session", session)
        }
    }

    override suspend fun translate(
        texts: List<String>,
        sourceLanguage: String,
        targetLanguage: String,
        instructions: String,
        @Suppress("UNUSED_PARAMETER") page: Bitmap?,
        reasoning: String,
    ): List<String> = withContext(Dispatchers.IO) {
        if (texts.isEmpty()) return@withContext emptyList()
        val prompt = TranslationPrompt.build(texts, sourceLanguage, targetLanguage, instructions)
        val body = buildJsonObject {
            put("model", model.ifBlank { "gpt-4o-mini" })
            // Reasoning endpoints (o1/o3/o4, GPT-5, DeepSeek reasoner) reject
            // a temperature other than the default; sending 0.2 made every
            // translation fail with a 400.
            if (!isReasoningModel(model)) put("temperature", 0.2)
            // OpenRouter nests the effort under "reasoning"; the other
            // OpenAI-compatible services take the flat reasoning_effort.
            if (reasoning != Reasoning.OFF) {
                if (baseUrl.contains("openrouter.ai")) {
                    put(
                        "reasoning",
                        buildJsonObject { put("effort", Reasoning.effort(reasoning)) },
                    )
                } else {
                    put("reasoning_effort", Reasoning.effort(reasoning))
                }
            }
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", "You translate manga dialogue. Reply with a JSON array of strings only.")
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }
        val response = post("/chat/completions", body.toString())
        val content = runCatching {
            json.parseToJsonElement(response).jsonObject["choices"]!!.jsonArray[0]
                .jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
        }.getOrNull() ?: throw IllegalStateException("The provider returned an unexpected response.")
        parseTranslations(content, texts.size)
    }

    override suspend fun listModels(): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val response = get("/models")
            json.parseToJsonElement(response).jsonObject["data"]!!.jsonArray
                .mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.content }
                .sorted()
        }.onFailure {
            // An empty list in the picker reads as "this provider has no
            // models"; the log keeps the real reason.
            PipelineLog.line("models: the list could not be read: ${it.message}")
        }.getOrDefault(emptyList())
    }

    override suspend fun test(): String {
        val out = translate(listOf("こんにちは"), "Japanese", "English", "")
        return "OK · ${out.firstOrNull().orEmpty()}"
    }

    private fun get(path: String): String {
        val connection = URL(normalizeBase() + path).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        if (apiKey.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $apiKey")
        prepare(connection)
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        return try {
            readBody(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun post(path: String, body: String): String {
        val connection = URL(normalizeBase() + path).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        if (apiKey.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $apiKey")
        prepare(connection)
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        return try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            readBody(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun readBody(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("$code ${text.take(300)}")
        return text
    }

    private fun normalizeBase(): String = baseUrl.cleanCredential().trimEnd('/')

    private fun isReasoningModel(id: String): Boolean {
        // OpenRouter and friends prefix the id with the vendor: the model's own
        // name is what decides, or `openai/o3-mini` was sent a temperature it
        // rejects.
        val name = id.lowercase().substringAfterLast('/')
        return name.startsWith("o1") || name.startsWith("o3") || name.startsWith("o4") ||
            name.contains("gpt-5") || name.contains("gpt5") ||
            name.contains("reasoner") || name.contains("deepseek-r1")
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000

        /**
         * A page is one request, and a reasoning model can spend the better part
         * of a minute thinking before it writes the array — measured 26 s for
         * eleven lines on Hy4 flash Free, and 62 s for thirty lines on
         * deepseek-v4.1-flash. The old 20 s read cut that answer off mid-flight,
         * and 90 s failed a slower chunk of a chapter; the read waits three
         * minutes, which a 30-segment chunk should never need.
         */
        const val READ_TIMEOUT_MS = 180_000
        val USER_AGENT = "LemonMTL/${lemon.mtl.BuildConfig.VERSION_NAME}"
    }
}
