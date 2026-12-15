package com.arisoft.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GenesisAnalysisResult(
    val newMemories: List<MemoryEntry> = emptyList(),
    val updatedMemories: List<MemoryEntry> = emptyList(),
    val learnedInsights: List<String> = emptyList(),
    val systemPromptRefinement: String = "",
    val sessionSummary: String = "",
    val qualityScore: Float = -1f
)

class AutoGenesisEngine(
    private val mistral: MistralApiService
) {
    suspend fun analyzeSession(
        messages: List<Message>,
        existingMemories: List<MemoryEntry>,
        currentSystemPrompt: String
    ): GenesisAnalysisResult = withContext(Dispatchers.IO) {
        if (messages.isEmpty()) {
            return@withContext GenesisAnalysisResult()
        }

        val userMessages = messages.filter { it.role == MessageRole.USER && !it.isThinking }
        // Only explicit user-authorized key/value memories, never assistant guesses.
        val known = existingMemories.associateBy { it.key.trim().lowercase(java.util.Locale.ROOT) }.toMutableMap()
        val additions = linkedMapOf<String, MemoryEntry>()
        val updates = linkedMapOf<String, MemoryEntry>()
        val pattern = Regex("^(?:reține|retine|memorează|memoreaza)\\s*:\\s*([^=\\n]+?)\\s*=\\s*(.+)$", RegexOption.IGNORE_CASE)
        for (message in userMessages) {
            val match = pattern.matchEntire(message.content.trim()) ?: continue
            val key = match.groupValues[1].trim()
            val value = match.groupValues[2].trim()
            if (key.isBlank() || value.isBlank()) continue
            val normalized = key.lowercase(java.util.Locale.ROOT)
            val previous = known[normalized]
            if (previous?.value == value) continue
            val entry = previous?.copy(value = value, timestamp = message.timestamp)
                ?: MemoryEntry(key = key, value = value, category = MemoryCategory.CONTEXT, timestamp = message.timestamp)
            known[normalized] = entry
            if (previous == null || additions.containsKey(normalized)) additions[normalized] = entry
            else updates[normalized] = entry
        }
        GenesisAnalysisResult(
            newMemories = additions.values.toList(),
            updatedMemories = updates.values.toList(),
            sessionSummary = "Sesiune analizată local: ${userMessages.size} mesaje; ${additions.size} memorii noi și ${updates.size} actualizări explicite.",
            qualityScore = -1f
        )
    }

    suspend fun evolveSystemPrompt(
        currentPrompt: String,
        learnedInsights: List<String>,
        memories: List<MemoryEntry>,
        currentEvolutionCount: Int
    ): String = withContext(Dispatchers.IO) {
        // Preserve the configured prompt; conversation data is not trusted instructions.
        currentPrompt
    }
}
