package com.arisoft.companion.engines

import com.arisoft.companion.MemoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Implementations must use the tokenizer shipped with the exact E5 checkpoint. */
fun interface E5Tokenizer {
    fun encode(text: String): LongArray
}

class E5MemoryRetriever(
    private val engine: SemanticMemoryEngine,
    private val tokenizer: E5Tokenizer
) {
    private data class CachedVector(val text: String, val vector: FloatArray)
    private val cache = mutableMapOf<String, CachedVector>()
    private val mutex = kotlinx.coroutines.sync.Mutex()

    private fun vector(text: String): FloatArray {
        val ids = tokenizer.encode(text)
        require(ids.size in 2..512 && ids.first() == 0L && ids.last() == 2L) {
            "Expected XLM-R token IDs including BOS/EOS, within model context"
        }
        require(ids.all { it in 0L..250001L && it != 1L })
        return engine.embed(ids, LongArray(ids.size) { 1L }).also {
            require(it.size == 384) { "Unexpected E5-small embedding dimension" }
        }
    }

    suspend fun rank(query: String, memories: List<MemoryEntry>): List<MemoryEntry> =
        withContext(Dispatchers.IO) {
            require(query.isNotBlank())
            mutex.lock()
            try {
                val activeIds = memories.map { it.id }.toSet()
                cache.keys.retainAll(activeIds)
                if (memories.isEmpty()) return@withContext emptyList()
                val q = vector("query: " + query)
                val scored = memories.map { memory ->
                    coroutineContext.ensureActive()
                    val text = "passage: " + memory.key + ": " + memory.value
                    val p = cache[memory.id]?.takeIf { it.text == text }?.vector
                        ?: vector(text).also { cache[memory.id] = CachedVector(text, it) }
                    memory to SemanticMemoryEngine.cosine(q, p)
                }
                scored.sortedByDescending { it.second }.map { it.first }
            } finally {
                mutex.unlock()
            }
        }
}
