package com.arisoft.companion.engines

import android.content.Context
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal class GgufInstaller(private val context: Context) {
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    suspend fun obtain(id: String, download: Boolean, progress: (String) -> Unit): File {
        val (repo, name) = when (id) {
            "SmolLM2-360M-Instruct-Q4_K_M-GGUF" -> "bartowski/SmolLM2-360M-Instruct-GGUF" to "SmolLM2-360M-Instruct-Q4_K_M.gguf"
            "Qwen2.5-1.5B-Instruct-Q4_K_M-GGUF" -> "Qwen/Qwen2.5-1.5B-Instruct-GGUF" to "qwen2.5-1.5b-instruct-q4_k_m.gguf"
            else -> error("Model necunoscut")
        }
        val dir = File(context.filesDir, "gguf").apply { mkdirs() }
        val file = File(dir, name)
        val proof = File(dir, "$name.sha256")
        if (file.isFile && proof.isFile && digest(file) == proof.readText().trim()) return file
        check(download) { "Instalează modelul din setări înainte de utilizarea offline" }
        val metadata = http.newCall(Request.Builder().url("https://huggingface.co/api/models/$repo/tree/main").build()).execute().use {
            check(it.isSuccessful) { "Catalog GGUF HTTP ${it.code}" }
            JSONArray(checkNotNull(it.body).string())
        }
        val entry = (0 until metadata.length()).map { metadata.getJSONObject(it) }.firstOrNull { it.optString("path") == name } ?: error("Fișier GGUF absent din catalog")
        val size = entry.getLong("size")
        val sha = entry.getJSONObject("lfs").getString("oid").lowercase()
        check(sha.matches(Regex("[0-9a-f]{64}")) && size in 1..2_500_000_000L)
        check(dir.usableSpace > size + 64_000_000L) { "Spațiu insuficient" }
        val temp = File(dir, "$name.part")
        try {
            http.newCall(Request.Builder().url("https://huggingface.co/$repo/resolve/main/$name").build()).execute().use { response ->
                check(response.isSuccessful) { "Descărcare HTTP ${response.code}" }
                checkNotNull(response.body).byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(65536); var total = 0L; var last = -1L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer); if (n < 0) break
                            total += n; check(total <= size); output.write(buffer, 0, n)
                            val pct = total * 100 / size
                            if (pct != last) { progress("Descărcare GGUF: $pct%"); last = pct }
                        }
                        check(total == size)
                    }
                }
            }
            check(digest(temp) == sha) { "SHA-256 incorect" }
            check(temp.inputStream().use { ByteArray(4).let { b -> it.read(b) == 4 && b.contentEquals(byteArrayOf(71,71,85,70)) } }) { "Format GGUF invalid" }
            check(temp.renameTo(file)) { "Instalare eșuată" }
            proof.writeText(sha)
            return file
        } finally { temp.delete() }
    }
    private suspend fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; md.update(buffer, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
