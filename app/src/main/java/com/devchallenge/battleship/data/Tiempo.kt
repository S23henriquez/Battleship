package com.devchallenge.battleship.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Convierte una fecha de Supabase ("2026-11-27T16:45:00.123456+00:00") a milisegundos.
 * No usamos java.time porque con minSdk 24 no está disponible en todos los móviles.
 */
fun instanteMillis(iso: String): Long? = try {
    val limpio = iso.trim().replace(' ', 'T').replace(Regex("\\.\\d+"), "")   // quitamos los decimales
    val base = limpio.substring(0, 19)                                         // yyyy-MM-ddTHH:mm:ss
    val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    var ms = formato.parse(base)!!.time
    // Desfase horario (normalmente +00:00, pero por si acaso)
    Regex("([+-])(\\d{2}):?(\\d{2})").find(limpio.substring(19))?.let { m ->
        val signo = if (m.groupValues[1] == "+") 1 else -1
        val minutos = m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()
        ms -= signo * minutos * 60_000L
    }
    ms
} catch (e: Exception) {
    null
}
