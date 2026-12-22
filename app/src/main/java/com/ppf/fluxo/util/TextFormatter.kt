package com.ppf.fluxo.util

object TextFormatter {

    /**
     * Formato oración: Solo la primera letra de la primera palabra en mayúscula.
     * Ej: "angel of the morning" → "Angel of the morning"
     */
    fun toSentenceCase(text: String): String {
        if (text.isBlank()) return text
        return text.replaceFirstChar { it.uppercase() }
    }

    /**
     * Formato título: Cada palabra comienza con mayúscula.
     * Ej: "led zeppelin" → "Led Zeppelin"
     * Ej: "still crazy after all these years" → "Still Crazy After All These Years"
     */
    fun toTitleCase(text: String): String {
        if (text.isBlank()) return text
        return text.split(" ").joinToString(" ") { word ->
            if (word.isBlank()) word
            else word.replaceFirstChar { it.uppercase() }
        }
    }
}
