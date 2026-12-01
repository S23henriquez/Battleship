package com.devchallenge.battleship.data

import kotlin.random.Random

/** Un barco de la flota que todavía no está en el mapa (en la "bandeja"). */
data class PiezaFlota(val tamano: Int, val diseno: String)

/** Un barco ya puesto en el mapa: empieza en (x, y) y ocupa "tamano" casillas. */
data class BarcoColocado(
    val tamano: Int,
    val diseno: String,
    val x: Int,
    val y: Int,
    val horizontal: Boolean
) {
    fun celdas(): List<Pair<Int, Int>> =
        (0 until tamano).map { i -> if (horizontal) (x + i) to y else x to (y + i) }

    fun ocupa(cx: Int, cy: Int) = celdas().any { it.first == cx && it.second == cy }

    val pieza: PiezaFlota get() = PiezaFlota(tamano, diseno)
}

fun Barco.comoColocado() = BarcoColocado(tamano, diseno, x, y, horizontal)

/**
 * Reglas de colocación. Son LAS MISMAS que comprueba el servidor (private.motivo_no_cabe):
 * aquí sirven para avisar al momento al tocar una casilla, pero quien decide es el servidor.
 */
object ReglasColocacion {

    /** Flota de 4 barcos (4, 3, 2, 2). Para los de 4 y 3 se sortea uno de los dos diseños. */
    fun flotaInicial(r: Random = Random): List<PiezaFlota> = listOf(
        PiezaFlota(4, if (r.nextBoolean()) "4a" else "4b"),
        PiezaFlota(3, if (r.nextBoolean()) "3a" else "3b"),
        PiezaFlota(2, "2a"),
        PiezaFlota(2, "2b")
    )

    /** Devuelve null si el barco cabe; si no, el motivo (el mismo texto que da el servidor). */
    fun motivoNoCabe(b: BarcoColocado, otros: List<BarcoColocado>, zona: Zona, islas: List<Isla>): String? {
        val celdas = b.celdas()
        if (celdas.any { !zona.contiene(it.first, it.second) }) {
            return "El barco se sale de tu zona"
        }
        val casillasIsla = islas.map { it.x to it.y }.toSet()
        if (celdas.any { it in casillasIsla }) {
            return "No se puede poner un barco encima de una isla"
        }
        // Contacto con mis otros barcos (regla decidida el 01/12):
        //   pueden estar pegados de cualquier forma; solo no pueden solaparse
        val ocupadas = otros.flatMap { it.celdas() }.toSet()
        if (celdas.any { it in ocupadas }) {
            return "Ese sitio ya lo ocupa otro barco"
        }
        return null
    }

    /** Coloca todas las piezas al azar respetando las reglas. Null si no lo consigue (muy raro). */
    fun aleatorio(piezas: List<PiezaFlota>, zona: Zona, islas: List<Isla>, r: Random = Random): List<BarcoColocado>? {
        repeat(50) {
            val resultado = mutableListOf<BarcoColocado>()
            var completa = true
            for (p in piezas.sortedByDescending { it.tamano }) {      // primero los grandes: es más fácil
                var puesto: BarcoColocado? = null
                var intentos = 0
                while (puesto == null && intentos < 300) {
                    intentos++
                    val b = BarcoColocado(
                        p.tamano, p.diseno,
                        zona.x0 + r.nextInt(zona.x1 - zona.x0 + 1),
                        zona.y0 + r.nextInt(zona.y1 - zona.y0 + 1),
                        r.nextBoolean()
                    )
                    if (motivoNoCabe(b, resultado, zona, islas) == null) puesto = b
                }
                if (puesto == null) { completa = false; break }
                resultado.add(puesto)
            }
            if (completa) return resultado
        }
        return null
    }
}
