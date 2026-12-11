package com.devchallenge.battleship.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.devchallenge.battleship.data.BarcoColocado
import com.devchallenge.battleship.data.Disparo
import com.devchallenge.battleship.data.Isla
import com.devchallenge.battleship.data.Zona
import com.devchallenge.battleship.data.nombreBarco
import com.devchallenge.battleship.data.nombreCasilla

// ---------------------------------------------------------------
// FASE 6: ACCESIBILIDAD SIN NADA VISIBLE
// Con TalkBack activado, cada casilla del mapa es un elemento que se puede recorrer
// deslizando el dedo ("C7, agua") y pulsar con doble toque. Sin TalkBack no se crea nada:
// el mapa se ve y se toca exactamente igual.
// ---------------------------------------------------------------

/** Lo que se puede hacer en el mapa con TalkBack. Todo null = el mapa solo se lee. */
class AccesoMapa(
    val disparar: ((Int, Int) -> Unit)? = null,          // batalla: doble toque = disparar ahí
    val elegido: Int? = null,                             // colocación: barco elegido para mover
    val elegir: ((Int?) -> Unit)? = null,
    val girar: ((Int) -> Unit)? = null,
    val moverAqui: ((Int, Int, Int) -> Unit)? = null      // (índice del barco, x, y)
)

/** Capa invisible encima del mapa: una casilla accesible por cada casilla dibujada. */
@Composable
fun CapaAccesible(
    acceso: AccesoMapa,
    columnas: Int,
    filas: Int,
    casilla: Dp,
    islas: List<Isla>,
    miZona: Zona?,
    barcos: List<BarcoColocado>,
    pecios: List<BarcoColocado>,
    disparos: List<Disparo>
) {
    Column {
        repeat(filas) { y ->
            Row {
                repeat(columnas) { x ->
                    val indiceBarco = barcos.indexOfFirst { it.ocupa(x, y) }
                    val barco = barcos.getOrNull(indiceBarco)
                    val disparo = disparos.firstOrNull { it.x == x && it.y == y }
                    val enMiZona = miZona?.contiene(x, y) == true
                    val esIsla = islas.any { it.x == x && it.y == y }

                    // Lo que lee TalkBack: "C7, tu zona, tu fragata (vertical), tocado"
                    val texto = buildString {
                        append(nombreCasilla(x, y))
                        if (enMiZona) append(", tu zona")
                        when {
                            esIsla -> append(", isla")
                            barco != null -> {
                                append(", tu ${nombreBarco(barco.tamano).substringAfter(' ')} ")
                                append(if (barco.horizontal) "(horizontal)" else "(vertical)")
                                if (indiceBarco == acceso.elegido) append(", elegido para mover")
                            }
                            pecios.any { it.ocupa(x, y) } -> append(", barco hundido")
                        }
                        when (disparo?.resultado) {
                            "agua" -> append(", agua")
                            "tocado" -> append(", tocado")
                            "hundido" -> append(", hundido")
                            null -> if (!esIsla && barco == null) append(", libre")
                        }
                    }

                    // Doble toque y menú de acciones, según la fase
                    val elegido = acceso.elegido
                    val disparar = acceso.disparar
                    val elegir = acceso.elegir
                    val moverAqui = acceso.moverAqui
                    val opcion: Pair<String?, (() -> Unit)?> = when {
                        disparar != null && !enMiZona && !esIsla && disparo == null ->
                            "disparar" to { disparar(x, y) }
                        elegir != null && barco != null ->
                            "elegir para mover" to { elegir(indiceBarco) }
                        moverAqui != null && elegido != null && enMiZona && barco == null && !esIsla ->
                            "mover aquí el barco elegido" to {
                                moverAqui(elegido, x, y)
                                elegir?.invoke(null)
                                Unit
                            }
                        else -> null to null
                    }
                    val (etiqueta, accion) = opcion
                    val girar = acceso.girar
                    val acciones = if (girar != null && barco != null) {
                        listOf(CustomAccessibilityAction("Girar") { girar(indiceBarco); true })
                    } else emptyList()

                    Box(
                        Modifier
                            .size(casilla)
                            .semantics {
                                contentDescription = texto
                                if (accion != null) onClick(label = etiqueta) { accion(); true }
                                if (acciones.isNotEmpty()) customActions = acciones
                            }
                    )
                }
            }
        }
    }
}