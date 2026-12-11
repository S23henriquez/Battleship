package com.devchallenge.battleship.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devchallenge.battleship.data.ReglasDisparo
import com.devchallenge.battleship.data.nombreBarco
import com.devchallenge.battleship.data.nombreCasilla

// ---------------------------------------------------------------
// FASE 6: ACCESIBILIDAD
// Todo lo que se hace tocando o arrastrando el mapa también se puede hacer con botones:
// sirve con TalkBack (lector de pantalla) y cuando las casillas son pequeñas (3-4 jugadores).
// La casilla elegida se marca en el mapa con un recuadro blanco.
// ---------------------------------------------------------------

/** Una fila "Columna  ◀  C  ▶". Cada botón mide 48 dp como mínimo, como pide Android. */
@Composable
private fun Paso(
    etiqueta: String,
    valor: String,
    puedeBajar: Boolean,
    puedeSubir: Boolean,
    onBajar: () -> Unit,
    onSubir: () -> Unit,
    valorLeido: String = valor          // lo que lee TalkBack, si no es igual que lo que se ve
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, color = Tinta, fontSize = 16.sp, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = onBajar,
            enabled = puedeBajar,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(52.dp).semantics { contentDescription = "$etiqueta anterior" }
        ) { Text("◀", color = Tinta, fontSize = 18.sp) }
        Text(
            valor,
            color = Tinta,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .width(56.dp)
                .semantics {
                    contentDescription = "$etiqueta $valorLeido"
                    liveRegion = LiveRegionMode.Polite   // TalkBack dice el valor nuevo al cambiarlo
                }
        )
        OutlinedButton(
            onClick = onSubir,
            enabled = puedeSubir,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(52.dp).semantics { contentDescription = "$etiqueta siguiente" }
        ) { Text("▶", color = Tinta, fontSize = 18.sp) }
    }
}

/** Elegir una casilla con dos selectores: columna (letra) y fila (número). */
@Composable
fun SelectorCasilla(
    casilla: Pair<Int, Int>,
    columnas: IntRange,
    filas: IntRange,
    onCambio: (Pair<Int, Int>) -> Unit
) {
    val (x, y) = casilla
    Paso("Columna", letraColumna(x), x > columnas.first, x < columnas.last,
        { onCambio((x - 1) to y) }, { onCambio((x + 1) to y) })
    Paso("Fila", numeroFila(y), y > filas.first, y < filas.last,
        { onCambio(x to (y - 1)) }, { onCambio(x to (y + 1)) })
}

/**
 * Disparar con botones. Avisa ANTES de disparar si la casilla no vale
 * (tu zona, isla, ya disparada...), con las mismas reglas que el servidor.
 */
@Composable
fun PanelDisparo(
    estado: EstadoUi,
    vm: SalaViewModel,
    marcada: Pair<Int, Int>?,
    onMarcar: (Pair<Int, Int>?) -> Unit
) {
    val sala = estado.sala ?: return
    val columnas = 0 until sala.ancho
    val filas = 0 until FILAS_MAPA

    // Al empezar, la primera casilla fuera de tu zona que no sea isla
    LaunchedEffect(sala.id, marcada == null) {
        if (marcada == null) {
            val primera = filas.asSequence()
                .flatMap { y -> columnas.asSequence().map { x -> x to y } }
                .firstOrNull { (x, y) ->
                    ReglasDisparo.motivoNoDisparo(x, y, sala.ancho, FILAS_MAPA, estado.miZona,
                        estado.islas, estado.disparos, estado.hundidosAjenos) == null
                }
            onMarcar(primera ?: (0 to 0))
        }
    }
    val (x, y) = marcada ?: return

    TarjetaCartoon {
        Text("Disparar con botones", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
            modifier = Modifier.semantics { heading() })
        Text("Elige la casilla con las flechas. Útil con TalkBack o si las casillas son pequeñas. " +
            "La casilla elegida se marca en el mapa con un recuadro blanco.",
            color = Tinta, fontSize = 14.sp)

        SelectorCasilla(marcada, columnas, filas, onMarcar)

        val motivo = ReglasDisparo.motivoNoDisparo(x, y, sala.ancho, FILAS_MAPA, estado.miZona,
            estado.islas, estado.disparos, estado.hundidosAjenos)
        val (texto, color) = when {
            motivo != null -> "✖ $motivo" to Color(0xFFC1121F)
            !estado.esMiTurno -> "Casilla libre. Espera a que sea tu turno." to Tinta
            else -> "✔ Casilla libre: puedes disparar" to Color(0xFF1B7A3D)
        }
        Text(texto, color = color, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

        BotonCartoon(
            "🎯 Disparar a ${nombreCasilla(x, y)}",
            { vm.disparar(x, y) },
            enabled = estado.esMiTurno && motivo == null && !estado.disparando
        )
    }
}

/**
 * Colocar sin arrastrar: elegir un barco ya puesto, elegir dónde empieza y pulsar "Mover aquí";
 * "Girar" lo cambia entre horizontal y vertical. Los barcos se ponen con la bandeja o al azar.
 */
@Composable
fun PanelMoverBarco(
    estado: EstadoUi,
    vm: SalaViewModel,
    barcoElegido: Int,
    onElegirBarco: (Int) -> Unit,
    marcada: Pair<Int, Int>?,
    onMarcar: (Pair<Int, Int>?) -> Unit
) {
    val zona = estado.miZona ?: return
    if (estado.colocados.isEmpty()) return
    val indice = barcoElegido.coerceIn(estado.colocados.indices)
    val barco = estado.colocados[indice]

    // Al cambiar de barco, el selector salta a donde está ese barco
    LaunchedEffect(indice, barco.x, barco.y) { onMarcar(barco.x to barco.y) }
    val destino = marcada ?: (barco.x to barco.y)

    TarjetaCartoon {
        Text("Mover barcos con botones", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
            modifier = Modifier.semantics { heading() })
        Text("Sin arrastrar: elige el barco, la casilla donde empieza y pulsa \"Mover aquí\".",
            color = Tinta, fontSize = 14.sp)

        val nombre = nombreBarco(barco.tamano).replaceFirstChar { it.uppercase() }
        val orientacion = if (barco.horizontal) "horizontal" else "vertical"
        Paso(
            "Barco",
            "${indice + 1}/${estado.colocados.size}",
            indice > 0, indice < estado.colocados.lastIndex,
            { onElegirBarco(indice - 1) }, { onElegirBarco(indice + 1) },
            valorLeido = "${indice + 1} de ${estado.colocados.size}"
        )
        Text(
            "$nombre (${barco.tamano} casillas), en ${nombreCasilla(barco.x, barco.y)}, $orientacion",
            color = Tinta, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )

        SelectorCasilla(destino, zona.x0..zona.x1, zona.y0..zona.y1, onMarcar)

        val cabe = vm.cabeEn(indice, barco.copy(x = destino.first, y = destino.second))
        Text(
            if (cabe) "✔ Cabe en ${nombreCasilla(destino.first, destino.second)}"
            else "✖ No cabe en ${nombreCasilla(destino.first, destino.second)}",
            color = if (cabe) Color(0xFF1B7A3D) else Color(0xFFC1121F),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { vm.girarBarco(indice) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text("↻ Girar", color = Tinta) }
            OutlinedButton(
                onClick = { vm.moverBarcoA(indice, destino.first, destino.second) },
                enabled = cabe,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).padding(0.dp)
            ) { Text("Mover aquí", color = Tinta) }
        }
    }
}
