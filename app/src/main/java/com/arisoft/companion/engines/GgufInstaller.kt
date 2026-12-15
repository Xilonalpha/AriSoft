package com.arisoft.companion.engines

import android.content.Context
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal class GgufInstaller(private val context: Context) {
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    suspend fun obtain(id: String, download: Boolean, progress: (String) -> Unit): File = withContext(Dispatchers.IO) {
        val (repo, name) = modelSource(id)
        val dir = File(context.filesDir, "gguf").apply { mkdirs() }
        val file = File(dir, name)
        val proof = File(dir, "$name.sha256")
        if (file.isFile && proof.isFile && proof.readText().trim().matches(Regex("[0-9a-f]{64}")) && digest(file) == proof.readText().trim() && hasGgufMagic(file)) return@withContext file
        check(download) { "Instalează modelul din setări înainte de utilizarea offline" }
        val metadata = http.newCall(Request.Builder().url("https://huggingface.co/api/models/$repo/tree/main").build()).execute().use {
            check(it.isSuccessful) { "Catalog GGUF HTTP ${it.code}" }
            JSONArray(checkNotNull(it.body).string())
        }
        val entry = (0 until metadata.length()).map { metadata.getJSONObject(it) }.firstOrNull { it.optString("path") == name } ?: error("Fișier GGUF absent din catalog")
        val size = entry.getLong("size")
        val sha = entry.getJSONObject("lfs").getString("oid").lowercase()
        check(sha.matches(Regex("[0-9a-f]{64}")) && size > 0)
        // Bind partial downloads to the expected content hash, not merely the filename.
        val temp = File(dir, "$name.$sha.part")
        if (temp.length() > size) check(temp.delete())
        val offset = temp.length()
        check(dir.usableSpace >= size - offset) { "Spațiu insuficient" }
        try {
            if (offset < size) {
                val request = Request.Builder().url("https://huggingface.co/$repo/resolve/main/$name")
                    .header("Accept-Encoding", "identity")
                    .apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()
                http.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "Descărcare HTTP ${response.code}" }
                    val append = offset > 0 && response.code == 206
                    if (response.code == 206) {
                        check(response.header("Content-Range") == "bytes $offset-${size - 1}/$size") { "Interval HTTP invalid" }
                    } else {
                        check(response.code == 200)
                        check(dir.usableSpace >= size - offset) { "Spațiu insuficient" }
                    }
                    checkNotNull(response.body).byteStream().use { input ->
                        java.io.FileOutputStream(temp, append).use { output ->
                            val buffer = ByteArray(65536)
                            var total = if (append) offset else 0L
                            var last = -1L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                check(n.toLong() <= size - total) { "Dimensiune neașteptată" }
                                output.write(buffer, 0, n)
                                total += n
                                val pct = (total.toDouble() / size * 100).toInt().toLong()
                                if (pct != last) { progress("Descărcare GGUF: $pct%"); last = pct }
                            }
                            check(total == size) { "Descărcare incompletă; poate fi reluată" }
                            output.fd.sync()
                        }
                    }
                }
            }
            if (digest(temp) != sha || !hasGgufMagic(temp)) {
                temp.delete()
                error("Integritate sau format GGUF invalid")
            }
            check(temp.renameTo(file)) { "Instalare eșuată" }
            val proofTemp = File(dir, "$name.sha256.tmp")
            proofTemp.writeText(sha)
            check(proofTemp.renameTo(proof)) { "Salvarea verificării a eșuat" }
            return@withContext file
        } catch (e: Exception) {
            // Preserve incomplete downloads for a later retry.
            throw e
        }
    }
    private fun modelSource(id: String): Pair<String, String> = when (id) {
            "SmolLM2-360M-Instruct-Q4_K_M-GGUF" -> "bartowski/SmolLM2-360M-Instruct-GGUF" to "SmolLM2-360M-Instruct-Q4_K_M.gguf"
            "Qwen2.5-1.5B-Instruct-Q4_K_M-GGUF" -> "Qwen/Qwen2.5-1.5B-Instruct-GGUF" to "qwen2.5-1.5b-instruct-q4_k_m.gguf"
            else -> error("Model necunoscut")
        }
    suspend fun installedSize(id: String): Long? = withContext(Dispatchers.IO) {
        val name = modelSource(id).second
        val file = File(context.filesDir, "gguf/$name")
        val proof = File(context.filesDir, "gguf/$name.sha256")
        if (!file.isFile || !proof.isFile) return@withContext null
        val expected = proof.readText().trim()
        if (!expected.matches(Regex("[0-9a-f]{64}")) || !hasGgufMagic(file) || digest(file) != expected) null else file.length()
    }
    fun deleteInstalled(id: String) {
        val name = modelSource(id).second
        val dir = File(context.filesDir, "gguf")
        dir.listFiles()?.filter { it.name == name || it.name == "$name.sha256" || it.name == "$name.sha256.tmp" || (it.name.startsWith("$name.") && it.name.endsWith(".part")) }?.forEach {
            check(it.delete()) { "Nu s-a putut șterge ${it.name}" }
        }
    }
    private fun hasGgufMagic(file: File): Boolean = file.inputStream().use { input ->
        byteArrayOf(71, 71, 85, 70).all { input.read() == it.toInt() }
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
