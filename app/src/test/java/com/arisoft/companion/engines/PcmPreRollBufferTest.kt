package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test

class PcmPreRollBufferTest {
    @Test fun chronologicalWraparound() {
        val buffer = PcmPreRollBuffer(4)
        buffer.append(shortArrayOf(1, 2, 3))
        buffer.append(shortArrayOf(4, 5))
        assertArrayEquals(shortArrayOf(2, 3, 4, 5), buffer.snapshot())
    }

    @Test fun oversizedWriteRetainsNewestSamples() {
        val buffer = PcmPreRollBuffer(3)
        buffer.append(shortArrayOf(9))
        buffer.append(shortArrayOf(1, 2, 3, 4, 5))
        assertArrayEquals(shortArrayOf(3, 4, 5), buffer.snapshot())
    }

    @Test fun partialWriteAndIndependentSnapshot() {
        val buffer = PcmPreRollBuffer(4)
        buffer.append(shortArrayOf(1, 2, 99), 2)
        val snapshot = buffer.snapshot()
        buffer.append(shortArrayOf(3))
        assertArrayEquals(shortArrayOf(1, 2), snapshot)
        snapshot[0] = 88
        assertArrayEquals(shortArrayOf(1, 2, 3), buffer.snapshot())
        buffer.clear()
        assertEquals(0, buffer.snapshot().size)
        buffer.append(shortArrayOf(7))
        assertArrayEquals(shortArrayOf(7), buffer.snapshot())
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCountRejected() {
        PcmPreRollBuffer(4).append(shortArrayOf(1), 2)
    }
}
