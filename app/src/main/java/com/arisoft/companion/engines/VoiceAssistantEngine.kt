package com.arisoft.companion.engines

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.arisoft.companion.VoiceAssistantState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

// ══════════════════════════════════════════════════════════════════════════════
// AriSoft HANDS-FREE SIRI-STYLE VOICE ASSISTANT ENGINE ("HEI AriSoft")
//
// Arhitectură Single-Engine Anti-Suprapunere:
//   - Un singur SpeechRecognizer activ la nivel de aplicație (fără sesiuni duble).
//   - Mutex strict între Microfon (SpeechRecognizer) și Voce (AriSoftTtsEngine):
//     cât timp AriSoft vorbește sau procesează o comandă, microfonul este complet oprit
//     și orice runnable de repornire din Handler este anulat.
//   - Deduplicare comenzi (Debounce 1.6s) pentru a preveni dubla execuție pe
//     dispozitivele Android care emit `onResults` de două ori.
// ══════════════════════════════════════════════════════════════════════════════

class VoiceAssistantEngine(
    private val context: Context,
    private val onWakeWordDetected: () -> Unit,
    private val onCommandRecognized: (String) -> Unit,
    private val onBargeIn: () -> Unit = {},
    private val onStreamingBargeIn: () -> Unit = {}
) {
    var wakePhrase: String = com.arisoft.companion.WakePhrase.DEFAULT
        set(value) {
            field = com.arisoft.companion.WakePhrase.normalize(value)
            isAwaitingDirectCommandAfterWake = !requireWakeWord
            lastRecognizedNormalized = ""
            _statusNote.value = "Spune „$field” înainte de comandă"
        }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private val voicePreferences = context.getSharedPreferences("arisoft_voice_preferences", Context.MODE_PRIVATE)
    var neuralBargeInEnabled: Boolean
        get() = voicePreferences.getBoolean("neural_barge_in", true)
        set(value) {
            voicePreferences.edit().putBoolean("neural_barge_in", value).apply()
            if (!value) mainHandler.post { bargeIn.disarm() }
        }
    /** Opt-in local transcription during TTS interruption; Android ASR stays primary. */
    var offlineBargeInTranscriptionEnabled: Boolean
        get() = voicePreferences.getBoolean("offline_barge_in_transcription", false)
        set(value) {
            voicePreferences.edit().putBoolean("offline_barge_in_transcription", value).apply()
        }

    var speechLanguageTag: String?
        get() = voicePreferences.getString("speech_language", null)
        set(value) {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() }?.let { Locale.forLanguageTag(it) }
            require(normalized == null || (normalized.language.isNotBlank() && normalized.language != "und"))
            voicePreferences.edit().putString("speech_language", normalized?.toLanguageTag()).apply()
        }
    var automaticLanguageDetection: Boolean = voicePreferences.getBoolean("auto_language", true)
        set(value) {
            field = value
            voicePreferences.edit().putBoolean("auto_language", value).apply()
        }
    private val _detectedLanguage = MutableStateFlow<String?>(null)
    val detectedLanguage: StateFlow<String?> = _detectedLanguage.asStateFlow()
    private val bargeIn = BargeInController(context, onInterrupted = {
        if (isEnabled && isPausedForTtsSpeaking) {
            onBargeIn()
            if (isPausedForTtsSpeaking) triggerImmediateCommandListening()
        }
    }, onFailure = { error ->
        _statusNote.value = "Barge-in indisponibil: ${error.message}"
        // Capture failure is not evidence of user speech. Keep TTS uninterrupted;
        // the normal TTS completion callback restores Android recognition.
    }, onTranscript = { text ->
        if (isEnabled && isPausedForTtsSpeaking) {
            onBargeIn()
            handleRecognizedPhrase(text, forceDirectCommand = true)
        }
    }, onPartial = { text -> if (isEnabled && isPausedForTtsSpeaking) _partialTranscript.value = text },
        onStreamingStarted = { if (isEnabled) onStreamingBargeIn() })

    private val _state = MutableStateFlow(VoiceAssistantState.OFF)
    val state: StateFlow<VoiceAssistantState> = _state.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _statusNote = MutableStateFlow("")
    val statusNote: StateFlow<String> = _statusNote.asStateFlow()

    @Volatile
    var isEnabled: Boolean = false
        private set

    @Volatile
    var requireWakeWord: Boolean = true

    @Volatile
    private var isAwaitingDirectCommandAfterWake: Boolean = false

    @Volatile
    private var isPausedForTtsSpeaking: Boolean = false

    @Volatile
    private var isListeningSessionActive: Boolean = false

    private var consecutiveErrors: Int = 0
    private var lastRecognizedNormalized: String = ""
    private var lastRecognizedTimestampMs: Long = 0L

    // ── Pornește / Oprește modul Hands-Free "Hei AriSoft" ──────────────
    fun setEnabled(enabled: Boolean, waitForWelcomeTts: Boolean = false) {
        mainHandler.removeCallbacksAndMessages(null)
        isEnabled = enabled
        if (!enabled) mainHandler.post { bargeIn.disarm() }
        if (enabled) {
            consecutiveErrors = 0
            isAwaitingDirectCommandAfterWake = !requireWakeWord
            if (waitForWelcomeTts) {
                isPausedForTtsSpeaking = true
                stopInternalRecognizer()
                _state.value = VoiceAssistantState.SPEAKING
                _statusNote.value = "🔊 AriSoft confirmă activarea Hands-Free..."
            } else {
                isPausedForTtsSpeaking = false
                startListeningLoop()
            }
        } else {
            isAwaitingDirectCommandAfterWake = false
            isPausedForTtsSpeaking = false
            stopInternalRecognizer()
            _state.value = VoiceAssistantState.OFF
            _partialTranscript.value = ""
            _rmsLevel.value = 0f
            _statusNote.value = "Asistent vocal Hands-Free oprit."
        }
    }

    // ── Forțează intrarea directă în modul de ascultare comandă ────
    fun triggerImmediateCommandListening() {
        if (bargeIn.isStreamingInterruption) return
        mainHandler.removeCallbacksAndMessages(null)
        if (!isEnabled) {
            isEnabled = true
        }
        isPausedForTtsSpeaking = false
        isAwaitingDirectCommandAfterWake = true
        consecutiveErrors = 0
        _state.value = VoiceAssistantState.LISTENING_COMMAND
        mainHandler.post {
            bargeIn.disarm {
                if (isEnabled && !isPausedForTtsSpeaking) startListeningLoop(forceRestart = true)
            }
        }
    }

    // ── Suspendă microfonul cât timp AriSoft vorbește (evită auto-ecoul și suprapunerea) ──
    fun onAriSoftSpeakingStarted() {
        isPausedForTtsSpeaking = true
        _state.value = VoiceAssistantState.SPEAKING
        _rmsLevel.value = 0f
        _statusNote.value = "🔊 AriSoft îți răspunde vocal (microfon în pauză anti-ecou)..."
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            stopInternalRecognizer()
            if (isEnabled && isPausedForTtsSpeaking && neuralBargeInEnabled) bargeIn.arm(if (offlineBargeInTranscriptionEnabled) speechLanguageTag ?: Locale.getDefault().toLanguageTag() else null)
        }
    }

    // ── Reia ascultarea automat DOAR după ce AriSoft a terminat complet de vorbit ──
    fun onAriSoftSpeakingFinished() {
        if (bargeIn.isStreamingInterruption) return
        isPausedForTtsSpeaking = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            bargeIn.disarm {
                if (!isEnabled) {
                    _state.value = VoiceAssistantState.OFF
                } else if (!isPausedForTtsSpeaking && _state.value != VoiceAssistantState.PROCESSING) {
                    _state.value = if (isAwaitingDirectCommandAfterWake || !requireWakeWord)
                        VoiceAssistantState.LISTENING_COMMAND else VoiceAssistantState.LISTENING_WAKE_WORD
                    startListeningLoop()
                }
            }
        }
    }

    fun markProcessing() {
        mainHandler.removeCallbacksAndMessages(null)
        _state.value = VoiceAssistantState.PROCESSING
        _rmsLevel.value = 0f
        mainHandler.post {
            stopInternalRecognizer()
        }
    }

    // ── Procesează orice frază rostită (de la microfon sau simulator) ──
    fun handleRecognizedPhrase(rawPhrase: String, forceDirectCommand: Boolean = false) {
        if (!forceDirectCommand && (!isEnabled || isPausedForTtsSpeaking)) return
        val cleaned = rawPhrase.trim()
        if (cleaned.isEmpty()) return

        // Deduplicare: prevenim dubla execuție dacă SpeechRecognizer trimite același rezultat de 2 ori
        val normalized = cleaned.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val now = SystemClock.elapsedRealtime()
        if (!forceDirectCommand && normalized == lastRecognizedNormalized && (now - lastRecognizedTimestampMs) < 1600L) {
            return
        }
        lastRecognizedNormalized = normalized
        lastRecognizedTimestampMs = now

        _partialTranscript.value = cleaned

        // Dacă nu cerem wake-word sau suntem deja după "Hei AriSoft" sau e comandă directă
        if (forceDirectCommand || !requireWakeWord || isAwaitingDirectCommandAfterWake) {
            val commandOnly = stripWakeWordIfPresent(cleaned).ifBlank { cleaned }
            isAwaitingDirectCommandAfterWake = !requireWakeWord
            isPausedForTtsSpeaking = true
            _state.value = VoiceAssistantState.PROCESSING
            mainHandler.removeCallbacksAndMessages(null)
            stopInternalRecognizer()
            onCommandRecognized(commandOnly)
            return
        }

        // Verificăm dacă fraza conține "Hei AriSoft" / "AriSoft"
        val afterWake = com.arisoft.companion.WakePhrase.commandAfter(cleaned, wakePhrase)
        if (afterWake != null) {
            if (afterWake.isNotBlank()) {
                // Utilizatorul a spus și comanda în aceeași propoziție: "Hei AriSoft, deschide YouTube"
                isAwaitingDirectCommandAfterWake = false
                isPausedForTtsSpeaking = true
                _state.value = VoiceAssistantState.PROCESSING
                mainHandler.removeCallbacksAndMessages(null)
                stopInternalRecognizer()
                onCommandRecognized(afterWake)
            } else {
                // Utilizatorul a strigat doar "Hei AriSoft!" -> oprim microfonul cât timp AriSoft spune "Da, te ascult!"
                isAwaitingDirectCommandAfterWake = true
                isPausedForTtsSpeaking = true
                _state.value = VoiceAssistantState.SPEAKING
                mainHandler.removeCallbacksAndMessages(null)
                stopInternalRecognizer()
                onWakeWordDetected()
            }
        } else {
            // Nu s-a rostit numele "AriSoft" -> continuăm ascultarea în fundal
            _statusNote.value = "Auzit: \"$cleaned\" (Spune '$wakePhrase' înainte de comandă)"
        }
    }

    private fun stripWakeWordIfPresent(text: String): String =
        com.arisoft.companion.WakePhrase.commandAfter(text, wakePhrase) ?: text

    private fun startListeningLoop(forceRestart: Boolean = false) {
        mainHandler.post {
            bargeIn.disarm { startRecognizerAfterRelease(forceRestart) }
        }
    }

    private fun startRecognizerAfterRelease(forceRestart: Boolean) {
        mainHandler.post {
            if (!isEnabled || isPausedForTtsSpeaking || _state.value == VoiceAssistantState.PROCESSING) {
                return@post
            }

            if (isListeningSessionActive && !forceRestart) {
                return@post
            }

            val hasMicPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasMicPermission) {
                isListeningSessionActive = false
                _state.value = VoiceAssistantState.OFF
                _statusNote.value = "Acordă permisiunea de Microfon sau folosește butoanele vocale rapide de mai jos."
                return@post
            }

            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                isListeningSessionActive = false
                _state.value = VoiceAssistantState.OFF
                _statusNote.value = "Recunoaștere vocală indisponibilă pe dispozitiv."
                return@post
            }

            try {
                if (forceRestart && speechRecognizer != null) {
                    runCatching { speechRecognizer?.cancel() }
                    isListeningSessionActive = false
                }

                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                        setRecognitionListener(recognitionListener)
                    }
                }

                val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguageTag ?: Locale.getDefault().toLanguageTag())
                    
                    if (android.os.Build.VERSION.SDK_INT >= 34 && automaticLanguageDetection && speechLanguageTag == null) {
                        putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                        putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    }
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                }

                _state.value = if (isAwaitingDirectCommandAfterWake || !requireWakeWord) {
                    VoiceAssistantState.LISTENING_COMMAND
                } else {
                    VoiceAssistantState.LISTENING_WAKE_WORD
                }
                _statusNote.value = if (isAwaitingDirectCommandAfterWake || !requireWakeWord) {
                    "🎙️ Te ascult! Spune comanda ta..."
                } else {
                    "👂 Ascult în fundal... Spune „$wakePhrase” + comanda ta"
                }

                isListeningSessionActive = true
                speechRecognizer?.startListening(recognizerIntent)
            } catch (e: Exception) {
                isListeningSessionActive = false
                _state.value = VoiceAssistantState.OFF
                _statusNote.value = "Eroare pornire recunoaștere: ${e.localizedMessage ?: "necunoscută"}"
                stopInternalRecognizer()
            }
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _detectedLanguage.value = null
            if (!isEnabled || isPausedForTtsSpeaking) return
            isListeningSessionActive = true
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (!isPausedForTtsSpeaking) {
                _rmsLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _rmsLevel.value = 0f
            isListeningSessionActive = false
        }

        override fun onError(error: Int) {
            _rmsLevel.value = 0f
            isListeningSessionActive = false
            if (!isEnabled || isPausedForTtsSpeaking) return
            consecutiveErrors++
            _statusNote.value = "Eroare recunoaștere vocală ($error)"
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || consecutiveErrors >= 8) {
                setEnabled(false)
                _statusNote.value = "Recunoaștere oprită după eroare ($error). Reactivează microfonul după remediere."
                return
            }

            // Dacă eroarea este ERROR_RECOGNIZER_BUSY, distrugem instanța blocată înainte de următorul ciclu
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || consecutiveErrors >= 3) {
                stopInternalRecognizer()
            }

            val delayMs = if (consecutiveErrors > 4) 2600L else 650L
            mainHandler.removeCallbacksAndMessages(null)
            if (isEnabled && !isPausedForTtsSpeaking && _state.value != VoiceAssistantState.PROCESSING) {
                mainHandler.postDelayed({
                    if (isEnabled && !isPausedForTtsSpeaking && _state.value != VoiceAssistantState.PROCESSING) {
                        startListeningLoop()
                    }
                }, delayMs)
            }
        }

        override fun onResults(results: Bundle?) {
            _rmsLevel.value = 0f
            isListeningSessionActive = false
            if (!isEnabled || isPausedForTtsSpeaking) return
            consecutiveErrors = 0
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim() ?: ""

            if (best.isNotEmpty() && !isPausedForTtsSpeaking) {
                handleRecognizedPhrase(best, forceDirectCommand = false)
            }

            // Repornim bucla de ascultare DOAR dacă nu am intrat în procesare sau răspuns vocal TTS
            if (isEnabled && !isPausedForTtsSpeaking && _state.value != VoiceAssistantState.PROCESSING && _state.value != VoiceAssistantState.SPEAKING) {
                mainHandler.removeCallbacksAndMessages(null)
                mainHandler.postDelayed({
                    if (isEnabled && !isPausedForTtsSpeaking && _state.value != VoiceAssistantState.PROCESSING && _state.value != VoiceAssistantState.SPEAKING) {
                        startListeningLoop()
                    }
                }, 400L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isEnabled || isPausedForTtsSpeaking) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                ?: return
            if (partial.isNotEmpty()) {
                _partialTranscript.value = partial
            }
        }

        override fun onLanguageDetection(results: Bundle) {
            if (android.os.Build.VERSION.SDK_INT < 34 || !isEnabled || isPausedForTtsSpeaking || !automaticLanguageDetection || speechLanguageTag != null) return
            val confidence = results.getInt(SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL, 0)
            if (confidence >= SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT) {
                val tag = results.getString(SpeechRecognizer.DETECTED_LANGUAGE) ?: return
                val locale = Locale.forLanguageTag(tag)
                if (locale.language.isNotBlank() && locale.language != "und") {
                    _detectedLanguage.value = locale.toLanguageTag()
                }
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun stopInternalRecognizer() {
        isListeningSessionActive = false
        val old = speechRecognizer
        speechRecognizer = null
        runCatching { old?.cancel() }
        runCatching { old?.destroy() }
    }

    fun release() {
        isEnabled = false
        isPausedForTtsSpeaking = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            bargeIn.disarm()
            stopInternalRecognizer()
        }
    }
}
