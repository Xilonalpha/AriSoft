package com.arisoft.companion
import org.junit.Assert.*
import org.junit.Test

class AgentDecisionParserTest {
    @Test fun parsesMultilinePayload() {
        val result = AgentDecisionParser.parse("THOUGHT: save\nACTION: FILE_WRITE\nACTION_INPUT: a.txt | one\ntwo")
        assertEquals("FILE_WRITE", result?.action)
        assertEquals("a.txt | one\ntwo", result?.input)
    }
    @Test fun rejectsMissingHeader() {
        assertNull(AgentDecisionParser.parse("ACTION: OPEN_APP\nACTION_INPUT: test"))
    }
    @Test fun rejectsMultipleActionsOnHeader() {
        assertNull(AgentDecisionParser.parse("THOUGHT: test\nACTION: OPEN_APP; FILE_WRITE\nACTION_INPUT: test"))
    }
    @Test fun acceptsEmptyObservationInput() {
        assertEquals("", AgentDecisionParser.parse("THOUGHT: inspect\nACTION: UI_OBSERVE\nACTION_INPUT:")?.input)
    }
}
