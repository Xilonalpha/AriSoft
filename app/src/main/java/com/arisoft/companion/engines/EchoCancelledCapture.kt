package com.arisoft.companion.engines

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor

/** Dedicated PCM capture. Caller owns permission, worker thread and lifecycle. */
internal class EchoCancelledCapture : AutoCloseable {
    private var recorder: AudioRecord? = null
    private var echo: AcousticEchoCanceler? = null
    private var noise: NoiseSuppressor? = null
    val sampleRate = 16000
    val echoEnabled: Boolean get() = echo?.enabled == true

    @SuppressLint("MissingPermission")
    @Synchronized
    fun start() {
        check(recorder == null)
        val minimum = AudioRecord.getMinBufferSize(sampleRate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minimum > 0) { "PCM capture unavailable" }
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            sampleRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 3200))
        recorder = record
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED)
            if (AcousticEchoCanceler.isAvailable()) {
                echo = AcousticEchoCanceler.create(record.audioSessionId)
                echo?.setEnabled(true)
            }
            if (NoiseSuppressor.isAvailable()) {
                noise = NoiseSuppressor.create(record.audioSessionId)
                noise?.setEnabled(true)
            }
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    @Synchronized
    fun readFrame(destination: ShortArray): Int {
        val record = checkNotNull(recorder)
        val count = record.read(destination, 0, destination.size, AudioRecord.READ_NON_BLOCKING)
        check(count >= 0) { "PCM read error: $count" }
        return count
    }

    @Synchronized
    override fun close() {
        val record = recorder
        recorder = null
        runCatching { record?.stop() }
        runCatching { echo?.release() }
        runCatching { noise?.release() }
        runCatching { record?.release() }
        echo = null
        noise = null
    }
}
