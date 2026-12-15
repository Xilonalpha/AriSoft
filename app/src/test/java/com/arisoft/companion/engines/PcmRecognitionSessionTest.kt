package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test

class PcmRecognitionSessionTest {
    private class Fake : StreamingPcmRecognizer {
        val events = mutableListOf<String>()
        override fun start(languageTag: String, sampleRateHz: Int) { events.add("$languageTag:$sampleRateHz") }
        override fun acceptPcm(samples: ShortArray) { events.add("pcm:${samples.size}:${samples.first()}") }
        override fun finish(): String { events.add("finish"); return "test" }
        override fun cancel() { events.add("cancel") }
        override fun close() { events.add("close") }
    }

    @Test fun preRollBeforeLiveAndFinish() {
        val fake = Fake()
        PcmRecognitionSession(fake).use {
            it.start(shortArrayOf(7, 8), "it-IT")
            it.acceptLiveFrame(ShortArray(512) { 9 })
            assertEquals("test", it.finish())
        }
        assertEquals(listOf("it-IT:16000", "pcm:2:7", "pcm:512:9", "finish", "close"), fake.events)
    }

    @Test fun activeCloseCancelsOnlyOnce() {
        val fake = Fake()
        val session = PcmRecognitionSession(fake)
        session.start(shortArrayOf())
        session.close()
        session.close()
        assertEquals(listOf("${java.util.Locale.getDefault().toLanguageTag()}:16000", "cancel", "close"), fake.events)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsLiveBeforeStart() {
        PcmRecognitionSession(Fake()).use { it.acceptLiveFrame(ShortArray(512)) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMalformedFrame() {
        PcmRecognitionSession(Fake()).use {
            it.start(shortArrayOf())
            it.acceptLiveFrame(ShortArray(511))
        }
    }
}
