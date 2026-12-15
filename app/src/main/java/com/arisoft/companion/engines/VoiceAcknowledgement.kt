package com.arisoft.companion.engines

import java.util.Locale

internal object VoiceAcknowledgement {
    fun resolve(tag: String): Pair<String, String> {
        val locale = Locale.forLanguageTag(tag)
        val text = when (locale.language) {
            "ro" -> "Da, te ascult!"
            "it" -> "Sì, ti ascolto!"
            "es" -> "Sí, te escucho."
            "fr" -> "Oui, je t’écoute."
            "de" -> "Ja, ich höre zu."
            "pt" -> "Sim, estou ouvindo."
            "ja" -> "はい、聞いています。"
            "zh" -> "我在听。"
            "ko" -> "네, 듣고 있어요."
            "ar" -> "نعم، أستمع إليك."
            "hi" -> "हाँ, मैं सुन रहा हूँ।"
            "tr" -> "Evet, seni dinliyorum."
            "ru" -> "Да, я слушаю."
            "en" -> "Yes, I’m listening."
            else -> return "en-US" to "Yes, I’m listening."
        }
        return locale.toLanguageTag() to text
    }
}
