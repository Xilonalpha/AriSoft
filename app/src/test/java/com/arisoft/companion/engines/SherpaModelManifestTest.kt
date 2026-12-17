package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class SherpaModelManifestTest {
    @Test fun languageFallbackAndIntegrity() {
        val root = Files.createTempDirectory("asr-test").toFile()
        try {
            val en = File(root, "en").apply { mkdirs() }
            val names = listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")
            val files = names.map { File(en, it).apply { writeText(name) } }
            assertNull(SherpaPcmRecognizer.modelFiles(root, "ro-RO"))
            assertEquals(files, SherpaPcmRecognizer.modelFiles(root, "en-US"))
            File(en, "SHA256SUMS").writeText(files.joinToString("\n") { f ->
                MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) } + "  " + f.name
            })
            SherpaPcmRecognizer.verifyManifest(files)
            files.first().appendText("corrupted")
            assertThrows(IllegalStateException::class.java) { SherpaPcmRecognizer.verifyManifest(files) }
        } finally { root.deleteRecursively() }
    }
}
