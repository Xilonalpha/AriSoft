package com.arisoft.companion.engines

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.URL
import java.net.HttpURLConnection
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

internal object StreamingModelInstaller {
    private val lock = Mutex()
    private const val repository = "csukuangfj/sherpa-onnx-streaming-zipformer-en-2023-06-26"
    private val files = linkedMapOf(
        "encoder.int8.onnx" to "encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
        "decoder.int8.onnx" to "decoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
        "joiner.int8.onnx" to "joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
        "tokens.txt" to "tokens.txt"
    )
    fun installed(context: Context): Boolean =
        SherpaPcmRecognizer.modelFiles(File(context.filesDir, "streaming-asr"), "en") != null

    suspend fun installEnglish(context: Context, progress: (String) -> Unit) = lock.withLock {
        withContext(Dispatchers.IO) {
            val root = File(context.filesDir, "streaming-asr").apply { mkdirs() }
            val target = File(root, "en")
            if (installed(context)) return@withContext
            // Keep an incomplete previous installation until the replacement passes native validation.
            val backup = File(root, ".backup-" + java.util.UUID.randomUUID())
            check(root.usableSpace > 200L * 1024 * 1024) { "Insufficient storage" }
            val staging = File(root, ".install-" + java.util.UUID.randomUUID())
            val model = File(staging, "en")
            check(model.mkdirs())
            try {
                val hashes = linkedMapOf<String, String>()
                for ((name, remote) in files) {
                    coroutineContext.ensureActive()
                    progress("Downloading $name")
                    val connection = URL("https://huggingface.co/$repository/resolve/main/$remote").openConnection() as HttpURLConnection
                    connection.connectTimeout = 15000
                    connection.readTimeout = 30000
                    try {
                        check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
                        val expected = connection.contentLengthLong
                        val limit = if (name == "tokens.txt") 4L * 1024 * 1024 else 160L * 1024 * 1024
                        check(expected <= limit)
                        var total = 0L
                        val digest = MessageDigest.getInstance("SHA-256")
                        connection.inputStream.use { input ->
                            File(model, name).outputStream().use { output ->
                                val buffer = ByteArray(65536)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    total += n
                                    check(total <= limit)
                                    digest.update(buffer, 0, n)
                                    output.write(buffer, 0, n)
                                }
                            }
                        }
                        check(total > 0 && (expected < 0 || total == expected)) { "Incomplete download" }
                        hashes[name] = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                    } finally { connection.disconnect() }
                }
                File(model, "SHA256SUMS").writeText(hashes.entries.joinToString("\n") { "${it.value}  ${it.key}" } + "\n")
                progress("Validating native model")
                SherpaPcmRecognizer(staging).use { it.start("en", 16000); it.acceptPcm(ShortArray(16000)); it.finish() }
                coroutineContext.ensureActive()
                if (target.exists()) check(target.renameTo(backup)) { "Cannot preserve previous model" }
                if (!model.renameTo(target)) {
                    if (backup.exists()) check(backup.renameTo(target)) { "Cannot restore previous model: ${backup.name}" }
                    error("Cannot publish model")
                }
                backup.deleteRecursively()
                progress("English model installed")
            } finally { staging.deleteRecursively() }
        }
    }
}
