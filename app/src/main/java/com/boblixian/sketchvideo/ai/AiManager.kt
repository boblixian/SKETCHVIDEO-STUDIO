package com.boblixian.sketchvideo.ai

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.boblixian.sketchvideo.domain.ScriptRequest
import com.boblixian.sketchvideo.domain.StudioScene

enum class AiProvider { OFFLINE, OPENAI_COMPATIBLE, OLLAMA, GEMINI, ANTHROPIC }

class AiManager(context: Context) {
    private val prefs = context.getSharedPreferences("ai_provider_settings", Context.MODE_PRIVATE)
    private val vault = SecretVault(context)

    fun provider(): AiProvider =
        runCatching { AiProvider.valueOf(prefs.getString(KEY_PROVIDER, AiProvider.OFFLINE.name)!!) }
            .getOrDefault(AiProvider.OFFLINE)

    fun endpoint(): String = prefs.getString(KEY_ENDPOINT, "").orEmpty()
    fun model(): String = prefs.getString(KEY_MODEL, "").orEmpty()
    fun hasApiKey(forProvider: AiProvider = provider()): Boolean =
        vault.read(apiKeyName(forProvider)) != null

    fun configure(provider: AiProvider, endpoint: String, model: String, apiKey: String) {
        prefs.edit()
            .putString(KEY_PROVIDER, provider.name)
            .putString(KEY_ENDPOINT, endpoint.trim())
            .putString(KEY_MODEL, model.trim())
            .apply()
        if (apiKey.isNotBlank()) vault.write(apiKeyName(provider), apiKey)
    }

    fun clear() {
        prefs.edit().clear().apply()
        AiProvider.entries.forEach { vault.write(apiKeyName(it), "") }
    }

    suspend fun discoverModels(): List<String> = withContext(Dispatchers.IO) {
        val selected = provider()
        val endpoint = endpoint().trim().trimEnd('/')
        if (selected !in setOf(AiProvider.OLLAMA, AiProvider.OPENAI_COMPATIBLE)) {
            throw IllegalStateException("Model discovery is available for Ollama and OpenAI-compatible endpoints.")
        }
        if (endpoint.isBlank()) throw IllegalStateException("Enter an endpoint URL first.")
        val uri = runCatching { URI(endpoint) }.getOrElse {
            throw IllegalArgumentException("The AI endpoint URL is invalid.", it)
        }
        if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) {
            throw IllegalArgumentException("Use a valid HTTP(S) endpoint URL.")
        }
        val url = if (selected == AiProvider.OLLAMA) URL("$endpoint/api/tags") else URL(
            if (endpoint.endsWith("/v1")) "$endpoint/models" else "$endpoint/v1/models",
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
        }
        if (selected == AiProvider.OPENAI_COMPATIBLE) {
            vault.read(apiKeyName(selected))?.takeIf(String::isNotBlank)?.let {
                connection.setRequestProperty("Authorization", "Bearer $it")
            }
        }
        try {
            val status = connection.responseCode
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Model discovery failed (HTTP $status).")
            val response = JSONObject(body)
            val models = if (selected == AiProvider.OLLAMA) {
                response.getJSONArray("models").let { array ->
                    (0 until array.length()).map { array.getJSONObject(it).getString("name") }
                }
            } else {
                response.getJSONArray("data").let { array ->
                    (0 until array.length()).map { array.getJSONObject(it).getString("id") }
                }
            }
            if (models.isEmpty()) throw IllegalStateException("The server did not report any models.")
            models
        } finally {
            connection.disconnect()
        }
    }

    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        if (provider() == AiProvider.OFFLINE) return@withContext "Offline writer is ready (no network or API key)."
        requestCompletion("Reply with only the word OK.")
        "Connection successful."
    }

    suspend fun writeScript(request: ScriptRequest): List<StudioScene> {
        if (provider() == AiProvider.OFFLINE) return ScriptWriter.writeOffline(request)
        val prompt = """
            Create ${request.sceneCount.coerceIn(1, 12)} whiteboard-animation scenes in ${request.language}.
            Topic: ${request.topic.ifBlank { request.title }}
            Return only a JSON array. Each item must have "title" and "narration" string fields.
            Make narration concise, educational, and suitable for spoken delivery.
        """.trimIndent()
        val response = requestCompletion(prompt)
        val jsonArray = response.substring(response.indexOf('[').coerceAtLeast(0))
        val decoded = runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString(
                ListSerializer(GeneratedScene.serializer()),
                jsonArray,
            )
        }.getOrElse { throw IllegalStateException("The AI response was not a valid scene list.", it) }
        if (decoded.isEmpty()) throw IllegalStateException("The AI returned no scenes.")
        return decoded.take(12).map {
            StudioScene(
                id = UUID.randomUUID().toString(),
                title = it.title.ifBlank { "Scene" },
                narration = it.narration,
                durationSeconds = 5,
            )
        }
    }

    private suspend fun requestCompletion(prompt: String): String = withContext(Dispatchers.IO) {
        val selected = provider()
        if (selected == AiProvider.OFFLINE) return@withContext "OK"
        val endpoint = endpoint().trim().trimEnd('/')
        val model = model().trim()
        if (endpoint.isBlank() || model.isBlank()) {
            throw IllegalStateException("Set an endpoint and model in AI settings first.")
        }
        val uri = runCatching { URI(endpoint) }.getOrElse {
            throw IllegalArgumentException("The AI endpoint URL is invalid.", it)
        }
        if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) {
            throw IllegalArgumentException("Use a valid HTTP(S) endpoint URL.")
        }
        if (selected != AiProvider.OLLAMA && uri.scheme != "https") {
            throw IllegalArgumentException("Cloud AI endpoints must use HTTPS to protect the API key.")
        }
        val url = when (selected) {
            AiProvider.OLLAMA -> URL("$endpoint/api/chat")
            AiProvider.OPENAI_COMPATIBLE -> URL(
                if (endpoint.endsWith("/v1")) "$endpoint/chat/completions"
                else "$endpoint/v1/chat/completions",
            )
            AiProvider.GEMINI -> URL(
                "$endpoint/v1beta/models/${java.net.URLEncoder.encode(model, "UTF-8")}:generateContent",
            )
            AiProvider.ANTHROPIC -> URL("$endpoint/v1/messages")
            AiProvider.OFFLINE -> error("Handled above")
        }
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        val apiKey = vault.read(apiKeyName(selected)).orEmpty()
        if (selected == AiProvider.OPENAI_COMPATIBLE && apiKey.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
        }
        if (selected == AiProvider.GEMINI && apiKey.isNotBlank()) {
            connection.setRequestProperty("x-goog-api-key", apiKey)
        }
        if (selected == AiProvider.ANTHROPIC) {
            if (apiKey.isBlank()) throw IllegalStateException("An Anthropic API key is required.")
            connection.setRequestProperty("x-api-key", apiKey)
            connection.setRequestProperty("anthropic-version", "2023-06-01")
        }
        val payload = if (selected == AiProvider.OLLAMA) {
            JSONObject()
                .put("model", model)
                .put("stream", false)
                .put("messages", org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        } else if (selected == AiProvider.GEMINI) {
            JSONObject().put(
                "contents",
                org.json.JSONArray().put(
                    JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt))),
                ),
            )
        } else if (selected == AiProvider.ANTHROPIC) {
            JSONObject()
                .put("model", model)
                .put("max_tokens", 2048)
                .put("messages", org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        } else {
            JSONObject()
                .put("model", model)
                .put("messages", org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("AI request failed (HTTP $status): ${body.take(300)}")
            }
            val result = JSONObject(body)
            when (selected) {
                AiProvider.OLLAMA -> result.getJSONObject("message").getString("content")
                AiProvider.GEMINI -> result.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                AiProvider.ANTHROPIC -> result.getJSONArray("content").getJSONObject(0).getString("text")
                AiProvider.OPENAI_COMPATIBLE -> result.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content")
                AiProvider.OFFLINE -> "OK"
            }
        } finally {
            connection.disconnect()
        }
    }

    @kotlinx.serialization.Serializable
    private data class GeneratedScene(val title: String = "", val narration: String = "")

    private fun apiKeyName(provider: AiProvider) = "api_key_${provider.name.lowercase()}"

    companion object {
        private const val KEY_PROVIDER = "provider"
        private const val KEY_ENDPOINT = "endpoint"
        private const val KEY_MODEL = "model"
    }
}
