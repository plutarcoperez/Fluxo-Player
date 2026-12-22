package com.ppf.fluxo.ui.util

/** Formatea una duración en milisegundos como "m:ss" (por ejemplo, 3:07). */
fun formatDuration(durationMillis: Long): String {
    val totalSeconds = durationMillis.coerceAtLeast(0L) / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
