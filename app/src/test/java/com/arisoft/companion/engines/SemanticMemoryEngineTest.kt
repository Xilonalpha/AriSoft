package com.arisoft.companion.engines

import org.junit.Assert.assertEquals
import org.junit.Test

class SemanticMemoryEngineTest {
    @Test fun identical() {
        assertEquals(1.0, SemanticMemoryEngine.cosine(floatArrayOf(1f, 2f), floatArrayOf(1f, 2f)), 1e-12)
    }
    @Test fun orthogonal() {
        assertEquals(0.0, SemanticMemoryEngine.cosine(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 1e-12)
    }
    @Test fun opposite() {
        assertEquals(-1.0, SemanticMemoryEngine.cosine(floatArrayOf(1f, 2f), floatArrayOf(-1f, -2f)), 1e-12)
    }
    @Test fun scaleInvariant() {
        assertEquals(1.0, SemanticMemoryEngine.cosine(floatArrayOf(1f, 2f), floatArrayOf(10f, 20f)), 1e-12)
    }
    @Test(expected = IllegalArgumentException::class)
    fun zeroRejected() {
        SemanticMemoryEngine.cosine(floatArrayOf(0f), floatArrayOf(1f))
    }
    @Test(expected = IllegalArgumentException::class)
    fun dimensionMismatchRejected() {
        SemanticMemoryEngine.cosine(floatArrayOf(1f), floatArrayOf(1f, 2f))
    }
    @Test(expected = IllegalArgumentException::class)
    fun nanRejected() {
        SemanticMemoryEngine.cosine(floatArrayOf(Float.NaN), floatArrayOf(1f))
    }
    @Test(expected = IllegalArgumentException::class)
    fun infinityRejected() {
        SemanticMemoryEngine.cosine(floatArrayOf(Float.POSITIVE_INFINITY), floatArrayOf(1f))
    }
    @Test(expected = IllegalArgumentException::class)
    fun emptyRejected() {
        SemanticMemoryEngine.cosine(floatArrayOf(), floatArrayOf())
    }
}
