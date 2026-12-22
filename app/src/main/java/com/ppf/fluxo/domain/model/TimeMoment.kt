package com.ppf.fluxo.domain.model

import java.util.Calendar

/**
 * Momentos del día que usa el Modo Flujo para elegir qué música reproducir.
 * Cada momento cubre el rango [startHour, endHour); NIGHT cruza la medianoche (22:00–06:00).
 */
enum class TimeMoment(
    val displayName: String,
    val emoji: String,
    val startHour: Int,
    val endHour: Int
) {
    MORNING("Mañana", "🌅", 6, 11),
    NOON("Mediodía", "☀️", 11, 14),
    AFTERNOON("Tarde", "🌤️", 14, 18),
    EVENING("Noche", "🌆", 18, 22),
    NIGHT("Madrugada", "🌙", 22, 6);

    companion object {
        /** Devuelve el momento del día correspondiente a la hora local actual. */
        fun getCurrent(): TimeMoment {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return values().firstOrNull { moment ->
                if (moment == NIGHT) {
                    hour >= 22 || hour < 6
                } else {
                    hour >= moment.startHour && hour < moment.endHour
                }
            } ?: MORNING
        }
    }
}
