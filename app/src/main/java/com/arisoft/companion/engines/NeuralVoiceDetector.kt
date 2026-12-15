package com.arisoft.companion.engines

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OnnxTensor
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Adapter for Silero VAD v5 ONNX signature: input, state, sr -> output, stateN. */
internal class NeuralVoiceDetector(modelPath: String) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { env.createSession(modelPath, it) }
    private var state = FloatArray(256)
    private var context = FloatArray(64)

    @Synchronized
    fun probability(frame: ShortArray): Float {
        require(frame.size == 512) { "Expected 512 PCM samples at 16 kHz" }
        val input = context + FloatArray(frame.size) { frame[it] / 32768f }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 576)).use { audio ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(state), longArrayOf(2, 1, 128)).use { hidden ->
                OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(16000)), longArrayOf()).use { rate ->
                    session.run(mapOf("input" to audio, "state" to hidden, "sr" to rate)).use { result ->
                        val output = result.get("output").orElseThrow().value as Array<*>
                        val probability = (output[0] as FloatArray)[0]
                        val next = result.get("stateN").orElseThrow().value as Array<*>
                        val nextState = next.flatMap { layer ->
                            (layer as Array<*>).flatMap { row -> (row as FloatArray).toList() }
                        }.toFloatArray()
                        check(probability.isFinite() && probability in 0f..1f)
                        check(nextState.size == 256 && nextState.all { it.isFinite() })
                        state = nextState
                        context = input.copyOfRange(input.size - 64, input.size)
                        return probability
                    }
                }
            }
        }
    }

    @Synchronized
    fun reset() {
        state.fill(0f)
        context.fill(0f)
    }

    @Synchronized
    override fun close() { session.close() }
}
