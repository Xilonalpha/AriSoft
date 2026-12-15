package com.arisoft.companion.engines

/** One probability per 32 ms PCM frame. Thresholds require device calibration. */
internal class SpeechActivityGate(
    private val startThreshold: Float = 0.65f,
    private val endThreshold: Float = 0.35f,
    private val startFrames: Int = 3,
    private val endFrames: Int = 15
) {
    enum class Event { NONE, START, END }
    init {
        require(endThreshold in 0f..1f && startThreshold in 0f..1f)
        require(endThreshold < startThreshold && startFrames > 0 && endFrames > 0)
    }
    var speaking = false
        private set
    private var consecutive = 0

    fun accept(probability: Float): Event {
        require(probability.isFinite() && probability in 0f..1f)
        val qualifies = if (speaking) probability <= endThreshold else probability >= startThreshold
        consecutive = if (qualifies) consecutive + 1 else 0
        if (consecutive < if (speaking) endFrames else startFrames) return Event.NONE
        consecutive = 0
        speaking = !speaking
        return if (speaking) Event.START else Event.END
    }

    fun reset() {
        speaking = false
        consecutive = 0
    }
}
