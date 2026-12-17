package com.arisoft.companion.engines

import androidx.test.ext.junit.runners.AndroidJUnit4
import ai.onnxruntime.OrtEnvironment
import org.junit.Test
import org.junit.Assert.assertNotNull
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeRuntimeCompatibilityTest {
    @Test fun microsoftThenSherpa() {
        assertNotNull(OrtEnvironment.getEnvironment())
        System.loadLibrary("sherpa-onnx-jni")
        assertNotNull(OrtEnvironment.getEnvironment())
    }
}
