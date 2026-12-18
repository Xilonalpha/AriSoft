package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test

class NeuralRecognitionBridgeTest {
    private class Fake(private val result: String = "") : StreamingPcmRecognizer {
        var starts = 0
        var closes = 0
        var finishes = 0
        var samples = 0
        override fun start(languageTag: String, sampleRateHz: Int) { starts++ }
        override fun acceptPcm(samples: ShortArray) { this.samples += samples.size }
        override fun finish(): String { finishes++; return result }
        override fun cancel() {}
        override fun close() { closes++ }
    }

    @Test fun preparedRecognizerIsConsumedOnce() {
        val fake = Fake("hello")
        var factories = 0
        val results = mutableListOf<String>()
        val bridge = NeuralRecognitionBridge({ factories++; fake }, { results.add(it) }, "en")
        bridge.prepare()
        bridge.onPreRoll(ShortArray(512))
        bridge.onLiveFrame(ShortArray(512))
        bridge.onSpeechEvent(SpeechActivityGate.Event.END)
        bridge.close()
        assertEquals(1, factories)
        assertEquals(1, fake.starts)
        assertEquals(1024, fake.samples)
        assertEquals(1, fake.closes)
        assertEquals(listOf("hello"), results)
    }

    @Test fun unusedPreparedRecognizerIsReleased() {
        val fake = Fake()
        val bridge = NeuralRecognitionBridge({ fake }, {})
        bridge.prepare()
        bridge.close()
        bridge.close()
        assertEquals(0, fake.starts)
        assertEquals(1, fake.closes)
    }

    @Test fun emptyUtteranceStillSignalsCompletion() {
        val fake = Fake()
        var completed = 0
        val bridge = NeuralRecognitionBridge({ fake }, { fail("Unexpected transcript") }, "en", { completed++ })
        bridge.onPreRoll(ShortArray(512))
        bridge.onSpeechEvent(SpeechActivityGate.Event.END)
        bridge.onSpeechEvent(SpeechActivityGate.Event.END)
        assertEquals(1, completed)
        assertEquals(1, fake.finishes)
        assertEquals(1, fake.closes)
    }

    @Test fun durationLimitFinalizesOnlyOnce() {
        val fake = Fake("command")
        var completed = 0
        val bridge = NeuralRecognitionBridge({ fake }, {}, "en", { completed++ })
        bridge.onPreRoll(ShortArray(16000))
        repeat(1000) { bridge.onLiveFrame(ShortArray(512)) }
        bridge.onSpeechEvent(SpeechActivityGate.Event.END)
        assertEquals(1, completed)
        assertEquals(1, fake.finishes)
        assertTrue(fake.samples in 480000..480511)
        bridge.close()
    }
}
