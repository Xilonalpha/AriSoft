package com.arisoft.companion.engines

import android.content.Context
import android.os.Handler
import android.os.Looper

/** Main-thread controller. Caller must release ASR before arming. */
internal class BargeInController(
    private val context: Context,
    private val onInterrupted: () -> Unit,
    private val onFailure: (Exception) -> Unit,
    private val onTranscript: (String) -> Unit = {},
    private val onPartial: (String) -> Unit = {},
    private val onStreamingStarted: () -> Unit = {}
) {
    private val main = Handler(Looper.getMainLooper())
    private var capture: NeuralCaptureSession? = null
    private var interrupted = false
    private var streaming = false
    private var failure: Exception? = null
    private val completions = mutableListOf<() -> Unit>()

    fun arm(languageTag: String? = null): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (capture != null) return false
        interrupted = false
        failure = null
        completions.clear()
        var transcript = ""
        val root = java.io.File(context.filesDir, "streaming-asr")
        val bridge = languageTag?.takeIf { SherpaPcmRecognizer.modelFiles(root, it) != null }?.let { tag ->
            NeuralRecognitionBridge({ SherpaPcmRecognizer(root) { text -> main.post { onPartial(text) } } }, { text -> transcript = text }, tag, onUtteranceFinished = { main.post { capture?.close() } })
        }
        // Missing optional models must not disable the existing VAD interruption path.
        streaming = bridge != null
        val session = NeuralCaptureSession(
            context,
            onProbability = {},
            onFailure = { error -> main.post { failure = error } },
            onSpeechEvent = { event ->
                bridge?.onSpeechEvent(event)
                if (event == SpeechActivityGate.Event.END && bridge != null) main.post { capture?.close() }
                if (event == SpeechActivityGate.Event.START) main.post {
                    if (capture != null && completions.isEmpty() && !interrupted) {
                        interrupted = true
                        if (bridge == null) capture?.close() else onStreamingStarted()
                    }
                }
            },
            onPrepare = { bridge?.prepare() },
            onSpeechPreRoll = bridge?.let { it::onPreRoll },
            onLiveSpeechFrame = bridge?.let { it::onLiveFrame },
            requireEchoCancellation = true,
            onClosed = {
                try { bridge?.close() } finally { main.post {
                    capture = null
                    streaming = false
                    val done = completions.toList()
                    completions.clear()
                    val error = failure
                    when {
                        done.isNotEmpty() -> done.forEach { it() }
                        error != null -> {
                            onFailure(error)
                            // If speech already interrupted playback, recover via Android ASR.
                            if (interrupted) onInterrupted()
                        }
                        interrupted && transcript.isNotBlank() -> onTranscript(transcript)
                        interrupted -> onInterrupted()
                    }
                } }
            }
        )
        capture = session
        session.start()
        return true
    }

    val isStreamingInterruption: Boolean get() = capture != null && streaming && interrupted && completions.isEmpty()

    /** Completion runs only after native capture has released its microphone. */
    fun disarm(afterRelease: () -> Unit = {}) {
        check(Looper.myLooper() == Looper.getMainLooper())
        val session = capture
        if (session == null) {
            afterRelease()
            return
        }
        completions.add(afterRelease)
        session.close()
    }
}
