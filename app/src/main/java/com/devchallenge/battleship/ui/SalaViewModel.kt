package com.devchallenge.battleship.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.devchallenge.battleship.data.Barco
import com.devchallenge.battleship.data.BarcoColocado
import com.devchallenge.battleship.data.Disparo
import com.devchallenge.battleship.data.ReglasDisparo
import com.devchallenge.battleship.data.nombreBarco
import com.devchallenge.battleship.data.nombreCasilla
import com.devchallenge.battleship.data.ResultadoPartida
import com.devchallenge.battleship.data.Flota
import com.devchallenge.battleship.data.Isla
import com.devchallenge.battleship.data.PiezaFlota
import com.devchallenge.battleship.data.ReglasColocacion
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    val miZona: Zona? = null,
    // --- Fase 3: colocación de barcos (estado local hasta pulsar "¡Listo!") ---
    val bandeja: List<PiezaFlota> = emptyList(),      // barcos por colocar
    val colocados: List<BarcoColocado> = emptyList(), // barcos ya puestos en el mapa
    val seleccion: Int? = null,                       // índice del barco elegido en la bandeja
    val horizontal: Boolean = true,
    val misBarcos: List<Barco> = emptyList(),         // mi flota tal como la guardó el servidor
    // --- Fase 4: turnos y disparos ---
    val disparos: List<Disparo> = emptyList(),        // todos los de la sala, del más antiguo al más nuevo
    val hundidosAjenos: List<Barco> = emptyList(),    // barcos hundidos de los demás (visibles para todos)
    val disparando: Boolean = false,
    val aviso: String? = null,                        // mensaje corto (Toast) al tocar una casilla que no vale
    // --- Fase 5: resultado ---
    val resultado: ResultadoPartida? = null,          // clasificación y estadísticas cuando la partida acaba
    // --- Fase 6: sonido ---
    val musicaActiva: Boolean = true,
    val efectosActivos: Boolean = true,
    // --- Fase 6: ajustes de accesibilidad ---
    val controlesBotones: Boolean = false    // paneles para colocar y disparar con botones (siempre con TalkBack)
) {
    val soyHost: Boolean get() = sala?.host == miUid
    val salaLlena: Boolean get() = sala != null && jugadores.size == sala.nJugadores
    val yo: Jugador? get() = jugadores.firstOrNull { it.uid == miUid }
    /** Jugadores ordenados por turno (solo tiene sentido cuando la partida ha empezado). */
    val ordenTurnos: List<Jugador> get() = jugadores.filter { it.ordenTurno != null }.sortedBy { it.ordenTurno }
    val colocando: Boolean get() = sala?.estado == "colocando"
    val yoListo: Boolean get() = yo?.listo == true
    val vivos: List<Jugador> get() = jugadores.filter { !it.eliminado }
    val listos: Int get() = vivos.count { it.listo }
    /** Jugador al que le toca disparar (fase 4). */
    val jugadorTurno: Jugador? get() = jugadores.firstOrNull { it.numero == sala?.turnoActual }
    val jugando: Boolean get() = sala?.estado == "jugando"
    val esMiTurno: Boolean get() = jugando && yo?.eliminado == false && jugadorTurno?.uid == miUid
    /** Todos los barcos que puedo ver: los míos y los hundidos de los demás. */
    val barcosVisibles: List<Barco> get() = misBarcos + hundidosAjenos
}

class SalaViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SalaRepository()
    private val prefs = Preferencias(app)

    private val _estado = MutableStateFlow(EstadoUi())
    val estado: StateFlow<EstadoUi> = _estado

    private var escucha: Job? = null

    /** Evita que dos recargas a la vez se pisen (la más vieja podría llegar la última).
     *  Va aquí arriba, antes del init, porque el init ya puede llamar a recargar(). */
    private val mutexRecarga = Mutex()

    init {
        viewModelScope.launch {
            try {
                val uid = repo.asegurarSesion()
                val nickname = limpiarNickname(prefs.nicknameGuardado()).trim()
                val musica = prefs.musicaActiva()
                val efectos = prefs.efectosActivos()
                val botones = prefs.controlesBotones()
                _estado.update {
                    it.copy(miUid = uid, nickname = nickname, musicaActiva = musica, efectosActivos = efectos,
                        controlesBotones = botones)
                }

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

    /** Sin saltos de línea: en el emulador, el Intro del teclado del ordenador los metía en el nombre. */
    fun cambiarNickname(valor: String) =
        _estado.update { it.copy(nickname = limpiarNickname(valor).trimStart().take(16), error = null) }

    private fun limpiarNickname(valor: String) = valor.replace(Regex("[\\s\\p{Cntrl}]+"), " ")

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
        limpiarPartida()
        _estado.update { it.copy(pantalla = Pantalla.INICIO, sala = null, jugadores = emptyList()) }
    }

    /** Borra todo lo de la partida anterior (mapa, flota, disparos, resultado). */
    private fun limpiarPartida() {
        _estado.update {
            it.copy(
                islas = emptyList(), miZona = null,
                bandeja = emptyList(), colocados = emptyList(), seleccion = null, horizontal = true, misBarcos = emptyList(),
                disparos = emptyList(), hundidosAjenos = emptyList(), disparando = false, aviso = null,
                resultado = null
            )
        }
    }

    // ---------------------------------------------------------------
    // FASE 5: otra partida (revancha)
    // ---------------------------------------------------------------

    /**
     * El primero que pulsa "Revancha" crea una sala nueva con los mismos jugadores (y es su anfitrión).
     * Los demás, al pulsar, entran en esa misma sala con su nickname y su flota de siempre.
     */
    fun revancha() {
        val sala = _estado.value.sala ?: return
        viewModelScope.launch {
            ejecutar {
                val r = repo.pedirRevancha(sala.id)
                val e = _estado.value
                val salaId = if (r.creada) {
                    r.salaId
                } else {
                    repo.unirseSala(r.codigo, e.yo?.nickname ?: e.nickname.trim(), e.flota).salaId
                }
                entrarEnSala(salaId)
            }
        }
    }

    /** Solo el anfitrión. El servidor genera el mapa; el cambio de estado llega a todos por Realtime. */
    fun empezarPartida() {
        val sala = _estado.value.sala ?: return
        viewModelScope.launch { ejecutar { repo.empezarPartida(sala.id) } }
    }

    fun cerrarError() = _estado.update { it.copy(error = null) }

    // ---------------------------------------------------------------
    // FASE 3: colocar barcos
    // ---------------------------------------------------------------

    /** Tocar un barco de la bandeja: se pone en el primer hueco libre de mi zona (luego se arrastra). */
    fun colocarPieza(indice: Int) {
        val e = _estado.value
        val zona = e.miZona ?: return
        if (!e.colocando || e.yoListo || indice !in e.bandeja.indices) return
        val pieza = e.bandeja[indice]
        val hueco = buscarHueco(pieza, e.colocados, zona, e.islas)
        if (hueco == null) {
            _estado.update { it.copy(error = "No hay sitio libre para este barco: mueve alguno de los colocados") }
            return
        }
        _estado.update {
            it.copy(
                colocados = e.colocados + hueco,
                bandeja = e.bandeja.filterIndexed { i, _ -> i != indice },
                error = null
            )
        }
    }

    /** Primer hueco válido recorriendo la zona de arriba a abajo (primero en horizontal). */
    private fun buscarHueco(pieza: PiezaFlota, colocados: List<BarcoColocado>, zona: Zona, islas: List<Isla>): BarcoColocado? {
        for (horizontal in listOf(true, false)) {
            for (y in zona.y0..zona.y1) for (x in zona.x0..zona.x1) {
                val b = BarcoColocado(pieza.tamano, pieza.diseno, x, y, horizontal)
                if (ReglasColocacion.motivoNoCabe(b, colocados, zona, islas) == null) return b
            }
        }
        return null
    }

    /**
     * Soltar un barco arrastrado en (x, y).
     * - Si cabe: se queda ahí.
     * - Si lo has sacado entero de tu zona: vuelve a la bandeja.
     * - Si no cabe: vuelve a donde estaba y te digo por qué.
     */
    fun moverBarco(indice: Int, x: Int, y: Int) {
        val e = _estado.value
        val zona = e.miZona ?: return
        if (!e.colocando || e.yoListo || indice !in e.colocados.indices) return
        val barco = e.colocados[indice]
        val candidato = barco.copy(x = x, y = y)
        val otros = e.colocados.filterIndexed { i, _ -> i != indice }
        val motivo = ReglasColocacion.motivoNoCabe(candidato, otros, zona, e.islas)
        when {
            motivo == null -> _estado.update {
                it.copy(colocados = e.colocados.mapIndexed { i, b -> if (i == indice) candidato else b }, error = null)
            }
            candidato.celdas().none { (cx, cy) -> zona.contiene(cx, cy) } -> _estado.update {
                it.copy(colocados = otros, bandeja = e.bandeja + barco.pieza, error = null)
            }
            else -> _estado.update { it.copy(error = motivo) }
        }
    }

    /** Tocar un barco colocado: gira entre horizontal y vertical (si cabe girado). */
    fun tocarCasilla(x: Int, y: Int) {
        val e = _estado.value
        val zona = e.miZona ?: return
        if (!e.colocando || e.yoListo) return
        val indice = e.colocados.indexOfFirst { it.ocupa(x, y) }
        if (indice < 0) return
        val barco = e.colocados[indice]
        val girado = barco.copy(horizontal = !barco.horizontal)
        val otros = e.colocados.filterIndexed { i, _ -> i != indice }
        val motivo = ReglasColocacion.motivoNoCabe(girado, otros, zona, e.islas)
        if (motivo == null) {
            _estado.update { it.copy(colocados = e.colocados.mapIndexed { i, b -> if (i == indice) girado else b }, error = null) }
        } else {
            _estado.update { it.copy(error = "No cabe girado aquí: $motivo") }
        }
    }

    // ---------------------------------------------------------------
    // FASE 6: accesibilidad. Colocar con botones, sin arrastrar.
    // El resultado se avisa con un Toast, que TalkBack lee en voz alta.
    // ---------------------------------------------------------------

    /** Mover el barco "indice" para que empiece en (x, y). */
    fun moverBarcoA(indice: Int, x: Int, y: Int) {
        val e = _estado.value
        val zona = e.miZona ?: return
        if (!e.colocando || e.yoListo || indice !in e.colocados.indices) return
        val barco = e.colocados[indice]
        val candidato = barco.copy(x = x, y = y)
        val otros = e.colocados.filterIndexed { i, _ -> i != indice }
        val motivo = ReglasColocacion.motivoNoCabe(candidato, otros, zona, e.islas)
        if (motivo == null) {
            _estado.update {
                it.copy(
                    colocados = e.colocados.mapIndexed { i, b -> if (i == indice) candidato else b },
                    aviso = "${nombreBarco(barco.tamano).replaceFirstChar { c -> c.uppercase() }} movido a ${nombreCasilla(x, y)}",
                    error = null
                )
            }
        } else {
            _estado.update { it.copy(aviso = motivo) }
        }
    }

    /** Girar el barco "indice" entre horizontal y vertical. */
    fun girarBarco(indice: Int) {
        val e = _estado.value
        val zona = e.miZona ?: return
        if (!e.colocando || e.yoListo || indice !in e.colocados.indices) return
        val barco = e.colocados[indice]
        val girado = barco.copy(horizontal = !barco.horizontal)
        val otros = e.colocados.filterIndexed { i, _ -> i != indice }
        val motivo = ReglasColocacion.motivoNoCabe(girado, otros, zona, e.islas)
        _estado.update {
            if (motivo == null) {
                it.copy(
                    colocados = e.colocados.mapIndexed { i, b -> if (i == indice) girado else b },
                    aviso = "Ahora está en ${if (girado.horizontal) "horizontal" else "vertical"}",
                    error = null
                )
            } else {
                it.copy(aviso = "No cabe girado aquí: $motivo")
            }
        }
    }

    /** Para dibujar la sombra verde/roja mientras se arrastra (mismas reglas que al soltar). */
    fun cabeEn(indice: Int, candidato: BarcoColocado): Boolean {
        val e = _estado.value
        val zona = e.miZona ?: return false
        val otros = e.colocados.filterIndexed { i, _ -> i != indice }
        return ReglasColocacion.motivoNoCabe(candidato, otros, zona, e.islas) == null
    }

    fun colocarAleatorio() {
        val e = _estado.value
        val zona = e.miZona ?: return
        val piezas = e.bandeja + e.colocados.map { it.pieza }
        val resultado = ReglasColocacion.aleatorio(piezas, zona, e.islas)
        if (resultado == null) {
            _estado.update { it.copy(error = "No se ha podido colocar al azar, prueba otra vez") }
        } else {
            _estado.update { it.copy(colocados = resultado, bandeja = emptyList(), seleccion = null, error = null) }
        }
    }

    fun quitarTodos() = _estado.update {
        it.copy(bandeja = it.bandeja + it.colocados.map { b -> b.pieza }, colocados = emptyList(), error = null)
    }

    /** "¡Listo!": se envía la flota al servidor, que la vuelve a comprobar. */
    fun confirmarFlota() {
        val e = _estado.value
        val sala = e.sala ?: return
        if (e.colocados.size != 4) {
            _estado.update { it.copy(error = "Coloca los 4 barcos antes de continuar") }
            return
        }
        viewModelScope.launch {
            ejecutar {
                repo.colocarFlota(sala.id, e.colocados)
                recargar(sala.id)
            }
        }
    }

    private var cerrando = false

    /** El temporizador llegó a 0. El servidor comprueba con SU reloj si de verdad han pasado 3 minutos. */
    fun tiempoAgotado() {
        val sala = _estado.value.sala ?: return
        if (cerrando || !_estado.value.colocando) return
        cerrando = true
        viewModelScope.launch {
            try {
                repo.cerrarColocacion(sala.id)
            } catch (_: Exception) {
                // Si falla, el temporizador lo volverá a intentar en unos segundos
            } finally {
                cerrando = false
            }
        }
    }

    // ---------------------------------------------------------------
    // FASE 4: turnos y disparos
    // ---------------------------------------------------------------

    /**
     * Tocar una casilla del mapa durante la partida = disparar.
     * Antes de llamar al servidor comprobamos lo evidente (tu zona, islas, casilla repetida)
     * para responder al momento; el servidor lo vuelve a comprobar todo.
     */
    fun disparar(x: Int, y: Int) {
        val e = _estado.value
        val sala = e.sala ?: return
        if (e.disparando) return
        if (!e.esMiTurno) {
            val turno = e.jugadorTurno
            _estado.update { it.copy(aviso = if (turno != null) "No es tu turno: le toca a ${turno.nickname}" else "No es tu turno") }
            return
        }
        val motivo = ReglasDisparo.motivoNoDisparo(
            x, y, sala.ancho, sala.tamano, e.miZona, e.islas, e.disparos, e.hundidosAjenos
        )
        if (motivo != null) {
            _estado.update { it.copy(aviso = motivo) }
            return
        }
        _estado.update { it.copy(disparando = true, aviso = null) }
        viewModelScope.launch {
            try {
                repo.disparar(sala.id, x, y)
                recargar(sala.id)            // no esperamos al aviso de Realtime para verlo
            } catch (ex: Exception) {
                _estado.update { it.copy(aviso = mensajeLegible(ex)) }
            } finally {
                _estado.update { it.copy(disparando = false) }
            }
        }
    }

    private var saltando = false

    /** La cuenta atrás del turno llegó a 0. El servidor decide con SU reloj si han pasado 20 s. */
    fun turnoAgotado() {
        val sala = _estado.value.sala ?: return
        if (saltando || !_estado.value.jugando) return
        saltando = true
        viewModelScope.launch {
            try {
                repo.saltarTurno(sala.id)
            } catch (_: Exception) {
                // Si falla, el temporizador lo vuelve a intentar en unos segundos
            } finally {
                saltando = false
            }
        }
    }

    // ---------------------------------------------------------------
    // FASE 6: sonido (se guarda en el móvil)
    // ---------------------------------------------------------------

    fun alternarMusica() {
        _estado.update { it.copy(musicaActiva = !it.musicaActiva) }
        guardarSonido()
    }

    fun alternarEfectos() {
        _estado.update { it.copy(efectosActivos = !it.efectosActivos) }
        guardarSonido()
    }

    fun alternarControlesBotones() {
        _estado.update { it.copy(controlesBotones = !it.controlesBotones) }
        val activo = _estado.value.controlesBotones
        viewModelScope.launch { prefs.guardarControlesBotones(activo) }
    }

    private fun guardarSonido() {
        val e = _estado.value
        viewModelScope.launch { prefs.guardarSonido(e.musicaActiva, e.efectosActivos) }
    }

    /** El Toast ya se ha mostrado. */
    fun avisoMostrado() = _estado.update { it.copy(aviso = null) }

    // ---------------------------------------------------------------

    private suspend fun entrarEnSala(salaId: String) {
        // Si venimos de otra sala (revancha), que no se mezcle nada de la partida anterior
        if (_estado.value.sala?.id != salaId) limpiarPartida()
        prefs.guardarSala(salaId)
        recargar(salaId)   // decide si mostrar la sala de espera o el mapa

        // Tiempo real: cada cambio en la sala o en sus jugadores → volvemos a leer
        escucha?.cancel()
        escucha = viewModelScope.launch {
            repo.escucharSala(salaId).collect { recargar(salaId) }
        }
    }

    private suspend fun recargar(salaId: String) = mutexRecarga.withLock { recargarSinBloqueo(salaId) }

    private suspend fun recargarSinBloqueo(salaId: String) {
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

        // Cuando ya he colocado (o el servidor lo hizo por mí), leo mi flota guardada
        var misBarcos = _estado.value.misBarcos
        var hundidosAjenos = _estado.value.hundidosAjenos
        var disparos = _estado.value.disparos
        val combatiendo = sala.estado == "jugando" || sala.estado == "terminada"
        if (combatiendo && yo != null) {
            // Durante la batalla mis barcos cambian (se hunden) y aparecen los hundidos de los demás:
            // se leen en cada cambio. El RLS solo devuelve los míos y los hundidos ajenos.
            val visibles = repo.obtenerBarcosVisibles(salaId)
            misBarcos = visibles.filter { it.jugadorId == yo.id }
            hundidosAjenos = visibles.filter { it.jugadorId != yo.id && it.hundido }
            disparos = repo.obtenerDisparos(salaId)
        } else if (enPartida && yo != null && yo.listo && misBarcos.isEmpty()) {
            misBarcos = repo.obtenerMisBarcos(yo.id)
        }

        // Al acabar: la clasificación y las estadísticas, del endpoint resultado(sala)
        val resultado = if (sala.estado == "terminada" && yo != null) {
            try { repo.obtenerResultado(salaId) } catch (_: Exception) { null }
        } else null

        _estado.update { e ->
            // Al entrar en la fase de colocación, preparo la bandeja con mi flota (una sola vez)
            val prepararBandeja = sala.estado == "colocando" && yo != null && !yo.listo &&
                e.bandeja.isEmpty() && e.colocados.isEmpty()
            e.copy(
                sala = sala,
                jugadores = jugadores,
                flota = yo?.flota?.let { Flota.desdeId(it) } ?: e.flota,
                islas = if (enPartida) islas else emptyList(),
                miZona = if (enPartida) miZona else null,
                misBarcos = if (enPartida) misBarcos else emptyList(),
                hundidosAjenos = if (combatiendo) hundidosAjenos else emptyList(),
                disparos = if (combatiendo) disparos else emptyList(),
                bandeja = if (prepararBandeja) ReglasColocacion.flotaInicial() else e.bandeja,
                seleccion = if (prepararBandeja) 0 else e.seleccion,
                resultado = resultado,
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
            "Ahora no se pueden colocar barcos",
            "Tu flota ya está colocada",
            "El barco se sale de tu zona",
            "No se puede poner un barco encima de una isla",
            "Ese sitio ya lo ocupa otro barco",
            "La flota tiene que ser de 4 barcos: 4, 3, 2 y 2 casillas",
            "No estás jugando en esta sala",
            "La partida no está en juego",
            "No es tu turno",
            "Esa casilla está fuera del mapa",
            "No puedes disparar a tu propia zona",
            "No se puede disparar a una isla",
            "Ya se ha disparado a esa casilla",
            "Ahí ya hay un barco hundido",
            "La partida todavía no ha terminado",
            "No hay sesión"
        )
        return conocidos.firstOrNull { texto.contains(it) } ?: "Error: $texto"
    }

    override fun onCleared() {
        escucha?.cancel()
        super.onCleared()
    }
}
