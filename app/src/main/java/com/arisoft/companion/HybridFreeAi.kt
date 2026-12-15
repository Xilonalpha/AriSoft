package com.arisoft.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Public, explicitly free routes only. Never sends stored memories or device telemetry. */
object HybridFreeAi {
    @Volatile var enabled = false
        private set
    private var prefs: android.content.SharedPreferences? = null
    fun initialize(context: android.content.Context) {
        prefs = context.applicationContext.getSharedPreferences("hybrid_ai", android.content.Context.MODE_PRIVATE)
        enabled = prefs?.getBoolean("cloud_consent_history_v2", false) ?: false
    }
    fun setCloudConsent(value: Boolean) {
        enabled = value
        if (!value) client.dispatcher.cancelAll()
        prefs?.edit()?.putBoolean("cloud_consent_history_v2", value)?.apply()
    }
    private val client = OkHttpClient.Builder().callTimeout(18, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build()
    private val json = Json { ignoreUnknownKeys = true }
    private data class Route(val name: String, val url: String, val model: String)
    private data class Provider(val name: String, val base: String)
    private val providers = listOf(
        Provider("Kilo", "https://ai-gateway.kilo.ai/api/v1"),
        Provider("BlockRun", "https://blockrun.ai/api/v1")
    )
    private data class Catalog(val routes: List<Route>, val expires: Long)
    private val catalogs = mutableMapOf<String, Catalog>()
    private suspend fun execute(request: Request, limit: Long): Pair<Int, Pair<String?, String>> =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            if (!enabled) {
                continuation.resumeWithException(IOException("Cloud dezactivat"))
                return@suspendCancellableCoroutine
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { continuation.resumeWithException(e) }
                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use { it.code to (it.header("Retry-After") to it.peekBody(limit).string()) } }
                    result.fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
                }
            })
        }
    private val latency = mutableMapOf<String, Long>()
    private val failures = mutableMapOf<String, Long>()
    private fun routeKey(route: Route) = "${route.name}/${route.model}"
    private suspend fun discover(provider: Provider): List<Route> {
        val now = android.os.SystemClock.elapsedRealtime()
        catalogs[provider.name]?.takeIf { it.expires > now }?.let { return it.routes }
        val request = Request.Builder().url(provider.base + "/models").build()
        val routes = run {
            val (code, payload) = execute(request, 4L * 1024 * 1024)
            if (code !in 200..299) {
                if (code == 429) cooldown[provider.name] = now + (payload.first?.toLongOrNull()?.coerceAtLeast(1) ?: 3600L).coerceAtMost(86400) * 1000L
                return emptyList()
            }
            val root = json.parseToJsonElement(payload.second).jsonObject
            (root["data"] as? JsonArray).orEmpty().mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val free = if (provider.name == "Kilo") id.endsWith(":free")
                    else (obj["billing_mode"] as? JsonPrimitive)?.contentOrNull == "free"
                if (!free || id.isBlank()) null else Route(provider.name, provider.base + "/chat/completions", id)
            }.distinctBy { it.model }.sortedBy { it.model }
        }
        catalogs[provider.name] = Catalog(routes, now + 600000L)
        return routes
    }
    private val cooldown = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val gate = kotlinx.coroutines.sync.Mutex()
    suspend fun send(messages: List<Message>): Result<String> = withContext(Dispatchers.IO) { gate.withLock {
        if (!enabled) return@withContext Result.failure(IllegalStateException("Activează cloud gratuit în setări; nu trimite date confidențiale."))
        val user = messages.lastOrNull { it.role == MessageRole.USER }
        if (user == null || user.imageBase64 != null || user.content.isBlank())
            return@withContext Result.failure(IllegalArgumentException("Ruta gratuită acceptă momentan doar text."))
        if (user.content.length > 12000) return@withContext Result.failure(IllegalArgumentException("Mesajul depășește limita cloud de 12000 caractere"))
        val diagnostics = mutableListOf<String>()
        var attempts = 0
        for (provider in providers.sortedBy { p -> latency.filterKeys { it.startsWith(p.name + "/") }.values.minOrNull() ?: 15_000L }) {
            if (!enabled) break
            if ((cooldown[provider.name] ?: 0L) > android.os.SystemClock.elapsedRealtime()) continue
            val routes = try { discover(provider) } catch (e: CancellationException) { throw e } catch (_: Exception) { diagnostics.add("${provider.name}: catalog inaccesibil"); emptyList() }
            if (routes.isEmpty()) { diagnostics.add("${provider.name}: fără modele gratuite disponibile"); continue }
            var providerAttempts = 0
            for (route in routes.sortedBy { latency[routeKey(it)] ?: 15_000L }) {
            if (attempts >= 6 || providerAttempts >= 3) break
            if ((failures[routeKey(route)] ?: 0L) > android.os.SystemClock.elapsedRealtime()) continue
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!enabled) break
            if ((cooldown[route.name] ?: 0L) > android.os.SystemClock.elapsedRealtime()) continue
            try {
                attempts++
                providerAttempts++
                val started = android.os.SystemClock.elapsedRealtime()
                val body = buildJsonObject {
                    put("model", route.model)
                    put("max_tokens", 1024)
                    putJsonArray("messages") {
                        addJsonObject { put("role", "system"); put("content", "Ești AriSoft. Răspunde în limba utilizatorului.") }
                        val history = messages.take(messages.indexOfLast { it === user } + 1)
                            .filter { it.role != MessageRole.SYSTEM && !it.isThinking && it.imageBase64 == null && it.content.isNotBlank() }
                            .takeLast(12)
                        var remaining = 12000
                        val bounded = history.asReversed().mapNotNull { msg ->
                            if (remaining <= 0) null else {
                                if (msg.content.length > remaining) null else {
                                    remaining -= msg.content.length
                                    msg.role to msg.content
                                }
                            }
                        }.asReversed()
                        bounded.forEach { (role, content) ->
                            addJsonObject { put("role", if (role == MessageRole.USER) "user" else "assistant"); put("content", content) }
                        }
                    }
                }
                val request = Request.Builder().url(route.url)
                    .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                run {
                    val (code, payload) = execute(request, 2L * 1024 * 1024)
                    if (code == 429) {
                        val seconds = payload.first?.toLongOrNull()?.coerceIn(1, 86400) ?: 3600L
                        cooldown[route.name] = android.os.SystemClock.elapsedRealtime() + seconds * 1000
                    } else if (code == 402 || code == 401 || code == 403) {
                        catalogs.remove(route.name)
                        cooldown[route.name] = android.os.SystemClock.elapsedRealtime() + 300000L
                    } else if (code in 200..299) {
                        val root = json.parseToJsonElement(payload.second).jsonObject
                        val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                        val actual = root["model"]?.jsonPrimitive?.contentOrNull ?: "model neraportat"
                        if (!enabled) return@withContext Result.failure(IllegalStateException("Cloud dezactivat"))
                        if (!text.isNullOrBlank()) {
                            val measured = android.os.SystemClock.elapsedRealtime() - started
                            latency[routeKey(route)] = latency[routeKey(route)]?.let { (it * 3 + measured) / 4 } ?: measured
                            return@withContext Result.success("[${route.name} / $actual]\n$text")
                        }
                    }
                    diagnostics.add("${route.name}: HTTP $code / răspuns inutilizabil")
                    failures[routeKey(route)] = android.os.SystemClock.elapsedRealtime() + 60_000L
                    if (code >= 500) cooldown[route.name] = android.os.SystemClock.elapsedRealtime() + 30_000L
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { cooldown[route.name] = android.os.SystemClock.elapsedRealtime() + 30_000L }
        }
        }
        Result.failure(IllegalStateException("Serviciile AI gratuite sunt indisponibile momentan. ${diagnostics.distinct().joinToString("; ")}"))
    } }
}
