package com.devchallenge.battleship.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.devchallenge.battleship.R
import kotlinx.coroutines.delay

/** Los efectos del juego. Los archivos están en res/raw (generados con ElevenLabs). */
enum class Efecto { DISPARO, AGUA, TOCADO, HUNDIDO, TURNO, VICTORIA, DERROTA }

/**
 * Música de fondo (MediaPlayer, en bucle) y efectos cortos (SoundPool, suenan al instante).
 * Mientras suena un efecto, la música baja un momento para que el efecto se oiga bien.
 */
class Sonido(contexto: Context) {
    private val app = contexto.applicationContext
    private val manejador = Handler(Looper.getMainLooper())

    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val efectos: Map<Efecto, Int> = mapOf(
        Efecto.DISPARO to pool.load(app, R.raw.disparo, 1),
        Efecto.AGUA to pool.load(app, R.raw.agua, 1),
        Efecto.TOCADO to pool.load(app, R.raw.tocado, 1),
        Efecto.HUNDIDO to pool.load(app, R.raw.hundido, 1),
        Efecto.TURNO to pool.load(app, R.raw.turno, 1),
        Efecto.VICTORIA to pool.load(app, R.raw.victoria, 1),
        Efecto.DERROTA to pool.load(app, R.raw.derrota, 1)
    )

    private var musica: MediaPlayer? = null
    private var pistaActual: Int? = null
    private var enSegundoPlano = false

    var efectosActivos = true

    var musicaActiva = true
        set(valor) {
            field = valor
            if (valor) reanudarMusica() else musica?.takeIf { it.isPlaying }?.pause()
        }

    fun efecto(e: Efecto) {
        if (!efectosActivos || enSegundoPlano) return
        val id = efectos[e] ?: return
        pool.play(id, 1f, 1f, 1, 0, 1f)
        bajarMusicaUnMomento(if (e == Efecto.VICTORIA || e == Efecto.DERROTA) 3000L else 1200L)
    }

    /** Cambia la música de fondo (null = silencio). Si ya suena esa pista, no hace nada. */
    fun pista(recurso: Int?) {
        if (recurso == pistaActual) return
        musica?.release()
        musica = null
        pistaActual = recurso
        if (recurso == null) return
        musica = MediaPlayer.create(app, recurso)?.apply {
            isLooping = true
            setVolume(VOLUMEN_MUSICA, VOLUMEN_MUSICA)
        }
        reanudarMusica()
    }

    /** La app pasa a segundo plano (llamada, otra app...): todo en silencio. */
    fun pausar() {
        enSegundoPlano = true
        musica?.takeIf { it.isPlaying }?.pause()
    }

    fun reanudar() {
        enSegundoPlano = false
        reanudarMusica()
    }

    fun liberar() {
        manejador.removeCallbacksAndMessages(null)
        musica?.release()
        musica = null
        pool.release()
    }

    private fun reanudarMusica() {
        val m = musica ?: return
        if (musicaActiva && !enSegundoPlano && !m.isPlaying) m.start()
    }

    private fun bajarMusicaUnMomento(ms: Long) {
        val m = musica ?: return
        m.setVolume(VOLUMEN_BAJO, VOLUMEN_BAJO)
        manejador.removeCallbacksAndMessages(null)
        manejador.postDelayed({ musica?.setVolume(VOLUMEN_MUSICA, VOLUMEN_MUSICA) }, ms)
    }

    private companion object {
        const val VOLUMEN_MUSICA = 0.35f   // la música, por debajo de los efectos
        const val VOLUMEN_BAJO = 0.12f     // mientras suena un efecto
    }
}

/**
 * Decide qué suena según lo que pasa en la partida. Va una sola vez, en App().
 * - Música: la del menú en el inicio, la sala y la colocación; la de batalla mientras se dispara.
 * - Cada disparo nuevo: cañonazo y, después, agua / tocado / hundido.
 * - Cuando te toca: campana. Al acabar: victoria o derrota.
 */
@Composable
fun GestorSonido(estado: EstadoUi) {
    val contexto = LocalContext.current
    val sonido = remember { Sonido(contexto) }
    DisposableEffect(Unit) { onDispose { sonido.liberar() } }

    // Segundo plano: la música se para y vuelve al regresar
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo) {
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_STOP -> sonido.pausar()
                Lifecycle.Event.ON_START -> sonido.reanudar()
                else -> Unit
            }
        }
        ciclo.addObserver(observador)
        onDispose { ciclo.removeObserver(observador) }
    }

    LaunchedEffect(estado.musicaActiva) { sonido.musicaActiva = estado.musicaActiva }
    LaunchedEffect(estado.efectosActivos) { sonido.efectosActivos = estado.efectosActivos }

    val pista = when {
        estado.pantalla == Pantalla.CARGANDO -> null
        estado.pantalla == Pantalla.MAPA && estado.sala?.estado == "jugando" -> R.raw.musica_batalla
        else -> R.raw.musica_menu
    }
    LaunchedEffect(pista) { sonido.pista(pista) }

    // Disparos nuevos. Se recuerda por sala: al reabrir la app no suenan los disparos antiguos.
    val salaId = estado.sala?.id
    val ultimo = estado.disparos.lastOrNull()
    var ultimoOido by remember(salaId) { mutableStateOf(ultimo?.id) }
    LaunchedEffect(ultimo?.id) {
        if (ultimo == null || ultimo.id == ultimoOido) return@LaunchedEffect
        ultimoOido = ultimo.id
        sonido.efecto(Efecto.DISPARO)
        delay(450)
        sonido.efecto(
            when (ultimo.resultado) {
                "hundido" -> Efecto.HUNDIDO
                "tocado" -> Efecto.TOCADO
                else -> Efecto.AGUA
            }
        )
    }

    // Te toca: campana (después del ruido del disparo anterior)
    LaunchedEffect(estado.esMiTurno, estado.sala?.turnoInicio) {
        if (estado.esMiTurno) {
            delay(1100)
            sonido.efecto(Efecto.TURNO)
        }
    }

    // Final de la partida: solo si lo hemos visto pasar (no al reabrir una partida ya acabada)
    var estadoAnterior by remember(salaId) { mutableStateOf(estado.sala?.estado) }
    LaunchedEffect(estado.sala?.estado) {
        val ahora = estado.sala?.estado
        if (ahora == "terminada" && estadoAnterior == "jugando") {
            delay(900)
            sonido.efecto(if (estado.sala?.ganador == estado.miUid) Efecto.VICTORIA else Efecto.DERROTA)
        }
        estadoAnterior = ahora
    }
}

/** Botones para apagar la música y los efectos por separado (la app lo recuerda). */
@Composable
fun BotonesSonido(estado: EstadoUi, vm: SalaViewModel, modifier: Modifier = Modifier) {
    Row(modifier) {
        TextButton(
            onClick = vm::alternarMusica,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .size(48.dp)
                .semantics {
                    contentDescription = "Música"
                    stateDescription = if (estado.musicaActiva) "activada" else "apagada"
                }
        ) {
            Text(if (estado.musicaActiva) "🎵" else "🔕", fontSize = 20.sp)
        }
        TextButton(
            onClick = vm::alternarEfectos,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .size(48.dp)
                .semantics {
                    contentDescription = "Efectos de sonido"
                    stateDescription = if (estado.efectosActivos) "activados" else "apagados"
                }
        ) {
            Text(if (estado.efectosActivos) "🔊" else "🔇", fontSize = 20.sp)
        }
    }
}
