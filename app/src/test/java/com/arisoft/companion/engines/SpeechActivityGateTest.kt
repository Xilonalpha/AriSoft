package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test

class SpeechActivityGateTest {
    @Test fun onsetAndEnd() {
        val gate = SpeechActivityGate()
        repeat(2) { assertEquals(SpeechActivityGate.Event.NONE, gate.accept(.8f)) }
        assertEquals(SpeechActivityGate.Event.START, gate.accept(.8f))
        repeat(14) { assertEquals(SpeechActivityGate.Event.NONE, gate.accept(.1f)) }
        assertEquals(SpeechActivityGate.Event.END, gate.accept(.1f))
        assertFalse(gate.speaking)
    }
    @Test fun isolatedNoiseDoesNotTrigger() {
        val gate = SpeechActivityGate()
        repeat(100) {
            assertEquals(SpeechActivityGate.Event.NONE, gate.accept(.9f))
            assertEquals(SpeechActivityGate.Event.NONE, gate.accept(.1f))
        }
    }
    @Test fun resetClearsPendingOnset() {
        val gate = SpeechActivityGate()
        repeat(2) { gate.accept(.9f) }
        gate.reset()
        assertEquals(SpeechActivityGate.Event.NONE, gate.accept(.9f))
    }
}
