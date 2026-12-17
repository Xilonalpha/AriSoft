package com.arisoft.companion.engines

/** Connect callbacks from one NeuralCaptureSession to a fresh ASR per utterance. */
internal class NeuralRecognitionBridge(
    private val factory: () -> StreamingPcmRecognizer,
    private val onTranscript: (String) -> Unit,
    private val languageTag: String = java.util.Locale.getDefault().toLanguageTag(),
    private val onUtteranceFinished: () -> Unit = {}
) : AutoCloseable {
    private var active: PcmRecognitionSession? = null
    private var prepared: StreamingPcmRecognizer? = null

    fun prepare() {
        check(prepared == null && active == null)
        val recognizer = factory()
        try {
            if (recognizer is SherpaPcmRecognizer) recognizer.prepare(languageTag)
            prepared = recognizer
        } catch (e: Throwable) { recognizer.close(); throw e }
    }
    private var samplesSeen = 0
    private val maxSamples = 16000 * 30

    fun onPreRoll(samples: ShortArray) {
        active?.close()
        val recognizer = prepared ?: factory()
        prepared = null
        val session = PcmRecognitionSession(recognizer)
        active = session
        samplesSeen = samples.size
        try {
            session.start(samples, languageTag)
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    fun onLiveFrame(frame: ShortArray) {
        val session = active ?: return
        session.acceptLiveFrame(frame)
        samplesSeen += frame.size
        if (samplesSeen >= maxSamples) onSpeechEvent(SpeechActivityGate.Event.END)
    }

    fun onSpeechEvent(event: SpeechActivityGate.Event) {
        if (event != SpeechActivityGate.Event.END) return
        val session = active ?: return
        active = null
        val transcript = session.use { it.finish() }
        try { if (transcript.isNotBlank()) onTranscript(transcript) } finally { onUtteranceFinished() }
    }

    override fun close() {
        val session = active
        active = null
        try { session?.close() } finally {
            val idle = prepared
            prepared = null
            idle?.close()
        }
    }
}
