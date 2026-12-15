package com.arisoft.companion.engines

import android.content.Context
import android.os.Handler
import android.os.Looper

/** Main-thread controller. Caller must release ASR before arming. */
internal class BargeInController(
    private val context: Context,
    private val onInterrupted: () -> Unit,
    private val onFailure: (Exception) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var capture: NeuralCaptureSession? = null
    private var interrupted = false
    private var failure: Exception? = null
    private var completion: (() -> Unit)? = null

    fun arm(): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (capture != null) return false
        interrupted = false
        failure = null
        completion = null
        val session = NeuralCaptureSession(
            context,
            onProbability = {},
            onFailure = { error -> main.post { failure = error } },
            onSpeechEvent = { event ->
                if (event == SpeechActivityGate.Event.START) main.post {
                    if (capture != null && completion == null && !interrupted) {
                        interrupted = true
                        capture?.close()
                    }
                }
            },
            requireEchoCancellation = true,
            onClosed = {
                main.post {
                    capture = null
                    val done = completion
                    completion = null
                    val error = failure
                    when {
                        done != null -> done()
                        error != null -> onFailure(error)
                        interrupted -> onInterrupted()
                    }
                }
            }
        )
        capture = session
        session.start()
        return true
    }

    /** Completion runs only after native capture has released its microphone. */
    fun disarm(afterRelease: () -> Unit = {}) {
        check(Looper.myLooper() == Looper.getMainLooper())
        val session = capture
        if (session == null) {
            afterRelease()
            return
        }
        completion = afterRelease
        session.close()
    }
}
