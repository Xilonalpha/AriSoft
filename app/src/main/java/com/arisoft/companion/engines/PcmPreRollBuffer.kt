package com.arisoft.companion.engines

/** Worker-confined PCM history. Snapshot is chronological and independently owned. */
internal class PcmPreRollBuffer(capacitySamples: Int = 16000) {
    init { require(capacitySamples > 0) }
    private val data = ShortArray(capacitySamples)
    private var next = 0
    private var size = 0

    fun append(samples: ShortArray, count: Int = samples.size) {
        require(count in 0..samples.size)
        for (i in maxOf(0, count - data.size) until count) {
            data[next] = samples[i]
            next = (next + 1) % data.size
            if (size < data.size) size++
        }
    }

    fun snapshot(): ShortArray {
        val start = (next - size + data.size) % data.size
        return ShortArray(size) { data[(start + it) % data.size] }
    }

    fun clear() {
        data.fill(0)
        next = 0
        size = 0
    }
}
