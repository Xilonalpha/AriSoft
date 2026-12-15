package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test

class PcmFrameAssemblerTest {
    @Test fun fragmentedReadsPreserveSamples() {
        val assembler = PcmFrameAssembler()
        val source = ShortArray(1024) { it.toShort() }
        val frames = mutableListOf<ShortArray>()
        assembler.accept(source.copyOfRange(0, 123), 123) { frames.add(it) }
        assertTrue(frames.isEmpty())
        assembler.accept(source.copyOfRange(123, 1024), 901) { frames.add(it) }
        assertEquals(2, frames.size)
        assertArrayEquals(source.copyOfRange(0, 512), frames[0])
        assertArrayEquals(source.copyOfRange(512, 1024), frames[1])
    }

    @Test fun resetDiscardsPartialFrame() {
        val assembler = PcmFrameAssembler()
        assembler.accept(ShortArray(511) { 1 }, 511) { fail("Unexpected frame") }
        assembler.reset()
        assembler.accept(ShortArray(512), 512) { assertArrayEquals(ShortArray(512), it) }
    }

    @Test fun ignoresUnusedBufferTail() {
        val assembler = PcmFrameAssembler()
        assembler.accept(ShortArray(512), 0) { fail("Unexpected frame") }
        assembler.accept(ShortArray(512), 511) { fail("Unexpected frame") }
        var frames = 0
        assembler.accept(shortArrayOf(7), 1) {
            assertEquals(7, it.last().toInt())
            frames++
        }
        assertEquals(1, frames)
    }
}
