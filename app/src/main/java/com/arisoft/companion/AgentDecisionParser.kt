package com.arisoft.companion

internal data class AgentDecision(val summary: String, val action: String, val input: String)

internal object AgentDecisionParser {
    private val format = Regex("""\A\s*THOUGHT:[ \t]*([^\r\n]*)\r?\nACTION:[ \t]*([A-Z_]+)[ \t]*\r?\nACTION_INPUT:[ \t]*([\s\S]*)\z""")
    fun parse(raw: String): AgentDecision? {
        val match = format.matchEntire(raw) ?: return null
        return AgentDecision(match.groupValues[1].trim().take(500), match.groupValues[2], match.groupValues[3].trim())
    }
}
