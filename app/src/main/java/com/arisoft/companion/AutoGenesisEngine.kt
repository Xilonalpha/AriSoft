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
        // Unverified conversation text must not become persistent facts or instructions.
        GenesisAnalysisResult(
            sessionSummary = "Sesiune analizată local: ${userMessages.size} mesaje utilizator. Extragerea automată a memoriei necesită validare.",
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
