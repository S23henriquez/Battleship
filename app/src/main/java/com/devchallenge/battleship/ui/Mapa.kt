package com.devchallenge.battleship.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.devchallenge.battleship.R
import com.devchallenge.battleship.data.BarcoColocado
import com.devchallenge.battleship.data.Disparo
import com.devchallenge.battleship.data.Jugador
import com.devchallenge.battleship.data.ResultadoPartida
import com.devchallenge.battleship.data.nombreBarco
import com.devchallenge.battleship.data.nombreCasilla
import com.devchallenge.battleship.data.textoDisparo
import com.devchallenge.battleship.data.Isla
import com.devchallenge.battleship.data.PiezaFlota
import com.devchallenge.battleship.data.Zona
import com.devchallenge.battleship.data.comoColocado
import com.devchallenge.battleship.data.instanteMillis
import kotlinx.coroutines.delay

/** Tiempo para colocar los barcos (tiene que coincidir con cerrar_colocacion en el SQL). */
const val SEGUNDOS_COLOCACION = 180

/** Tiempo de cada turno (tiene que coincidir con saltar_turno en el SQL). */
const val SEGUNDOS_TURNO = 20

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
// PANTALLA DEL MAPA: colocación de barcos (fase 3) y batalla (fase 4)
// ---------------------------------------------------------------

@Composable
fun PantallaMapa(estado: EstadoUi, vm: SalaViewModel) {
    val miColor = estado.yo?.color?.let { colorDesdeHex(it) } ?: Color.White
    val contexto = LocalContext.current

    // Avisos cortos al tocar una casilla que no vale ("No es tu turno", "isla"...).
    // Un Toast se ve aunque estés abajo del todo del mapa, y TalkBack también lo lee.
    LaunchedEffect(estado.aviso) {
        estado.aviso?.let {
            Toast.makeText(contexto, it, Toast.LENGTH_SHORT).show()
            vm.avisoMostrado()
        }
    }

    // Cuando me dan a mí: vibración (corta si es tocado, larga si me hunden) y la barra parpadea en rojo.
    // Solo para disparos NUEVOS: al abrir la app (reconexión) no vibra por los disparos antiguos.
    val ultimo = estado.disparos.lastOrNull()
    var ultimoVisto by remember { mutableStateOf(ultimo?.id) }
    var alerta by remember { mutableStateOf(false) }
    LaunchedEffect(ultimo?.id) {
        if (ultimo == null || ultimo.id == ultimoVisto) return@LaunchedEffect
        ultimoVisto = ultimo.id
        val meDan = estado.miZona?.contiene(ultimo.x, ultimo.y) == true && ultimo.resultado != "agua"
        if (meDan) {
            if (ultimo.resultado == "hundido") {
                vibrar(contexto, longArrayOf(0, 300, 120, 300))
                alerta = true
                delay(1500)
                alerta = false
            } else {
                vibrar(contexto, longArrayOf(0, 120))
            }
        }
    }

    val combatiendo = estado.sala?.estado == "jugando" || estado.sala?.estado == "terminada"

    // Accesibilidad: casilla elegida con los botones (se marca en el mapa) y barco elegido para mover.
    // Se reinicia al cambiar de fase, para no arrastrar una casilla de tu zona a la batalla.
    var marcada by remember(estado.sala?.id, estado.sala?.estado) { mutableStateOf<Pair<Int, Int>?>(null) }
    var barcoElegido by remember(estado.sala?.id) { mutableStateOf(0) }

    // Cómo jugar / Ajustes, también desde dentro de la partida
    var verComoJugar by remember { mutableStateOf(false) }
    var verAjustes by remember { mutableStateOf(false) }
    if (verComoJugar) DialogoComoJugar { verComoJugar = false }
    if (verAjustes) DialogoAjustes(estado, vm) { verAjustes = false }
    val botones = usarControlesBotones(estado)

    FondoMar {
      Column(
          Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Arriba, fijo (no se va con el scroll): de quién es el turno, o quién ha ganado
        when (estado.sala?.estado) {
            "jugando" -> BarraTurno(estado, vm, alerta)
            "terminada" -> CartelFinal(estado, vm)
        }

        // El resto se desplaza. Medimos el alto que queda para que el mapa quepa entero en la batalla.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val altoDisponible = maxHeight
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (combatiendo) {
                    // Partida acabada: la clasificación va antes que el mapa
                    if (estado.sala?.estado == "terminada") {
                        estado.resultado?.let { TarjetaResultado(it) }
                    }
                    // BATALLA: primero el mapa (cabe en la pantalla) y debajo todo lo demás
                    TarjetaTablero(estado, vm, miColor, altoMapa = altoDisponible, conLeyenda = false,
                        marcada = if (botones && estado.jugando) marcada else null)
                    if (botones && estado.jugando && estado.yo?.eliminado == false) {
                        PanelDisparo(estado, vm, marcada) { marcada = it }
                    }
                    TarjetaCartoon { LeyendaMapa(miColor, conDisparos = true) }
                    if (estado.disparos.isNotEmpty()) RegistroDisparos(estado)
                    TarjetaZona(estado, vm, onComoJugar = { verComoJugar = true }, onAjustes = { verAjustes = true })
                    TarjetaOrdenTurnos(estado)
                    if (estado.yo?.eliminado == true && estado.sala?.estado == "jugando") {
                        TarjetaCartoon {
                            Text("Estás fuera de la partida", fontWeight = FontWeight.Bold, color = Tinta)
                            Text("Puedes seguir mirando cómo acaba o volver al inicio.", color = Tinta)
                            BotonCartoon("Volver al inicio", vm::volverAlInicio)
                        }
                    }
                    if (estado.sala?.estado == "jugando" && estado.yo?.eliminado == false) {
                        BotonAbandonar(onConfirmar = vm::salirSala, ocupado = estado.ocupado)
                    }
                } else {
                    // COLOCACIÓN: como en la fase 3
                    Text(
                        "¡Al agua!",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.semantics { heading() }
                    )
                    TarjetaZona(estado, vm, onComoJugar = { verComoJugar = true }, onAjustes = { verAjustes = true })
                    val colocandoYo = estado.colocando && !estado.yoListo
                    TarjetaTablero(estado, vm, miColor, altoMapa = Dp.Infinity, conLeyenda = true,
                        marcada = if (botones && colocandoYo && estado.colocados.isNotEmpty()) marcada else null)
                    if (colocandoYo) {
                        PanelColocacion(estado, vm)
                        if (botones) {
                            PanelMoverBarco(estado, vm, barcoElegido, { barcoElegido = it }, marcada) { marcada = it }
                        }
                    }
                    TarjetaOrdenTurnos(estado)
                    if (estado.colocando && estado.yoListo) {
                        TarjetaCartoon(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                            Text("¡Flota lista!", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Tinta)
                            Text("Esperando a los demás: ${estado.listos} de ${estado.vivos.size} listos", color = Tinta)
                            Temporizador(estado.sala?.turnoInicio, SEGUNDOS_COLOCACION, vm::tiempoAgotado)
                        }
                    }
                    if (estado.yo?.eliminado == true) {
                        TarjetaCartoon {
                            Text("Estás fuera de la partida", fontWeight = FontWeight.Bold, color = Tinta)
                            BotonCartoon("Volver al inicio", vm::volverAlInicio)
                        }
                    } else {
                        BotonAbandonar(onConfirmar = vm::salirSala, ocupado = estado.ocupado)
                    }
                }

                MensajeError(estado.error, vm::cerrarError)
            }
        }
      }
    }
}

/** Tu zona (y, mientras colocas, el temporizador y las instrucciones). */
@Composable
fun TarjetaZona(
    estado: EstadoUi,
    vm: SalaViewModel,
    onComoJugar: (() -> Unit)? = null,
    onAjustes: (() -> Unit)? = null
) {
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
            // Una línea; el resto está en "Cómo jugar"
            Text("Coloca tus 4 barcos: tócalos para girarlos y arrástralos para moverlos.",
                color = Tinta, fontSize = 14.sp)
        }
        if (onComoJugar != null && onAjustes != null) {
            BotonesAyudaPequenos(onComoJugar, onAjustes)
        }
    }
}

/** El mapa dentro de su tarjeta. En la batalla, altoMapa limita el tamaño para que quepa sin scroll. */
@Composable
fun TarjetaTablero(
    estado: EstadoUi,
    vm: SalaViewModel,
    miColor: Color,
    altoMapa: Dp,
    conLeyenda: Boolean,
    marcada: Pair<Int, Int>? = null
) {
    // Con TalkBack, el doble toque sobre el mapa caería en la casilla del centro y dispararía sin querer:
    // en ese caso el mapa solo se lee, y se juega con los paneles de botones.
    val conTalkBack = talkBackActivo()
    TarjetaCartoon {
        val colocandoYo = estado.colocando && !estado.yoListo && !conTalkBack
        val puedoDisparar = estado.jugando && estado.yo?.eliminado == false && !conTalkBack
        Tablero(
            islas = estado.islas,
            miZona = estado.miZona,
            miColor = miColor,
            columnas = estado.sala?.ancho ?: 16,
            // Mis barcos a flote con su sprite; los hundidos (míos y ajenos) como pecios
            barcos = if (estado.colocando && !estado.yoListo) estado.colocados
                     else estado.misBarcos.filter { !it.hundido }.map { it.comoColocado() },
            pecios = estado.barcosVisibles.filter { it.hundido }.map { it.comoColocado() },
            disparos = estado.disparos,
            flota = estado.flota.id,
            onTocar = when {
                colocandoYo -> vm::tocarCasilla
                puedoDisparar -> vm::disparar
                else -> null
            },
            onSoltar = if (colocandoYo) vm::moverBarco else null,
            cabe = vm::cabeEn,
            // La tarjeta añade 48 dp (relleno + borde) y dejamos un poco de aire
            altoMaximo = altoMapa - 56.dp,
            casillaMarcada = marcada
        )
        if (conLeyenda) LeyendaMapa(miColor)
    }
}

@Composable
fun TarjetaOrdenTurnos(estado: EstadoUi) {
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
}

// ---------------------------------------------------------------
// FASE 4: barra de turno, cartel final, marcador y registro de disparos
// ---------------------------------------------------------------

/**
 * Barra fija arriba: turno + cuenta atrás, el último disparo y el marcador.
 * Amarilla cuando te toca; parpadea en rojo cuando te hunden un barco.
 */
@Composable
fun BarraTurno(estado: EstadoUi, vm: SalaViewModel, alerta: Boolean) {
    val turno = estado.jugadorTurno
    val miTurno = estado.esMiTurno
    val forma = RoundedCornerShape(20.dp)
    val fondo by animateColorAsState(
        when {
            alerta -> Color(0xFFFF8A80)
            miTurno -> Color(0xFFFFC93C)
            else -> Arena
        },
        label = "fondoBarra"
    )
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .background(fondo, forma)
            .border(4.dp, Tinta, forma)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    turno == null -> "Esperando turno…"
                    miTurno -> "🎯 ¡Te toca!"
                    else -> "${iconoJugador(turno.numero)} Turno de ${turno.nickname}"
                },
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                color = Tinta,
                modifier = Modifier
                    .weight(1f)
                    // TalkBack anuncia cada cambio de turno
                    .semantics { liveRegion = LiveRegionMode.Polite; heading() }
            )
            Temporizador(estado.sala?.turnoInicio, SEGUNDOS_TURNO, vm::turnoAgotado)
        }
        if (miTurno) {
            Text(
                if (estado.disparando) "Disparando…" else "Toca una casilla fuera de tu zona para disparar",
                color = Tinta, fontSize = 15.sp
            )
            val saltados = estado.yo?.turnosSaltados ?: 0
            if (saltados > 0) {
                Text(
                    "⚠ Llevas $saltados de 3 turnos sin disparar: al tercero quedas eliminado",
                    color = Color(0xFFC1121F), fontWeight = FontWeight.Bold, fontSize = 15.sp
                )
            }
        }
        UltimoDisparo(estado)
        // Marcador y, a su lado, los botones de sonido (así el título no se parte en dos líneas)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Marcador(estado) }
            BotonesSonido(estado, vm)
        }
    }
}

/** Sustituye a la barra de turno cuando la partida acaba: se ve sin tener que bajar. */
@Composable
fun CartelFinal(estado: EstadoUi, vm: SalaViewModel) {
    val ganador = estado.jugadores.firstOrNull { it.uid == estado.sala?.ganador }
    val heGanado = ganador?.uid == estado.miUid
    val forma = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .background(if (heGanado) Color(0xFF7BD389) else Arena, forma)
            .border(4.dp, Tinta, forma)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            when {
                ganador == null -> "🏁 Partida terminada"
                heGanado -> "🏆 ¡Has ganado!"
                else -> "🏆 Gana ${ganador.nickname}"
            },
            fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = Tinta,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            when {
                ganador == null -> "No hay ganador."
                heGanado -> "Tu flota es la última a flote."
                else -> "Su flota es la última a flote. ¡La próxima es tuya!"
            },
            color = Tinta
        )
        UltimoDisparo(estado)
        Marcador(estado)
        // Otra partida: si otro jugador ya ha pedido la revancha, el botón lo dice
        val hayRevancha = estado.sala?.revancha != null
        BotonCartoon(
            if (hayRevancha) "🔄 Unirse a la revancha" else "🔄 Revancha (mismos jugadores)",
            vm::revancha,
            enabled = !estado.ocupado
        )
        if (hayRevancha) {
            Text("¡Alguien ha pedido la revancha! Pulsa para entrar en la sala nueva.",
                color = Tinta, fontSize = 14.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        BotonCartoon("Volver al inicio", vm::volverAlInicio, color = Color.White)
    }
}

/** Clasificación final con las estadísticas de cada jugador (datos del endpoint resultado). */
@Composable
fun TarjetaResultado(r: ResultadoPartida) {
    TarjetaCartoon {
        Text("Clasificación", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
            modifier = Modifier.semantics { heading() })
        val duracion = r.duracionSegundos?.let { s -> if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s" }
        Text(
            listOfNotNull(duracion?.let { "Batalla de $it" }, "${r.totalDisparos} disparos en total").joinToString(" · "),
            color = Tinta, fontSize = 14.sp
        )
        r.jugadores.forEach { j ->
            val medalla = when (j.puesto) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "${j.puesto}." }
            val motivo = when {
                j.ganador -> "Ganador"
                j.motivo == "hundido" -> "Le hundieron la flota"
                j.motivo == "sin_disparar" -> "Fuera por no disparar 3 turnos"
                j.motivo == "abandono" -> "Abandonó"
                else -> "Sigue a flote"
            }
            val estadisticas = "${j.disparos} disparos · ${j.punteria} % de puntería · " +
                "${j.barcosHundidos} ${if (j.barcosHundidos == 1) "barco hundido" else "barcos hundidos"}"
            val nombre = j.nickname + if (j.soyYo) " (tú)" else ""
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Puesto ${j.puesto}: $nombre. $motivo. $estadisticas"
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(medalla, fontSize = 22.sp, color = Tinta, modifier = Modifier.width(36.dp))
                Text(iconoJugador(j.numero), color = colorDesdeHex(j.color), fontSize = 20.sp)
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(nombre, color = Tinta, fontSize = 17.sp,
                        fontWeight = if (j.soyYo || j.ganador) FontWeight.Bold else FontWeight.Normal)
                    Text(motivo, color = Tinta, fontSize = 13.sp)
                    Text(estadisticas, color = Tinta, fontSize = 13.sp)
                }
            }
        }
    }
}

/** El último disparo de la partida, para enterarse sin bajar al registro. */
@Composable
fun UltimoDisparo(estado: EstadoUi) {
    val d = estado.disparos.lastOrNull() ?: return
    val texto = textoDisparo(d, estado.jugadores, estado.barcosVisibles, estado.miUid)
    Text(
        "${iconoResultado(d.resultado)} $texto",
        color = Tinta,
        fontSize = 15.sp,
        fontWeight = if (d.resultado == "hundido") FontWeight.Bold else FontWeight.Normal,
        maxLines = 2,
        // TalkBack lee cada disparo nuevo en cuanto llega
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** Barcos a flote de cada jugador: "⚓ Alejandro 3/4 · ★ Saul 2/4". */
@Composable
fun Marcador(estado: EstadoUi) {
    val partes = estado.ordenTurnos.map { j ->
        val hundidos = estado.barcosVisibles.count { it.jugadorId == j.id && it.hundido }
        val aFlote = if (j.eliminado) 0 else (BARCOS_POR_JUGADOR - hundidos).coerceAtLeast(0)
        Triple(j, aFlote, j.uid == estado.miUid)
    }
    // Si alguien ha quedado fuera, se dice por qué (perder 3 turnos seguidos es la única causa que se sabe aquí)
    fun valor(j: Jugador, aFlote: Int) = when {
        j.eliminado && j.turnosSaltados >= 3 -> "fuera (no disparó)"
        j.eliminado -> "fuera"
        else -> "$aFlote/$BARCOS_POR_JUGADOR"
    }
    // Dos jugadores por fila, en columnas fijas: ningún nombre se parte en dos líneas
    Column(
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Barcos a flote: " + partes.joinToString(", ") { (j, aFlote, soyYo) ->
                "${if (soyYo) "tú" else j.nickname} ${valor(j, aFlote).replace("/$BARCOS_POR_JUGADOR", " de $BARCOS_POR_JUGADOR")}"
            }
        }
    ) {
        partes.chunked(2).forEach { fila ->
            Row(Modifier.fillMaxWidth()) {
                fila.forEach { (j, aFlote, soyYo) ->
                    Text(
                        "${iconoJugador(j.numero)} ${if (soyYo) "Tú" else j.nickname} ${valor(j, aFlote)}",
                        color = Tinta,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (fila.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private const val BARCOS_POR_JUGADOR = 4

fun iconoResultado(resultado: String) = when (resultado) {
    "hundido" -> "☠"
    "tocado" -> "💥"
    else -> "💧"
}

/** Vibra con un patrón (pausa, vibración, pausa, vibración... en ms). Necesita el permiso VIBRATE. */
fun vibrar(contexto: Context, patron: LongArray) {
    val vibrador: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        contexto.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        contexto.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    if (vibrador == null || !vibrador.hasVibrator()) return
    if (Build.VERSION.SDK_INT >= 26) {
        vibrador.vibrate(VibrationEffect.createWaveform(patron, -1))
    } else {
        @Suppress("DEPRECATION")
        vibrador.vibrate(patron, -1)
    }
}

/** Los últimos disparos de la partida, el más reciente arriba. TalkBack lee el nuevo al llegar. */
@Composable
fun RegistroDisparos(estado: EstadoUi) {
    TarjetaCartoon {
        Text("Últimos disparos", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
            modifier = Modifier.semantics { heading() })
        estado.disparos.takeLast(5).reversed().forEachIndexed { i, d ->
            val texto = textoDisparo(d, estado.jugadores, estado.barcosVisibles, estado.miUid)
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = texto
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(iconoResultado(d.resultado), fontSize = 18.sp)
                Spacer(Modifier.size(8.dp))
                Text(
                    texto,
                    color = Tinta,
                    fontSize = if (i == 0) 17.sp else 15.sp,
                    fontWeight = if (i == 0 || d.resultado == "hundido") FontWeight.Bold else FontWeight.Normal
                )
            }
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
    pecios: List<BarcoColocado> = emptyList(),            // barcos hundidos (míos y de los demás)
    disparos: List<Disparo> = emptyList(),
    flota: String = "pirata",
    onTocar: ((Int, Int) -> Unit)? = null,
    onSoltar: ((Int, Int, Int) -> Unit)? = null,          // (índice del barco, x, y)
    cabe: (Int, BarcoColocado) -> Boolean = { _, _ -> true },
    altoMaximo: Dp = Dp.Infinity,                         // en la batalla: que quepa sin scroll
    casillaMarcada: Pair<Int, Int>? = null                // la elegida con los botones (accesibilidad)
) {
    // Barco que se está arrastrando: índice y casilla donde quedaría si lo soltaras ahora
    var arrastre by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }

    // Los sprites se cargan aquí (fuera del Canvas), uno por barco
    val pinturas = barcos.map { painterResource(spriteBarco(flota, it.diseno)) }
    val pinturasPecio = pecios.map { painterResource(spritePecio(it.tamano)) }
    val iconoAgua = painterResource(R.drawable.icono_agua)
    val iconoTocado = painterResource(R.drawable.icono_tocado)
    val iconoHundido = painterResource(R.drawable.icono_hundido)

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Columnas + 1 para los números de fila. Con 8 columnas las casillas salen más grandes,
        // pero las limitamos para que el mapa no sea larguísimo.
        // En la batalla también se limita por el alto, para ver las 16 filas sin desplazar la pantalla.
        val casilla = minOf(maxWidth / (columnas + 1), altoMaximo / (FILAS_MAPA + 1), 40.dp)
        val tamTexto = (casilla.value * 0.42f).coerceAtMost(14f).sp

        val descripcion = buildString {
            append("Mapa de $columnas columnas por $FILAS_MAPA filas con ${contarIslas(islas)} islas.")
            if (miZona != null) append(" Tu zona: ${describirZona(miZona)}.")
            if (barcos.isNotEmpty()) {
                append(" Tus barcos: ")
                append(barcos.joinToString("; ") { b ->
                    "${nombreBarco(b.tamano)} en ${nombreCasilla(b.x, b.y)}, ${if (b.horizontal) "horizontal" else "vertical"}"
                })
                append(".")
            }
            casillaMarcada?.let { (mx, my) -> append(" Casilla elegida: ${nombreCasilla(mx, my)}.") }
            if (disparos.isNotEmpty()) {
                append(" ${disparos.size} disparos: ${disparos.count { it.resultado == "agua" }} al agua, ")
                append("${disparos.count { it.resultado != "agua" }} aciertos y ${pecios.size} barcos hundidos.")
            }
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
                    fun dibujarSprite(pintura: androidx.compose.ui.graphics.painter.Painter, b: BarcoColocado, alfa: Float) {
                        val largo = Size(b.tamano * c, c)
                        translate(left = b.x * c, top = b.y * c) {
                            if (b.horizontal) {
                                with(pintura) { draw(largo, alpha = alfa) }
                            } else {
                                translate(left = c) {
                                    rotate(90f, pivot = Offset.Zero) {
                                        with(pintura) { draw(largo, alpha = alfa) }
                                    }
                                }
                            }
                        }
                    }
                    fun dibujarBarco(i: Int, b: BarcoColocado, alfa: Float) = dibujarSprite(pinturas[i], b, alfa)

                    // Pecios (barcos hundidos), debajo de todo lo demás
                    pecios.forEachIndexed { i, b -> dibujarSprite(pinturasPecio[i], b, 1f) }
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

                    // Disparos: agua (salpicadura), tocado (explosión), hundido (calavera).
                    // En las casillas de un pecio no se pinta la explosión: ya se ve el barco hundido.
                    fun icono(p: androidx.compose.ui.graphics.painter.Painter, x: Int, y: Int) {
                        val m = c * 0.12f
                        translate(left = x * c + m, top = y * c + m) {
                            with(p) { draw(Size(c - 2 * m, c - 2 * m)) }
                        }
                    }
                    disparos.forEach { d ->
                        when (d.resultado) {
                            "hundido" -> icono(iconoHundido, d.x, d.y)
                            "tocado" -> if (pecios.none { it.ocupa(d.x, d.y) }) icono(iconoTocado, d.x, d.y)
                            else -> icono(iconoAgua, d.x, d.y)
                        }
                    }
                    // El último disparo, rodeado en amarillo para que se vea qué acaba de pasar
                    disparos.lastOrNull()?.let { d ->
                        drawRoundRect(
                            Color(0xFFFFC93C),
                            topLeft = Offset(d.x * c, d.y * c),
                            size = Size(c, c),
                            cornerRadius = CornerRadius(c * 0.2f),
                            style = Stroke(width = c * 0.12f)
                        )
                    }

                    // Casilla elegida con los botones: recuadro blanco con borde oscuro (se ve sobre agua y zona)
                    casillaMarcada?.let { (mx, my) ->
                        val esquina = Offset(mx * c, my * c)
                        drawRoundRect(Tinta, topLeft = esquina, size = Size(c, c),
                            cornerRadius = CornerRadius(c * 0.2f), style = Stroke(width = c * 0.22f))
                        drawRoundRect(Color.White, topLeft = esquina, size = Size(c, c),
                            cornerRadius = CornerRadius(c * 0.2f), style = Stroke(width = c * 0.11f))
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
fun LeyendaMapa(miColor: Color, conDisparos: Boolean = false) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
        Text(if (conDisparos) "Isla (no se dispara)" else "Isla (no se puede poner barcos)", color = Tinta, fontSize = 14.sp)
    }
    if (conDisparos) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(
                R.drawable.icono_agua to "Agua",
                R.drawable.icono_tocado to "Tocado",
                R.drawable.icono_hundido to "Hundido"
            ).forEach { (icono, texto) ->
                Image(painterResource(icono), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(4.dp))
                Text(texto, color = Tinta, fontSize = 14.sp)
                Spacer(Modifier.size(14.dp))
            }
        }
    }
  }
}
