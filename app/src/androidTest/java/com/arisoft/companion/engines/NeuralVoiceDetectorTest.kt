package com.arisoft.companion.engines

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NeuralVoiceDetectorTest {
    @Test fun packagedModelRunsAndResets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = File.createTempFile("vad-test-", ".onnx", context.cacheDir)
        try {
            context.assets.open("models/silero_vad.onnx").use { input ->
                model.outputStream().use { input.copyTo(it) }
            }
            NeuralVoiceDetector(model.absolutePath).use { detector ->
                val silence = ShortArray(512)
                val first = detector.probability(silence)
                assertTrue(first.isFinite() && first in 0f..1f)
                repeat(32) {
                    val p = detector.probability(silence)
                    assertTrue(p.isFinite() && p in 0f..1f)
                }
                detector.reset()
                assertEquals(first, detector.probability(silence), 0.00001f)
            }
        } finally {
            model.delete()
        }
    }
}
