package com.arisoft.companion.engines

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.LongBuffer
import kotlin.math.sqrt

/** Requires token IDs from the exact tokenizer belonging to the supplied model. */
class SemanticMemoryEngine(model: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use {
        require(model.isFile)
        env.createSession(model.absolutePath, it)
    }
    private var closed = false

    @Synchronized
    fun embed(ids: LongArray, mask: LongArray): FloatArray {
        check(!closed)
        require(ids.isNotEmpty() && ids.size == mask.size)
        require(mask.all { it == 0L || it == 1L } && mask.any { it == 1L })
        val shape = longArrayOf(1, ids.size.toLong())
        val inputs = linkedMapOf<String, OnnxTensor>()
        try {
            for (name in session.inputNames) {
                val data = when (name) {
                    "input_ids" -> ids
                    "attention_mask" -> mask
                    "token_type_ids" -> LongArray(ids.size)
                    else -> error("Unsupported model input: $name")
                }
                inputs[name] = OnnxTensor.createTensor(env, LongBuffer.wrap(data), shape)
            }
            require("input_ids" in inputs && "attention_mask" in inputs)
            session.run(inputs).use { result ->
                val output = result.get("last_hidden_state").orElseThrow { IllegalStateException("Missing last_hidden_state") }
                val batch = output.value as? Array<*> ?: error("Invalid output batch")
                require(batch.size == 1)
                val rows = batch[0] as? Array<*> ?: error("Invalid token output")
                require(rows.size == ids.size)
                val first = rows.first() as? FloatArray ?: error("Expected float32 output")
                require(first.isNotEmpty())
                val pooled = DoubleArray(first.size)
                for (i in rows.indices) {
                    val row = rows[i] as? FloatArray ?: error("Invalid token vector")
                    require(row.size == pooled.size && row.all { it.isFinite() })
                    if (mask[i] == 1L) for (j in row.indices) pooled[j] += row[j].toDouble()
                }
                val norm = sqrt(pooled.sumOf { it * it })
                require(norm.isFinite() && norm > 0.0)
                return FloatArray(pooled.size) { (pooled[it] / norm).toFloat() }
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    @Synchronized
    override fun close() {
        if (!closed) {
            closed = true
            session.close()
        }
    }

    companion object {
        fun cosine(a: FloatArray, b: FloatArray): Double {
            require(a.isNotEmpty() && a.size == b.size)
            require(a.all { it.isFinite() } && b.all { it.isFinite() })
            var dot = 0.0
            var aa = 0.0
            var bb = 0.0
            for (i in a.indices) {
                val x = a[i].toDouble()
                val y = b[i].toDouble()
                dot += x * y
                aa += x * x
                bb += y * y
            }
            require(aa > 0 && bb > 0)
            return (dot / sqrt(aa * bb)).coerceIn(-1.0, 1.0)
        }
    }
}
