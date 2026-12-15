package com.arisoft.companion.engines

/** Single-worker assembler for 16 kHz mono PCM, preserving partial reads. */
internal class PcmFrameAssembler {
    private val pending = ShortArray(512)
    private var used = 0

    fun accept(samples: ShortArray, count: Int, onFrame: (ShortArray) -> Unit) {
        require(count in 0..samples.size)
        var offset = 0
        while (offset < count) {
            val n = minOf(count - offset, pending.size - used)
            samples.copyInto(pending, used, offset, offset + n)
            used += n
            offset += n
            if (used == pending.size) {
                val frame = pending.copyOf()
                used = 0
                onFrame(frame)
            }
        }
    }

    fun reset() {
        used = 0
        pending.fill(0)
    }
}
