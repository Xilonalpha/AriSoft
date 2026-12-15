package com.arisoft.companion.engines

import java.text.BreakIterator
import java.util.Locale

/** Consumes cumulative text snapshots from a single response. */
internal class StreamingSpeechBuffer(private val locale: Locale = Locale("ro", "RO")) {
    private var previous = ""
    private var consumed = 0

    @Synchronized
    fun accept(snapshot: String, finished: Boolean = false): List<String> {
        require(snapshot.startsWith(previous)) { "Streaming text is not append-only" }
        previous = snapshot
        val pending = snapshot.substring(consumed)
        if (pending.isBlank()) return emptyList()
        if (finished) {
            consumed = snapshot.length
            return listOf(pending.trim())
        }
        // Do not speak unfinished Markdown code fences.
        val fence = pending.indexOf("```")
        val safe = if (fence >= 0) pending.substring(0, fence) else pending
        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(safe)
        val result = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        var committed = 0
        while (end != BreakIterator.DONE) {
            val sentence = safe.substring(start, end).trim()
            // Wait for following input so punctuation at a chunk boundary is not premature.
            if (end == safe.length) break
            if (sentence.lastOrNull() !in listOf('.', '!', '?', '…')) break
            if (sentence.isNotBlank()) result.add(sentence)
            committed = end
            start = end
            end = iterator.next()
        }
        consumed += committed
        return result
    }
}
