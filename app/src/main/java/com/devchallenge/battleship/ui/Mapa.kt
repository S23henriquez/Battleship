package com.devchallenge.battleship.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devchallenge.battleship.data.Isla
import com.devchallenge.battleship.data.Zona

/** Filas del mapa (siempre 16). Las columnas son 8 (2 jugadores) o 16 (3-4 jugadores). */
const val FILAS_MAPA = 16

private val AguaClara = Color(0xFF8FD3F4)
private val LineaAgua = Color(0x66FFFFFF)
private val ArenaIsla = Color(0xFFF4D58D)
private val BordeIsla = Color(0xFFB07D2B)
private val Palmera = Color(0xFF2E9E4F)

/** Columnas con letra (A, B, C...) y filas con número (1, 2, 3...), como el Battleship clásico. */
fun letraColumna(x: Int): String = ('A' + x).toString()
fun numeroFila(y: Int): String = (y + 1).toString()

fun describirZona(z: Zona): String =
    "columnas ${letraColumna(z.x0)} a ${letraColumna(z.x1)}, filas ${numeroFila(z.y0)} a ${numeroFila(z.y1)}"

// ---------------------------------------------------------------
// PANTALLA DEL MAPA (fase 2: solo se muestra; los barcos llegan en la fase 3)
// ---------------------------------------------------------------

@Composable
fun PantallaMapa(estado: EstadoUi, vm: SalaViewModel) {
    val miColor = estado.yo?.color?.let { colorDesdeHex(it) } ?: Color.White

    FondoMar {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "¡Al agua!",
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                modifier = Modifier.semantics { heading() }
            )

            TarjetaCartoon {
                val zona = estado.miZona
                Text(
                    if (zona != null) "Tu zona: ${describirZona(zona)}" else "Cargando tu zona…",
                    fontWeight = FontWeight.Bold, color = Tinta
                )
                Text(
                    if (estado.sala?.nJugadores == 2)
                        "Aquí colocarás tus barcos. Tu rival está en la otra mitad del mapa: ¡encuentra sus barcos antes de que encuentre los tuyos!"
                    else
                        "Aquí colocarás tus barcos. Los demás no saben dónde está tu zona… ni cuáles son mar abierto.",
                    color = Tinta
                )
            }

            TarjetaCartoon {
                Tablero(
                    islas = estado.islas,
                    miZona = estado.miZona,
                    miColor = miColor,
                    columnas = estado.sala?.ancho ?: 16
                )
                LeyendaMapa(miColor)
            }

            TarjetaCartoon {
                Text("Orden de turnos", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
                    modifier = Modifier.semantics { heading() })
                estado.ordenTurnos.forEach { j ->
                    val soyYo = j.uid == estado.miUid
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics(mergeDescendants = true) {
                                contentDescription = "Turno ${j.ordenTurno}: ${j.nickname}" + if (soyYo) ", eres tú" else ""
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${j.ordenTurno}.", fontWeight = FontWeight.Bold, color = Tinta, fontSize = 18.sp)
                        Spacer(Modifier.size(8.dp))
                        Text(iconoJugador(j.numero), color = colorDesdeHex(j.color), fontSize = 20.sp)
                        Spacer(Modifier.size(8.dp))
                        Text(j.nickname + if (soyYo) " (tú)" else "", color = Tinta, fontSize = 17.sp)
                    }
                }
            }

            val terminada = estado.sala?.estado == "terminada"
            val eliminado = estado.yo?.eliminado == true

            when {
                // La partida ha acabado (por ejemplo, porque los demás abandonaron)
                terminada -> {
                    val ganador = estado.jugadores.firstOrNull { it.uid == estado.sala?.ganador }
                    TarjetaCartoon(Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                        Text("🏆 Partida terminada", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Tinta)
                        Text(
                            when {
                                ganador == null -> "No hay ganador."
                                ganador.uid == estado.miUid -> "¡Has ganado! Los demás jugadores han abandonado."
                                else -> "Gana ${ganador.nickname}."
                            },
                            color = Tinta
                        )
                        BotonCartoon("Volver al inicio", vm::volverAlInicio)
                    }
                }
                // Yo estoy eliminado pero los demás siguen jugando
                eliminado -> {
                    TarjetaCartoon {
                        Text("Estás fuera de la partida", fontWeight = FontWeight.Bold, color = Tinta)
                        BotonCartoon("Volver al inicio", vm::volverAlInicio)
                    }
                }
                // Partida en marcha
                else -> {
                    Text(
                        "Fase 3: aquí aparecerá la colocación de barcos",
                        color = Color.White, textAlign = TextAlign.Center
                    )
                    BotonAbandonar(onConfirmar = vm::salirSala, ocupado = estado.ocupado)
                }
            }

            MensajeError(estado.error, vm::cerrarError)
        }
    }
}

/** Botón de abandonar con confirmación: abandonar te deja eliminado y no se puede deshacer. */
@Composable
fun BotonAbandonar(onConfirmar: () -> Unit, ocupado: Boolean) {
    var preguntando by remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = { preguntando = true },
        enabled = !ocupado,
        modifier = Modifier.heightIn(min = 48.dp)
    ) { Text("Abandonar partida", color = Color.White) }

    if (preguntando) {
        AlertDialog(
            onDismissRequest = { preguntando = false },
            title = { Text("¿Abandonar la partida?") },
            text = { Text("Quedarás eliminado y tus barcos contarán como hundidos. No podrás volver a esta partida.") },
            confirmButton = {
                TextButton(
                    onClick = { preguntando = false; onConfirmar() },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Abandonar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { preguntando = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Seguir jugando") }
            }
        )
    }
}

// ---------------------------------------------------------------
// TABLERO (8x16 o 16x16) con coordenadas, islas y la zona propia resaltada
// ---------------------------------------------------------------

@Composable
fun Tablero(islas: List<Isla>, miZona: Zona?, miColor: Color, columnas: Int) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Columnas + 1 para los números de fila. Con 8 columnas las casillas salen más grandes,
        // pero las limitamos para que el mapa no sea larguísimo.
        val casilla = minOf(maxWidth / (columnas + 1), 40.dp)
        val tamTexto = (casilla.value * 0.42f).coerceAtMost(14f).sp

        val descripcion = buildString {
            append("Mapa de $columnas columnas por $FILAS_MAPA filas con ${contarIslas(islas)} islas.")
            if (miZona != null) append(" Tu zona: ${describirZona(miZona)}.")
        }

        Column {
            // Fila de letras
            Row {
                Spacer(Modifier.size(casilla))
                repeat(columnas) { x ->
                    Box(Modifier.size(casilla), contentAlignment = Alignment.Center) {
                        Text(letraColumna(x), fontSize = tamTexto, color = Tinta, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row {
                // Columna de números
                Column {
                    repeat(FILAS_MAPA) { y ->
                        Box(Modifier.size(casilla), contentAlignment = Alignment.Center) {
                            Text(numeroFila(y), fontSize = tamTexto, color = Tinta, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Canvas(
                    Modifier
                        .size(width = casilla * columnas, height = casilla * FILAS_MAPA)
                        .semantics { contentDescription = descripcion }
                ) {
                    val c = size.width / columnas

                    // Agua
                    drawRect(AguaClara)

                    // Mi zona: color del jugador suave + borde grueso
                    miZona?.let { z ->
                        val origen = Offset(z.x0 * c, z.y0 * c)
                        val tam = Size((z.x1 - z.x0 + 1) * c, (z.y1 - z.y0 + 1) * c)
                        drawRect(miColor.copy(alpha = 0.30f), topLeft = origen, size = tam)
                        drawRect(miColor, topLeft = origen, size = tam, style = Stroke(width = c * 0.15f))
                    }

                    // Cuadrícula
                    for (i in 0..columnas) {
                        drawLine(LineaAgua, Offset(i * c, 0f), Offset(i * c, size.height), strokeWidth = 1f)
                    }
                    for (i in 0..FILAS_MAPA) {
                        drawLine(LineaAgua, Offset(0f, i * c), Offset(size.width, i * c), strokeWidth = 1f)
                    }

                    // Islas: arena redondeada con una "palmera" (estilo cartoon)
                    islas.forEach { isla ->
                        val m = c * 0.08f
                        val tl = Offset(isla.x * c + m, isla.y * c + m)
                        val s = Size(c - 2 * m, c - 2 * m)
                        drawRoundRect(ArenaIsla, topLeft = tl, size = s, cornerRadius = CornerRadius(c * 0.3f))
                        drawRoundRect(BordeIsla, topLeft = tl, size = s, cornerRadius = CornerRadius(c * 0.3f),
                            style = Stroke(width = c * 0.08f))
                        drawCircle(Palmera, radius = c * 0.18f, center = Offset(isla.x * c + c * 0.62f, isla.y * c + c * 0.38f))
                    }

                    // Borde exterior grueso
                    drawRect(Tinta, style = Stroke(width = c * 0.12f))
                }
            }
        }
    }
}

/** Las islas de 2 casillas cuentan como una: agrupamos casillas vecinas. */
private fun contarIslas(islas: List<Isla>): Int {
    val pendientes = islas.toMutableSet()
    var grupos = 0
    while (pendientes.isNotEmpty()) {
        val a = pendientes.first()
        pendientes.remove(a)
        pendientes.removeAll { (it.x == a.x && kotlin.math.abs(it.y - a.y) == 1) || (it.y == a.y && kotlin.math.abs(it.x - a.x) == 1) }
        grupos++
    }
    return grupos
}

@Composable
fun LeyendaMapa(miColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp)) {
            drawRect(miColor.copy(alpha = 0.3f))
            drawRect(miColor, style = Stroke(width = 4f))
        }
        Spacer(Modifier.size(6.dp))
        Text("Tu zona", color = Tinta, fontSize = 14.sp)
        Spacer(Modifier.size(16.dp))
        Canvas(Modifier.size(18.dp)) {
            drawRoundRect(ArenaIsla, cornerRadius = CornerRadius(6f))
            drawCircle(Palmera, radius = size.width * 0.2f)
        }
        Spacer(Modifier.size(6.dp))
        Text("Isla (no se puede poner barcos)", color = Tinta, fontSize = 14.sp)
    }
}
