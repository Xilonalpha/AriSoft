package com.arisoft.companion.engines

import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.util.Locale

/** Worker-confined online transducer. No microphone ownership and no network calls. */
internal class SherpaPcmRecognizer(
    private val directory: File,
    private val onPartial: (String) -> Unit = {}
) : StreamingPcmRecognizer {
    private var online: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    private var partial = ""
    fun prepare(languageTag: String) {
        check(online == null)
        val files = modelFiles(directory, languageTag) ?: error("No local streaming model for $languageTag")
        verifyManifest(files)
        val (encoder, decoder, joiner, tokens) = files
        val recognizer = OnlineRecognizer(assetManager = null, config = OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(encoder = encoder.absolutePath, decoder = decoder.absolutePath, joiner = joiner.absolutePath),
                tokens = tokens.absolutePath, numThreads = 2
            ),
            enableEndpoint = false
        ))
        online = recognizer
    }
    override fun start(languageTag: String, sampleRateHz: Int) {
        require(sampleRateHz == 16000)
        check(stream == null)
        if (online == null) prepare(languageTag)
        val recognizer = checkNotNull(online)
        partial = ""
        try { stream = recognizer.createStream() } catch (e: Throwable) { close(); throw e }
    }
    override fun acceptPcm(samples: ShortArray) {
        val active = checkNotNull(stream)
        active.acceptWaveform(FloatArray(samples.size) { samples[it] / 32768f }, 16000)
        decode()
    }
    private fun decode(): String {
        val recognizer = checkNotNull(online)
        val active = checkNotNull(stream)
        while (recognizer.isReady(active)) recognizer.decode(active)
        val text = recognizer.getResult(active).text.trim()
        if (text != partial) { partial = text; onPartial(text) }
        return text
    }
    override fun finish(): String {
        checkNotNull(stream).inputFinished()
        return decode()
    }
    override fun cancel() = close()
    override fun close() {
        val active = stream
        val recognizer = online
        stream = null
        online = null
        try { active?.release() } finally { recognizer?.release() }
    }
    companion object {
        internal fun verifyManifest(files: List<File>) {
            val manifest = File(files.first().parentFile, "SHA256SUMS")
            if (!manifest.isFile) return // externally installed models may not include a manifest
            require(manifest.length() in 1..8192)
            val entries = manifest.readLines().filter { it.isNotBlank() }.associate { line ->
                val parts = line.split("  ", limit = 2)
                require(parts.size == 2 && parts[0].matches(Regex("[a-f0-9]{64}")))
                parts[1] to parts[0]
            }
            require(entries.keys == files.map { it.name }.toSet())
            for (file in files) {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                check(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == entries[file.name]) {
                    "ASR model integrity failure: ${file.name}"
                }
            }
        }
        fun modelFiles(root: File, tag: String): List<File>? {
            val locale = Locale.forLanguageTag(tag)
            if (locale.language.isBlank() || locale.language == "und") return null
            return listOf(locale.toLanguageTag(), locale.language).distinct().firstNotNullOfOrNull { key ->
                val dir = File(root, key)
                listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")
                    .map { File(dir, it) }.takeIf { files -> files.all { it.isFile && it.length() > 0 } }
            }
        }
    }
}
