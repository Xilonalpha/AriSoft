package com.arisoft.companion.engines

/** Single worker owns a session. Implementations must consume or copy PCM before returning. */
internal interface StreamingPcmRecognizer : AutoCloseable {
    fun start(languageTag: String, sampleRateHz: Int)
    fun acceptPcm(samples: ShortArray)
    fun finish(): String
    fun cancel()
}

/** Serializes pre-roll and subsequent live frames without duplicating onset audio. */
internal class PcmRecognitionSession(
    private val recognizer: StreamingPcmRecognizer
) : AutoCloseable {
    private enum class State { NEW, ACTIVE, FINISHED, CLOSED }
    private var state = State.NEW

    fun start(preRoll: ShortArray, languageTag: String = java.util.Locale.getDefault().toLanguageTag()) {
        check(state == State.NEW)
        require(languageTag.isNotBlank())
        state = State.ACTIVE
        recognizer.start(languageTag, 16000)
        if (preRoll.isNotEmpty()) recognizer.acceptPcm(preRoll)
    }

    fun acceptLiveFrame(frame: ShortArray) {
        check(state == State.ACTIVE)
        require(frame.size == 512)
        recognizer.acceptPcm(frame)
    }

    fun finish(): String {
        check(state == State.ACTIVE)
        val result = recognizer.finish()
        state = State.FINISHED
        return result
    }

    override fun close() {
        if (state == State.CLOSED) return
        val active = state == State.ACTIVE
        state = State.CLOSED
        try {
            if (active) recognizer.cancel()
        } finally {
            recognizer.close()
        }
    }
}
