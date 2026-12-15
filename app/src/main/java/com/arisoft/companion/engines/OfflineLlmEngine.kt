package com.arisoft.companion.engines

import android.content.Context
import com.arisoft.companion.MemoryEntry
import com.arisoft.companion.Message
import com.arisoft.companion.MessageRole
import com.tensai.llamakt.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.*

// Native GGUF runtime; deterministic calculator is not AI.
data class LocalModelInfo(
    val id: String,
    val displayName: String,
    val sizeGb: String,
    val description: String,
    val supportsImage: Boolean = false,
    val supportsVideo: Boolean = false,
    val supportsVision: Boolean = false,
    val supportsGameBot: Boolean = false,
    val capabilitiesBadge: String = "GGUF local"
)

class OfflineLlmEngine(private val context: Context) {

    companion object {
        val AVAILABLE_MODELS = listOf(
            LocalModelInfo("SmolLM2-360M-Instruct-Q4_K_M-GGUF", "SmolLM2 360M", "Neinstalat", "Model text GGUF"),
            LocalModelInfo("Qwen2.5-1.5B-Instruct-Q4_K_M-GGUF", "Qwen2.5 1.5B", "Neinstalat", "Model text GGUF")
        )

        fun evaluateExpression(expr: String): Double? {
            val s = expr.replace(" ", "")
            if (s.isEmpty() || s.length > 256) return null

            val parser = object {
                var pos = -1
                var ch = 0

                fun nextChar() {
                    pos++
                    ch = if (pos < s.length) s[pos].code else -1
                }

                fun eat(charToEat: Int): Boolean {
                    while (ch == ' '.code) nextChar()
                    if (ch == charToEat) {
                        nextChar()
                        return true
                    }
                    return false
                }

                fun parseExpression(): Double {
                    var x = parseTerm()
                    while (true) {
                        when {
                            eat('+'.code) -> x += parseTerm()
                            eat('-'.code) -> x -= parseTerm()
                            else -> return x
                        }
                    }
                }

                fun parseTerm(): Double {
                    var x = parseFactor()
                    while (true) {
                        when {
                            eat('*'.code) -> x *= parseFactor()
                            eat('/'.code) -> {
                                val d = parseFactor()
                                if (d == 0.0) return Double.NaN
                                x /= d
                            }
                            eat('%'.code) -> {
                                val d = parseFactor()
                                if (d == 0.0) return Double.NaN
                                x %= d
                            }
                            else -> return x
                        }
                    }
                }

                fun parseFactor(): Double {
                    if (eat('+'.code)) return parseFactor()
                    if (eat('-'.code)) return -parseFactor()
                    var x: Double
                    val startPos = pos
                    if (eat('('.code)) {
                        x = parseExpression()
                        if (!eat(')'.code)) return Double.NaN
                    } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                        while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                        x = s.substring(startPos, pos).toDoubleOrNull() ?: return Double.NaN
                    } else if (ch in 'a'.code..'z'.code) {
                        while (ch in 'a'.code..'z'.code) nextChar()
                        val func = s.substring(startPos, pos)
                        x = parseFactor()
                        x = when (func) {
                            "sqrt" -> sqrt(x)
                            "sin" -> sin(Math.toRadians(x))
                            "cos" -> cos(Math.toRadians(x))
                            "ln" -> ln(x)
                            "log" -> log10(x)
                            else -> return Double.NaN
                        }
                    } else {
                        return Double.NaN
                    }
                    if (eat('^'.code)) x = x.pow(parseFactor())
                    return x
                }
            }

            return try {
                parser.nextChar()
                val res = parser.parseExpression()
                if (parser.pos < s.length || !res.isFinite()) null else res
            } catch (_: Exception) {
                null
            }
        }

    }

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()
    private val _currentModel = MutableStateFlow(AVAILABLE_MODELS.first().id)
    val currentModel: StateFlow<String> = _currentModel.asStateFlow()
    private val _loadProgress = MutableStateFlow("Model local neîncărcat")
    val loadProgress: StateFlow<String> = _loadProgress.asStateFlow()
    private val _tokensPerSecond = MutableStateFlow(0f)
    val tokensPerSecond: StateFlow<Float> = _tokensPerSecond.asStateFlow()
    private val lock = Mutex()
    private var engine: LlamaEngine? = null
    @Volatile private var loadedId: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var closed = false
    fun selectModel(modelId: String) {
        if (closed || AVAILABLE_MODELS.none { it.id == modelId }) return
        _currentModel.value = modelId
        _isLoaded.value = loadedId == modelId
    }
    suspend fun initModel(modelId: String = _currentModel.value) = withContext(Dispatchers.IO) {
        lock.withLock {
            selectModel(modelId)
            try { load(modelId, true) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _loadProgress.value = e.message ?: "Încărcare eșuată"; _isLoaded.value = false }
            catch (e: LinkageError) { _loadProgress.value = "Runtime JNI indisponibil"; _isLoaded.value = false }
        }
    }
    private suspend fun load(id: String, download: Boolean) {
        check(!closed)
        if (loadedId == id && engine != null) {
            _isLoaded.value = _currentModel.value == id
            return
        }
        _isLoaded.value = false
        val previous = engine; engine = null; loadedId = null; previous?.free()
        val file = GgufInstaller(context).obtain(id, download) { _loadProgress.value = it }
        _loadProgress.value = "Încărcare GGUF în memorie"
        val next = LlamaEngine()
        try {
            val backends = next.availableBackends()
            val gpu = backends.any { it.type == "gpu" || it.type == "igpu" }
            val layers = if (gpu) LlamaEngine.readMetadata(file.absolutePath)?.blockCount?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0 else 0
            try {
                next.load(path = file.absolutePath, nGpuLayers = layers, nCtx = 2048, nThreads = 0)
            } catch (e: IllegalStateException) {
                if (layers == 0) throw e
                next.free()
                currentCoroutineContext().ensureActive()
                _loadProgress.value = "Încărcare GPU eșuată; încerc CPU"
                next.load(path = file.absolutePath, nGpuLayers = 0, nCtx = 2048, nThreads = 0)
            }
        }
        catch (e: Throwable) { runCatching { next.free() }; throw e }
        if (closed) { next.free(); error("Runtime închis") }
        engine = next; loadedId = id
        _isLoaded.value = _currentModel.value == id
        _loadProgress.value = "Model GGUF încărcat — backend raportat: ${next.activeBackend()}"
    }
    suspend fun generateOffline(
        prompt: String,
        systemPrompt: String = "Ești AriSoft.",
        conversationHistory: List<Message> = emptyList(),
        memories: List<MemoryEntry> = emptyList(),
        deviceTelemetry: String = "",
        webContext: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                _tokensPerSecond.value = 0f
                require(prompt.isNotBlank()) { "Prompt gol" }
                load(_currentModel.value, false)
                val runtime = checkNotNull(engine)
                val messages = mutableListOf(ChatMessage("system", systemPrompt.take(1000)))
                val history = conversationHistory.filter { it.role != MessageRole.SYSTEM && !it.isThinking }.takeLast(6)
                val prior = if (history.lastOrNull()?.let { it.role == MessageRole.USER && it.content == prompt } == true) history.dropLast(1) else history
                prior.forEach { messages.add(ChatMessage(if (it.role == MessageRole.USER) "user" else "assistant", it.content.take(600))) }
                messages.add(ChatMessage("user", prompt))
                val out = StringBuilder()
                val formatted = runtime.formatChat(messages)
                val promptTokens = runtime.tokenize(formatted).size
                require(promptTokens < 2048) { "Conversația depășește contextul modelului (2048 tokeni)" }
                runtime.chat(messages, SamplingParams(nPredict = 2048 - promptTokens)).collect {
                    currentCoroutineContext().ensureActive()
                    check(!closed) { "Runtime închis" }
                    out.append(it)
                }
                check(!closed) { "Runtime închis" }
                check(out.isNotBlank()) { "Modelul nu a generat text" }
                _tokensPerSecond.value = runtime.lastPerf()?.evalTokPerSec?.toFloat() ?: 0f
                Result.success("[Local GGUF: ${loadedId}]\n${out.toString().trim()}")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
            catch (e: LinkageError) { Result.failure(e) }
        }
    }
    fun release() {
        closed = true
        _isLoaded.value = false
        _tokensPerSecond.value = 0f
        scope.launch { lock.withLock { engine?.free(); engine = null; loadedId = null }; scope.cancel() }
    }
}
