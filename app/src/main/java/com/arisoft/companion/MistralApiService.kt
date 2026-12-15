package com.arisoft.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class MistralApiService {

    companion object {
        @Volatile var API_KEY: String = ""
        @Volatile var selectedModelId: String = AiEngine.MISTRAL.modelId
        private const val MISTRAL_URL = "https://api.mistral.ai/v1/chat/completions"

        fun isConfigured(): Boolean =
            API_KEY.isNotBlank() && !API_KEY.startsWith("YOUR_") && !API_KEY.startsWith("MY_")
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val anthropicFallback = AnthropicApiService()

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    data class MistralModel(val id: String, val displayName: String, val supportsChat: Boolean?, val supportsVision: Boolean?)

    suspend fun fetchModels(): Result<List<MistralModel>> = withContext(Dispatchers.IO) {
        try {
            val key = API_KEY
            require(key.isNotBlank()) { "Configurează cheia Mistral" }
            val request = Request.Builder()
                .url("https://api.mistral.ai/v1/models")
                .addHeader("Authorization", "Bearer $key")
                .build()
            val root = client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Catalog Mistral: HTTP ${response.code}" }
                json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
            }
            val models = root["data"]!!.jsonArray.mapNotNull { item ->
                val obj = item.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val capabilities = obj["capabilities"] as? JsonObject
                MistralModel(
                    id,
                    obj["name"]?.jsonPrimitive?.contentOrNull ?: id,
                    capabilities?.get("completion_chat")?.jsonPrimitive?.booleanOrNull,
                    capabilities?.get("vision")?.jsonPrimitive?.booleanOrNull
                )
            }.distinctBy { it.id }
            check(API_KEY == key) { "Cheia API s-a schimbat" }
            Result.success(models)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
    }

    suspend fun sendMessage(
        messages: List<Message>,
        systemPrompt: String,
        memories: List<MemoryEntry> = emptyList(),
        useWebSearch: Boolean = false,
        onDelta: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext HybridFreeAi.send(messages)
        }
        if (messages.none { it.role == MessageRole.USER && (it.content.isNotBlank() || it.imageBase64 != null) }) return@withContext Result.failure(IllegalArgumentException("Mesaj utilizator absent"))
        val modelId = selectedModelId
        val key = API_KEY
        val lastUserPrompt = messages.lastOrNull { it.role == MessageRole.USER }?.content ?: ""
        val webContext = if (useWebSearch && lastUserPrompt.isNotBlank()) {
            anthropicFallback.fetchWebSearchContext(lastUserPrompt)
        } else ""
        if (useWebSearch && webContext.isBlank()) return@withContext Result.failure(IllegalStateException("Căutarea web nu a furnizat rezultate"))

        val temporalBlock = "\n\n" + AriSoftTemporalContext.systemTemporalDirective()


        try {
            val memoryBlock = if (memories.isNotEmpty()) {
                "\n\n[MEMORIE AriSoft]\n" + memories.take(15).joinToString("\n") { "- ${it.key}: ${it.value}" }
            } else ""

            val webBlock = if (webContext.isNotBlank()) {
                "\n\n[CONTEXT WEB NECONFIRMAT INDEPENDENT]\n$webContext"
            } else ""

            val msgArray = buildJsonArray {
                addJsonObject {
                    put("role", "system")
                    put("content", systemPrompt + temporalBlock + memoryBlock + webBlock)
                }
                messages.filter { !it.isThinking }.takeLast(20).forEach { m ->
                    if (m.role != MessageRole.SYSTEM) {
                        addJsonObject {
                            put("role", if (m.role == MessageRole.USER) "user" else "assistant")
                            if (m.role == MessageRole.USER && m.imageBase64 != null) {
                                require(m.imageMimeType in setOf("image/jpeg", "image/png", "image/webp", "image/gif")) { "Format imagine nesuportat" }
                                putJsonArray("content") {
                                    addJsonObject {
                                        put("type", "text")
                                        put("text", m.content.ifBlank { "Analizează imaginea." })
                                    }
                                    addJsonObject {
                                        put("type", "image_url")
                                        put("image_url", "data:${m.imageMimeType};base64,${m.imageBase64}")
                                    }
                                }
                            } else {
                                put("content", m.content)
                            }
                        }
                    }
                }
            }

            val bodyJson = buildJsonObject {
                if (onDelta != null) put("stream", true)
                put("model", modelId)
                put("messages", msgArray)
                put("temperature", 0.7)
                put("max_tokens", 2048)
            }.toString()

            val req = Request.Builder()
                .url(MISTRAL_URL)
                .addHeader("Authorization", "Bearer $key")
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            if (onDelta != null) {
                val output = StringBuilder()
                var finished = false
                client.newCall(req).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val source = checkNotNull(response.body).source()
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.substringAfter("data:").trim()
                        if (data == "[DONE]") { finished = true; break }
                        val event = json.parseToJsonElement(data).jsonObject
                        if (event["error"] != null || event["type"]?.jsonPrimitive?.contentOrNull == "error") error("Eroare streaming furnizor")
                        val choice = (event["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                        val delta = choice?.get("delta") as? JsonObject
                        val text = (delta?.get("content") as? JsonPrimitive)?.contentOrNull
                        if (!text.isNullOrEmpty()) { output.append(text); onDelta(output.toString()) }
                    }
                }
                check(finished && output.isNotBlank()) { "Flux incomplet sau gol" }
                return@withContext Result.success(output.toString())
            }
            val raw = client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext Result.failure(Exception("HTTP ${r.code}"))
                r.body?.string().orEmpty()
            }

            val root = json.parseToJsonElement(raw).jsonObject
            val reply = root["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")?.jsonObject?.get("content")
            val replyText = when (reply) {
                is JsonPrimitive -> reply.contentOrNull.orEmpty()
                is JsonArray -> reply.mapNotNull { item ->
                    (item as? JsonObject)?.takeIf { it["type"]?.jsonPrimitive?.contentOrNull == "text" }
                        ?.get("text")?.jsonPrimitive?.contentOrNull
                }.joinToString("\n")
                else -> ""
            }

            if (replyText.isBlank()) Result.failure(IllegalStateException("Răspuns gol")) else Result.success(replyText)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
