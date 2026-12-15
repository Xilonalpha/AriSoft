package com.arisoft.companion.engines

import java.util.Locale

internal object InternationalVoiceCommands {
    enum class Action { TIME, BATTERY, WIFI, BLUETOOTH, SETTINGS }
    private val phrases = mapOf(
        Action.TIME to listOf("what time is it", "che ore sono", "qué hora es", "quelle heure est-il", "wie spät ist es", "que horas são", "cât e ceasul", "几点了", "今何時"),
        Action.BATTERY to listOf("battery level", "livello batteria", "nivel de batería", "niveau de batterie", "akkustand", "nível da bateria", "nivelul bateriei", "电池电量", "バッテリー残量"),
        Action.WIFI to listOf("open wifi settings", "apri impostazioni wifi", "abre ajustes wifi", "ouvre les paramètres wifi", "wlan einstellungen öffnen", "abrir configurações wifi", "deschide setări wifi"),
        Action.BLUETOOTH to listOf("open bluetooth settings", "apri impostazioni bluetooth", "abre ajustes bluetooth", "ouvre les paramètres bluetooth", "bluetooth einstellungen öffnen", "abrir configurações bluetooth", "deschide setări bluetooth"),
        Action.SETTINGS to listOf("open settings", "apri impostazioni", "abre ajustes", "ouvre les paramètres", "einstellungen öffnen", "abrir configurações", "deschide setări")
    )
    fun parse(text: String): Action? {
        val normalized = text.lowercase(Locale.ROOT).trim().trimEnd('?', '!', '.', '。', '？').trim().replace(Regex("\\s+"), " ")
        return phrases.entries.firstOrNull { normalized in it.value }?.key
    }

    fun reply(action: Action, tag: String, value: String): String {
        val lang = Locale.forLanguageTag(tag).language
        return when (action) {
            Action.TIME -> value
            Action.BATTERY -> when (lang) {
                "it" -> "Batteria: $value%"
                "es" -> "Batería: $value%"
                "fr" -> "Batterie : $value%"
                "de" -> "Akku: $value%"
                "ro" -> "Baterie: $value%"
                "pt" -> "Bateria: $value%"
                "zh" -> "电池电量：$value%"
                "ja" -> "バッテリー残量：$value%"
                else -> "Battery: $value%"
            }
            else -> if (value == "ok") when (lang) {
                "it" -> "Richiesta inviata ad Android."
                "es" -> "Solicitud enviada a Android."
                "fr" -> "Demande envoyée à Android."
                "de" -> "Anfrage an Android gesendet."
                "ro" -> "Solicitare transmisă către Android."
                "pt" -> "Solicitação enviada ao Android."
                else -> "Request sent to Android."
            } else when (lang) {
                "it" -> "Operazione non riuscita."
                "es" -> "No se pudo completar la operación."
                "fr" -> "Échec de l’opération."
                "de" -> "Vorgang fehlgeschlagen."
                "ro" -> "Operațiunea a eșuat."
                "pt" -> "A operação falhou."
                else -> "Operation failed."
            }
        }
    }
}
