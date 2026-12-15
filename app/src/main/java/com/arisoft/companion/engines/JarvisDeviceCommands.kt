package com.arisoft.companion.engines

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import android.view.KeyEvent
import java.util.Locale

internal class JarvisDeviceCommands(private val context: Context) {
    fun execute(raw: String): String? {
        val q = raw.trim().trimEnd('.', '!').lowercase(Locale.ROOT)
        val torch = when (q) {
            "aprinde lanterna", "pornește lanterna", "porneste lanterna", "turn on flashlight", "accendi la torcia" -> true
            "stinge lanterna", "oprește lanterna", "opreste lanterna", "turn off flashlight", "spegni la torcia" -> false
            else -> null
        }
        if (torch != null) return runCatching {
            val camera = context.getSystemService(android.hardware.camera2.CameraManager::class.java) ?: error("Camera unavailable")
            val id = camera.cameraIdList.firstOrNull {
                val characteristics = camera.getCameraCharacteristics(it)
                characteristics.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    characteristics.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) == android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
            } ?: return "Flashlight unavailable."
            camera.setTorchMode(id, torch)
            if (torch) "Flashlight activation requested." else "Flashlight deactivation requested."
        }.getOrElse { "Flashlight unavailable or permission denied." }
        if (q in setOf("deschide calendarul", "open calendar", "apri il calendario")) return runCatching {
            val uri = android.content.ContentUris.withAppendedId(android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(), System.currentTimeMillis())
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Calendar opened."
        }.getOrElse { "Calendar unavailable." }
        val volume = when (q) {
            "crește volumul", "mareste volumul", "increase volume", "alza il volume" -> AudioManager.ADJUST_RAISE
            "scade volumul", "redu volumul", "decrease volume", "abbassa il volume" -> AudioManager.ADJUST_LOWER
            else -> null
        }
        if (volume != null) return runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: error("Audio unavailable")
            if (audio.isVolumeFixed) return "Volume is fixed."
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
            "Volume: ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
        }.getOrElse { "Volume adjustment failed." }
        val destination = Regex("^(?:navighează la|navigheaza la|du-mă la|navigate to|naviga verso|portami a) (.+)$", RegexOption.IGNORE_CASE).matchEntire(raw.trim())?.groupValues?.get(1)
        if (!destination.isNullOrBlank()) return runCatching {
            val uri = android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(destination))
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Map request opened."
        }.getOrElse { "Map app unavailable." }
        val alarm = Regex("(?:setează alarma|seteaza alarma|pune alarma|set alarm|imposta la sveglia)(?: la| at| alle)? (\\d{1,2}):(\\d{2})").matchEntire(q)
        val timer = Regex("(?:setează|seteaza|pune|set|imposta) (?:un |a )?(?:timer|temporizator|cronometru) (?:de |for |di )?(\\d{1,5}) (secunde|seconds|secondi|minute|minutes|minuti|ore|hours)").matchEntire(q)
        val intent = when {
            alarm != null -> {
                val h = alarm.groupValues[1].toInt()
                val m = alarm.groupValues[2].toInt()
                if (h !in 0..23 || m !in 0..59) return "Invalid alarm time."
                Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
            timer != null -> {
                val seconds = timer.groupValues[1].toLong() * when (timer.groupValues[2]) {
                    "ore", "hours" -> 3600
                    "minute", "minutes", "minuti" -> 60
                    else -> 1
                }
                if (seconds !in 1..86400) return "Invalid timer duration."
                Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds.toInt()).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
            else -> null
        }
        if (intent != null) return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Clock request opened; verify in the clock app."
        }.getOrElse { "Clock request failed." }
        val key = when (q) {
            "play music", "pornește muzica", "porneste muzica", "riprendi musica", "reia muzica" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause music", "oprește muzica", "opreste muzica", "metti in pausa la musica" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next song", "următoarea melodie", "urmatoarea melodie", "prossima canzone" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous song", "melodia anterioară", "melodia anterioara", "canzone precedente" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> null
        } ?: return null
        return runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: error("Audio unavailable")
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            "Media command dispatched; playback not verified."
        }.getOrElse { "Media command failed." }
    }
}
