package com.devchallenge.battleship.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devchallenge.battleship.data.BarcoColocado
import com.devchallenge.battleship.data.Isla
import com.devchallenge.battleship.data.PiezaFlota
import com.devchallenge.battleship.data.Zona
import com.devchallenge.battleship.data.comoColocado
import com.devchallenge.battleship.data.instanteMillis
import kotlinx.coroutines.delay

/** Tiempo para colocar los barcos (tiene que coincidir con cerrar_colocacion en el SQL). */
const val SEGUNDOS_COLOCACION = 180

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
// PANTALLA DEL MAPA: colocación de barcos (fase 3) y estado de la partida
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
                        "Tu rival está en la otra mitad del mapa: ¡encuentra sus barcos antes de que encuentre los tuyos!"
                    else
                        "Los demás no saben dónde está tu zona… ni cuáles son mar abierto.",
                    color = Tinta
                )
                if (estado.colocando && !estado.yoListo) {
                    Temporizador(estado.sala?.turnoInicio, SEGUNDOS_COLOCACION, vm::tiempoAgotado)
                    Text(
                        "Toca un barco de la bandeja (abajo) para ponerlo en tu zona. " +
                            "Arrástralo para moverlo: sombra verde = cabe, roja = no cabe. " +
                            "Tócalo para girarlo (horizontal o vertical). Sácalo de tu zona para devolverlo a la bandeja. " +
                            "Pueden ir pegados, pero no encima de otro barco ni de una isla.",
                        color = Tinta, fontSize = 14.sp
                    )
                }
            }

            TarjetaCartoon {
                val colocandoYo = estado.colocando && !estado.yoListo
                Tablero(
                    islas = estado.islas,
                    miZona = estado.miZona,
                    miColor = miColor,
                    columnas = estado.sala?.ancho ?: 16,
                    barcos = if (colocandoYo) estado.colocados else estado.misBarcos.map { it.comoColocado() },
                    flota = estado.flota.id,
                    onTocar = if (colocandoYo) vm::tocarCasilla else null,
                    onSoltar = if (colocandoYo) vm::moverBarco else null,
                    cabe = vm::cabeEn
                )
                LeyendaMapa(miColor)
            }

            if (estado.colocando && !estado.yoListo) {
                PanelColocacion(estado, vm)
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
                    if (estado.colocando && estado.yoListo) {
                        TarjetaCartoon(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                            Text("¡Flota lista!", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Tinta)
                            Text("Esperando a los demás: ${estado.listos} de ${estado.vivos.size} listos", color = Tinta)
                            Temporizador(estado.sala?.turnoInicio, SEGUNDOS_COLOCACION, vm::tiempoAgotado)
                        }
                    }
                    if (estado.sala?.estado == "jugando") {
                        val turno = estado.jugadorTurno
                        TarjetaCartoon(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                            Text("⚔ ¡Empieza la batalla!", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Tinta)
                            Text(
                                when {
                                    turno == null -> ""
                                    turno.uid == estado.miUid -> "Te toca disparar (los disparos llegan en la fase 4)"
                                    else -> "Turno de ${turno.nickname}"
                                },
                                color = Tinta
                            )
                        }
                    }
                    BotonAbandonar(onConfirmar = vm::salirSala, ocupado = estado.ocupado)
                }
            }

            MensajeError(estado.error, vm::cerrarError)
        }
    }
}

// ---------------------------------------------------------------
// FASE 3: temporizador y panel de colocación
// ---------------------------------------------------------------

/** Cuenta atrás calculada desde turno_inicio del servidor. Al llegar a 0 avisa (y reintenta cada 3 s). */
@Composable
fun Temporizador(turnoInicio: String?, duracion: Int, onAgotado: () -> Unit) {
    var restantes by remember(turnoInicio) { mutableIntStateOf(duracion) }
    LaunchedEffect(turnoInicio) {
        val inicio = turnoInicio?.let { instanteMillis(it) } ?: System.currentTimeMillis()
        while (true) {
            restantes = (duracion - (System.currentTimeMillis() - inicio) / 1000).toInt().coerceIn(0, duracion)
            if (restantes == 0) {
                onAgotado()
                delay(3000)
            } else {
                delay(500)
            }
        }
    }
    val urgente = restantes <= 10
    Text(
        "⏱ %d:%02d".format(restantes / 60, restantes % 60),
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        color = if (urgente) Color(0xFFC1121F) else Tinta,
        modifier = Modifier.semantics {
            contentDescription = if (restantes >= 60) "Quedan ${restantes / 60} minutos y ${restantes % 60} segundos"
            else "Quedan $restantes segundos"
        }
    )
}

@Composable
fun PanelColocacion(estado: EstadoUi, vm: SalaViewModel) {
    TarjetaCartoon {
        Text(
            if (estado.bandeja.isEmpty()) "¡Todos colocados!" else "Tus barcos por colocar",
            fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
            modifier = Modifier.semantics { heading() }
        )

        estado.bandeja.forEachIndexed { i, pieza ->
            PiezaBandeja(
                pieza = pieza,
                flota = estado.flota.id,
                seleccionada = false,
                onClick = { vm.colocarPieza(i) }
            )
        }

        OutlinedButton(
            onClick = vm::colocarAleatorio,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("🎲 Colocar todos al azar", color = Tinta) }
        if (estado.colocados.isNotEmpty()) {
            OutlinedButton(
                onClick = vm::quitarTodos,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("Quitar todos", color = Tinta) }
        }
        BotonCartoon(
            "¡Listo!",
            vm::confirmarFlota,
            enabled = estado.colocados.size == 4 && !estado.ocupado,
            color = Color(0xFF7BD389)
        )
    }
}

/** Un barco de la bandeja: se ve el sprite real de tu flota. */
@Composable
fun PiezaBandeja(pieza: PiezaFlota, flota: String, seleccionada: Boolean, onClick: () -> Unit) {
    val forma = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (seleccionada) Color(0xFFFFE8A3) else Color.Transparent, forma)
            .border(if (seleccionada) 3.dp else 1.dp, if (seleccionada) Tinta else Tinta.copy(alpha = 0.3f), forma)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "Barco de ${pieza.tamano} casillas. Toca para ponerlo en el mapa"
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(spriteBarco(flota, pieza.diseno)),
            contentDescription = null,
            modifier = Modifier.width((pieza.tamano * 28).dp).heightIn(max = 28.dp)
        )
        Spacer(Modifier.size(12.dp))
        Text("${pieza.tamano} casillas  ➜ al mapa", color = Tinta, fontWeight = if (seleccionada) FontWeight.Bold else FontWeight.Normal)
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
fun Tablero(
    islas: List<Isla>,
    miZona: Zona?,
    miColor: Color,
    columnas: Int,
    barcos: List<BarcoColocado> = emptyList(),
    flota: String = "pirata",
    onTocar: ((Int, Int) -> Unit)? = null,
    onSoltar: ((Int, Int, Int) -> Unit)? = null,          // (índice del barco, x, y)
    cabe: (Int, BarcoColocado) -> Boolean = { _, _ -> true }
) {
    // Barco que se está arrastrando: índice y casilla donde quedaría si lo soltaras ahora
    var arrastre by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }

    // Los sprites se cargan aquí (fuera del Canvas), uno por barco
    val pinturas = barcos.map { painterResource(spriteBarco(flota, it.diseno)) }

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Columnas + 1 para los números de fila. Con 8 columnas las casillas salen más grandes,
        // pero las limitamos para que el mapa no sea larguísimo.
        val casilla = minOf(maxWidth / (columnas + 1), 40.dp)
        val tamTexto = (casilla.value * 0.42f).coerceAtMost(14f).sp

        val descripcion = buildString {
            append("Mapa de $columnas columnas por $FILAS_MAPA filas con ${contarIslas(islas)} islas.")
            if (miZona != null) append(" Tu zona: ${describirZona(miZona)}.")
            if (barcos.isNotEmpty()) append(" Tienes ${barcos.size} barcos colocados.")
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
                val toques = if (onTocar != null) {
                    Modifier.pointerInput(columnas, onTocar) {
                        detectTapGestures { punto ->
                            val c = size.width.toFloat() / columnas
                            val x = (punto.x / c).toInt()
                            val y = (punto.y / c).toInt()
                            if (x in 0 until columnas && y in 0 until FILAS_MAPA) onTocar(x, y)
                        }
                    }
                } else Modifier
                // Arrastrar: solo empieza si el dedo baja ENCIMA de un barco; si no, la pantalla se desplaza normal
                val arrastrar = if (onSoltar != null) {
                    Modifier.pointerInput(columnas, barcos) {
                        awaitEachGesture {
                            val abajo = awaitFirstDown(requireUnconsumed = false)
                            val c = size.width.toFloat() / columnas
                            val cx = (abajo.position.x / c).toInt()
                            val cy = (abajo.position.y / c).toInt()
                            val indice = barcos.indexOfFirst { it.ocupa(cx, cy) }
                            if (indice < 0) return@awaitEachGesture
                            val barco = barcos[indice]
                            // Por qué casilla del barco lo he agarrado (para que no "salte" al moverlo)
                            val agarreX = cx - barco.x
                            val agarreY = cy - barco.y
                            // Si no supera el umbral de movimiento, es un toque (lo gestiona detectTapGestures)
                            val inicio = awaitTouchSlopOrCancellation(abajo.id) { cambio, _ -> cambio.consume() }
                                ?: return@awaitEachGesture
                            // El barco se dibuja un poco por encima del dedo para que el dedo no lo tape
                            fun destino(p: Offset): Triple<Int, Int, Int> = Triple(
                                indice,
                                kotlin.math.floor(p.x / c).toInt() - agarreX,
                                kotlin.math.floor((p.y - c * 0.8f) / c).toInt() - agarreY
                            )
                            arrastre = destino(inicio.position)
                            val terminado = drag(inicio.id) { cambio ->
                                cambio.consume()
                                arrastre = destino(cambio.position)
                            }
                            val final = arrastre
                            arrastre = null
                            if (terminado && final != null) onSoltar(final.first, final.second, final.third)
                        }
                    }
                } else Modifier
                Canvas(
                    Modifier
                        .size(width = casilla * columnas, height = casilla * FILAS_MAPA)
                        .then(arrastrar)
                        .then(toques)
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

                    // Barcos: el sprite se dibuja en horizontal; los verticales se giran 90°
                    fun dibujarBarco(i: Int, b: BarcoColocado, alfa: Float) {
                        val largo = Size(b.tamano * c, c)
                        translate(left = b.x * c, top = b.y * c) {
                            if (b.horizontal) {
                                with(pinturas[i]) { draw(largo, alpha = alfa) }
                            } else {
                                translate(left = c) {
                                    rotate(90f, pivot = Offset.Zero) {
                                        with(pinturas[i]) { draw(largo, alpha = alfa) }
                                    }
                                }
                            }
                        }
                    }
                    val enArrastre = arrastre
                    barcos.forEachIndexed { i, b ->
                        // El que se arrastra se queda medio transparente en su sitio original
                        dibujarBarco(i, b, if (enArrastre?.first == i) 0.3f else 1f)
                    }
                    // Sombra: verde si cabe, roja si no; encima, el barco donde quedaría
                    if (enArrastre != null && enArrastre.first in barcos.indices) {
                        val (i, ax, ay) = enArrastre
                        val candidato = barcos[i].copy(x = ax, y = ay)
                        val ok = cabe(i, candidato)
                        val sombra = if (ok) Color(0xFF2ECC71) else Color(0xFFE74C3C)
                        candidato.celdas().forEach { (x, y) ->
                            drawRoundRect(
                                sombra.copy(alpha = 0.45f),
                                topLeft = Offset(x * c, y * c),
                                size = Size(c, c),
                                cornerRadius = CornerRadius(c * 0.2f)
                            )
                        }
                        dibujarBarco(i, candidato, 0.85f)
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
