package com.devchallenge.battleship.data

/**
 * Reglas de la fase 4 que la app necesita para responder al momento.
 * El servidor vuelve a comprobarlo todo: esto solo sirve para no esperar
 * a la red cuando el disparo claramente no vale.
 */
object ReglasDisparo {

    /** Mismos motivos (y mismos textos) que la función disparar del SQL. Null = se puede disparar. */
    fun motivoNoDisparo(
        x: Int, y: Int,
        columnas: Int, filas: Int,
        miZona: Zona?,
        islas: List<Isla>,
        disparos: List<Disparo>,
        barcosHundidos: List<Barco>
    ): String? = when {
        x !in 0 until columnas || y !in 0 until filas -> "Esa casilla está fuera del mapa"
        miZona?.contiene(x, y) == true -> "No puedes disparar a tu propia zona"
        islas.any { it.x == x && it.y == y } -> "No se puede disparar a una isla"
        disparos.any { it.x == x && it.y == y } -> "Ya se ha disparado a esa casilla"
        barcosHundidos.any { it.comoColocado().ocupa(x, y) } -> "Ahí ya hay un barco hundido"
        else -> null
    }
}

/** Nombre del barco según su tamaño (para los avisos: "ha hundido la lancha de Roc"). */
fun nombreBarco(tamano: Int): String = when (tamano) {
    4 -> "el acorazado"
    3 -> "la fragata"
    else -> "la lancha"
}

/** "C7": letra de columna + número de fila, como en el tablero. */
fun nombreCasilla(x: Int, y: Int): String = "${'A' + x}${y + 1}"

/**
 * Texto de un disparo para el registro (y para TalkBack).
 * "Saul disparó a C7: agua" · "Has disparado a C7: ¡tocado!" · "Saul hundió la fragata de Roc en C7"
 */
fun textoDisparo(d: Disparo, jugadores: List<Jugador>, barcosVisibles: List<Barco>, miUid: String): String {
    val tirador = jugadores.firstOrNull { it.id == d.jugadorId }
    val quien = when {
        tirador == null -> "Alguien"
        tirador.uid == miUid -> "Tú"
        else -> tirador.nickname
    }
    val casilla = nombreCasilla(d.x, d.y)
    return when (d.resultado) {
        "hundido" -> {
            val barco = barcosVisibles.firstOrNull { it.hundido && it.comoColocado().ocupa(d.x, d.y) }
            val dueno = jugadores.firstOrNull { it.id == barco?.jugadorId }
            val deQuien = when {
                barco == null || dueno == null -> "un barco"
                dueno.uid == miUid -> "tu " + nombreBarco(barco.tamano).substringAfter(' ')
                else -> "${nombreBarco(barco.tamano)} de ${dueno.nickname}"
            }
            if (quien == "Tú") "Has hundido $deQuien en $casilla" else "$quien hundió $deQuien en $casilla"
        }
        "tocado" -> (if (quien == "Tú") "Has disparado" else "$quien disparó") + " a $casilla: ¡tocado!"
        else -> (if (quien == "Tú") "Has disparado" else "$quien disparó") + " a $casilla: agua"
    }
}
