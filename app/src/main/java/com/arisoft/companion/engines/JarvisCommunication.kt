package com.arisoft.companion.engines

import android.content.Context
import android.content.Intent
import android.content.ContentUris
import android.provider.MediaStore
import java.util.Locale

internal object JarvisCommunication {
    data class Message(val recipient: String, val body: String)
    fun whatsapp(input: String): Message? {
        val patterns = listOf(
            """^(?:trimite|scrie|send|invia|scrivi)(?:-i)? (?:un |a )?(?:mesaj |message |messaggio )?(?:pe |via |su )?whatsapp (?:lui |către |catre |to |a )?([^:]+):\s*([\s\S]+)$""",
            """^(?:trimite|scrie|send|invia|scrivi)(?:-i)? (?:un |a )?(?:mesaj |message |messaggio )?(?:lui |către |catre |to |a )?(.+?) (?:pe|via|on|su) whatsapp(?:\s*:\s*|\s+)([\s\S]+)$"""
        )
        for (pattern in patterns) {
            val m = Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(input.trim()) ?: continue
            val who = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (who.isNotBlank() && body.isNotBlank()) return Message(who, body)
        }
        return null
    }

    suspend fun localMusic(context: Context, input: String): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val q = input.trim()
        val m = Regex("""^(?:pune|redă|reda|pornește|porneste|play|riproduci) (.+?) (?:de pe telefon|din telefon|offline|from my phone|dal telefono)$""", RegexOption.IGNORE_CASE).matchEntire(q) ?: return@withContext null
        val target = m.groupValues[1].trim().replace(Regex("^(melodia|piesa|song|la canzone) ", RegexOption.IGNORE_CASE), "").lowercase(Locale.ROOT)
        val any = target in setOf("muzica", "muzică", "music", "musica")
        try {
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            var best = 0
            var chosen: android.net.Uri? = null
            var mime = "audio/*"
            var title = ""
            context.contentResolver.query(uri, arrayOf("_id", "title", "artist", "mime_type"), "is_music != 0", null, "title COLLATE NOCASE ASC")?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1).orEmpty()
                    val normalized = name.lowercase(Locale.ROOT)
                    val score = when {
                        any || normalized == target -> 3
                        normalized.contains(target) -> 2
                        (normalized + " " + c.getString(2).orEmpty().lowercase(Locale.ROOT)).contains(target) -> 1
                        else -> 0
                    }
                    if (score > best) {
                        best = score
                        chosen = ContentUris.withAppendedId(uri, c.getLong(0))
                        mime = c.getString(3) ?: "audio/*"
                        title = name
                    }
                    if (best == 3) break
                }
            }
            val track = chosen ?: return@withContext "No matching local track found."
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(track, mime).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
            "Opened local track: $title. Playback not verified."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (_: SecurityException) {
            "Grant music access in Android app permissions."
        } catch (_: Exception) {
            "Could not open local music."
        }
    }
}
