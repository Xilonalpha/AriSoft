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
            val q = vector("query: " + query)
            val scored = memories.map { memory ->
                coroutineContext.ensureActive()
                val p = vector("passage: " + memory.key + ": " + memory.value)
                memory to SemanticMemoryEngine.cosine(q, p)
            }
            scored.sortedByDescending { it.second }.map { it.first }
        }
}
