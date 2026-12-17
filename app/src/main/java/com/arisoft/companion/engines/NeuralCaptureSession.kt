package com.arisoft.companion.engines

import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Single-use session; callbacks execute on the worker, not the UI thread. */
internal class NeuralCaptureSession(
    context: Context,
    private val onProbability: (Float) -> Unit,
    private val onFailure: (Exception) -> Unit,
    private val onSpeechEvent: (SpeechActivityGate.Event) -> Unit = {},
    private val requireEchoCancellation: Boolean = false,
    private val onClosed: () -> Unit = {},
    private val onSpeechPreRoll: ((ShortArray) -> Unit)? = null,
    private val onLiveSpeechFrame: ((ShortArray) -> Unit)? = null,
    private val onPrepare: () -> Unit = {}
) : AutoCloseable {
    private val app = context.applicationContext
    private val running = AtomicBoolean(false)
    private var started = false
    private var closed = false

    @Synchronized
    fun start() {
        check(!started && !closed)
        started = true
        running.set(true)
        Thread({
            try {
                if (running.get()) onPrepare()
                if (!running.get()) return@Thread
                val model = File.createTempFile("silero-", ".onnx", app.cacheDir)
                try {
                    app.assets.open("models/silero_vad.onnx").use { input ->
                        model.outputStream().use { input.copyTo(it) }
                    }
                    NeuralVoiceDetector(model.absolutePath).use { detector ->
                        EchoCancelledCapture().use { capture ->
                            if (running.get()) {
                                capture.start()
                                check(!requireEchoCancellation || capture.echoEnabled) {
                                    "Acoustic echo cancellation unavailable"
                                }
                                val assembler = PcmFrameAssembler()
                                val gate = SpeechActivityGate()
                                val preRoll = onSpeechPreRoll?.let { PcmPreRollBuffer() }
                                var speechActive = false
                                val buffer = ShortArray(1024)
                                while (running.get()) {
                                    val count = capture.readFrame(buffer)
                                    if (count == 0) Thread.sleep(5)
                                    else assembler.accept(buffer, count) { frame ->
                                        if (running.get()) {
                                            preRoll?.append(frame)
                                            val p = detector.probability(frame)
                                            if (running.get()) {
                                                onProbability(p)
                                                val event = gate.accept(p)
                                                if (running.get() && speechActive) onLiveSpeechFrame?.invoke(frame.copyOf())
                                                if (running.get() && event != SpeechActivityGate.Event.NONE) {
                                                    if (event == SpeechActivityGate.Event.START) {
                                                        speechActive = true
                                                        preRoll?.let { onSpeechPreRoll?.invoke(it.snapshot()) }
                                                    }
                                                    if (event == SpeechActivityGate.Event.END) speechActive = false
                                                    onSpeechEvent(event)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    model.delete()
                }
            } catch (e: Exception) {
                if (running.get()) onFailure(e)
            } catch (e: LinkageError) {
                if (running.get()) onFailure(IllegalStateException("Native voice runtime unavailable", e))
            } finally {
                running.set(false)
                onClosed()
            }
        }, "AriSoft-NeuralCapture").start()
    }

    @Synchronized
    override fun close() {
        closed = true
        running.set(false)
    }
}
