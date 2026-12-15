package com.arisoft.companion

object WakePhrase {
    const val DEFAULT = "Hei AriSoft"
    fun normalize(value: String) = value.trim().replace(Regex("\\s+"), " ")
    fun valid(value: String): Boolean = normalize(value).let {
        it.length in 2..60 && it.any(Char::isLetter) && it.all { c -> c.isLetterOrDigit() || c == ' ' || c == '-' || c == '\'' }
    }
    fun commandAfter(text: String, phrase: String): String? {
        val input = normalize(text)
        val configured = normalize(phrase)
        val candidates = if (configured.equals(DEFAULT, ignoreCase = true)) {
            listOf(configured, "Hey AriSoft", "Hi AriSoft", "Ciao AriSoft", "Hola AriSoft", "Salut AriSoft", "Hallo AriSoft", "AriSoft")
        } else listOf(configured)
        val prefix = candidates.firstOrNull { candidate ->
            input.startsWith(candidate, ignoreCase = true) &&
                (input.length == candidate.length || input[candidate.length] in " ,.!?:;-")
        } ?: return null
        if (!valid(prefix) || !input.startsWith(prefix, ignoreCase = true)) return null
        val rest = input.drop(prefix.length)
        if (rest.isNotEmpty() && rest.first() !in " ,.!?:;-") return null
        return rest.trimStart(' ', ',', '.', '!', '?', ':', ';', '-').trim()
    }
}
