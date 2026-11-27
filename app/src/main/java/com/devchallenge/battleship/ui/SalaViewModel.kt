package com.devchallenge.battleship.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.devchallenge.battleship.data.Flota
import com.devchallenge.battleship.data.Isla
import com.devchallenge.battleship.data.Jugador
import com.devchallenge.battleship.data.Preferencias
import com.devchallenge.battleship.data.Sala
import com.devchallenge.battleship.data.SalaRepository
import com.devchallenge.battleship.data.Zona
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pantallas del juego. La navegación es por estado: más simple que Navigation Compose. */
enum class Pantalla { CARGANDO, INICIO, SALA_ESPERA, MAPA }

data class EstadoUi(
    val pantalla: Pantalla = Pantalla.CARGANDO,
    val miUid: String = "",
    val nickname: String = "",
    val flota: Flota = Flota.PIRATA,
    val sala: Sala? = null,
    val jugadores: List<Jugador> = emptyList(),
    val ocupado: Boolean = false,
    val error: String? = null,
    val islas: List<Isla> = emptyList(),
    val miZona: Zona? = null
) {
    val soyHost: Boolean get() = sala?.host == miUid
    val salaLlena: Boolean get() = sala != null && jugadores.size == sala.nJugadores
    val yo: Jugador? get() = jugadores.firstOrNull { it.uid == miUid }
    /** Jugadores ordenados por turno (solo tiene sentido cuando la partida ha empezado). */
    val ordenTurnos: List<Jugador> get() = jugadores.filter { it.ordenTurno != null }.sortedBy { it.ordenTurno }
}

class SalaViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SalaRepository()
    private val prefs = Preferencias(app)

    private val _estado = MutableStateFlow(EstadoUi())
    val estado: StateFlow<EstadoUi> = _estado

    private var escucha: Job? = null

    init {
        viewModelScope.launch {
            try {
                val uid = repo.asegurarSesion()
                val nickname = prefs.nicknameGuardado()
                _estado.update { it.copy(miUid = uid, nickname = nickname) }

                // Reconexión: si había una sala guardada y seguimos dentro, volvemos a ella
                val salaGuardada = prefs.salaGuardada()
                if (salaGuardada != null && repo.obtenerSala(salaGuardada) != null) {
                    entrarEnSala(salaGuardada)
                } else {
                    prefs.olvidarSala()
                    _estado.update { it.copy(pantalla = Pantalla.INICIO) }
                }
            } catch (e: Exception) {
                _estado.update {
                    it.copy(pantalla = Pantalla.INICIO, error = "Sin conexión con el servidor: ${e.message}")
                }
            }
        }
    }

    fun cambiarNickname(valor: String) = _estado.update { it.copy(nickname = valor.take(16), error = null) }

    fun elegirFlota(flota: Flota) {
        _estado.update { it.copy(flota = flota) }
        val sala = _estado.value.sala ?: return
        viewModelScope.launch { ejecutar { repo.cambiarFlota(sala.id, flota) } }
    }

    fun crearSala(nJugadores: Int) {
        val e = _estado.value
        if (!nicknameValido(e.nickname)) return
        viewModelScope.launch {
            ejecutar {
                val r = repo.crearSala(e.nickname.trim(), nJugadores, e.flota)
                prefs.guardarNickname(e.nickname.trim())
                entrarEnSala(r.salaId)
            }
        }
    }

    fun unirseSala(codigo: String) {
        val e = _estado.value
        if (!nicknameValido(e.nickname)) return
        if (codigo.trim().length != 4) {
            _estado.update { it.copy(error = "El código tiene 4 letras") }
            return
        }
        viewModelScope.launch {
            ejecutar {
                val r = repo.unirseSala(codigo.trim(), e.nickname.trim(), e.flota)
                prefs.guardarNickname(e.nickname.trim())
                entrarEnSala(r.salaId)
            }
        }
    }

    /**
     * Salir de la sala. En la sala de espera, te vas sin más.
     * Con la partida en marcha, el servidor te marca como eliminado (abandonar).
     */
    fun salirSala() {
        val sala = _estado.value.sala ?: return
        viewModelScope.launch {
            ejecutar {
                escucha?.cancel()
                repo.dejarDeEscuchar()
                repo.salirSala(sala.id)
                irAlInicio()
            }
        }
    }

    /** Cuando la partida ya ha terminado: volver al inicio sin avisar al servidor. */
    fun volverAlInicio() {
        viewModelScope.launch {
            escucha?.cancel()
            repo.dejarDeEscuchar()
            irAlInicio()
        }
    }

    private suspend fun irAlInicio() {
        prefs.olvidarSala()
        _estado.update {
            it.copy(pantalla = Pantalla.INICIO, sala = null, jugadores = emptyList(), islas = emptyList(), miZona = null)
        }
    }

    /** Solo el anfitrión. El servidor genera el mapa; el cambio de estado llega a todos por Realtime. */
    fun empezarPartida() {
        val sala = _estado.value.sala ?: return
        viewModelScope.launch { ejecutar { repo.empezarPartida(sala.id) } }
    }

    fun cerrarError() = _estado.update { it.copy(error = null) }

    // ---------------------------------------------------------------

    private suspend fun entrarEnSala(salaId: String) {
        prefs.guardarSala(salaId)
        recargar(salaId)   // decide si mostrar la sala de espera o el mapa

        // Tiempo real: cada cambio en la sala o en sus jugadores → volvemos a leer
        escucha?.cancel()
        escucha = viewModelScope.launch {
            repo.escucharSala(salaId).collect { recargar(salaId) }
        }
    }

    private suspend fun recargar(salaId: String) {
        val sala = repo.obtenerSala(salaId)
        if (sala == null) {
            // La sala ya no existe o nos han sacado
            prefs.olvidarSala()
            _estado.update { it.copy(pantalla = Pantalla.INICIO, sala = null, jugadores = emptyList()) }
            return
        }
        val jugadores = repo.obtenerJugadores(salaId)
        val yo = jugadores.firstOrNull { it.uid == _estado.value.miUid }

        // Si la partida ya ha empezado, cargamos el mapa (una sola vez: no cambia durante la partida)
        val enPartida = sala.estado != "espera"
        var islas = _estado.value.islas
        var miZona = _estado.value.miZona
        if (enPartida && yo != null && (islas.isEmpty() || miZona == null)) {
            islas = repo.obtenerIslas(salaId)
            miZona = repo.obtenerMiZona(yo.id)
        }

        _estado.update { e ->
            e.copy(
                sala = sala,
                jugadores = jugadores,
                flota = yo?.flota?.let { Flota.desdeId(it) } ?: e.flota,
                islas = if (enPartida) islas else emptyList(),
                miZona = if (enPartida) miZona else null,
                pantalla = if (enPartida) Pantalla.MAPA else Pantalla.SALA_ESPERA
            )
        }
    }

    private fun nicknameValido(nick: String): Boolean {
        if (nick.isBlank()) {
            _estado.update { it.copy(error = "Escribe un nickname") }
            return false
        }
        return true
    }

    /** Ejecuta una acción mostrando "ocupado" y convierte los errores del servidor en un mensaje legible. */
    private suspend fun ejecutar(accion: suspend () -> Unit) {
        _estado.update { it.copy(ocupado = true, error = null) }
        try {
            accion()
        } catch (e: Exception) {
            _estado.update { it.copy(error = mensajeLegible(e)) }
        } finally {
            _estado.update { it.copy(ocupado = false) }
        }
    }

    private fun mensajeLegible(e: Exception): String {
        val texto = e.message ?: return "Error desconocido"
        // Los "raise exception" del SQL llegan dentro del mensaje: mostramos el nuestro si está
        val conocidos = listOf(
            "No existe ninguna sala con ese código",
            "La sala está llena",
            "La partida ya ha empezado",
            "La sala todavía no está llena",
            "Solo el anfitrión puede empezar la partida",
            "No hay sesión"
        )
        return conocidos.firstOrNull { texto.contains(it) } ?: "Error: $texto"
    }

    override fun onCleared() {
        escucha?.cancel()
        super.onCleared()
    }
}
