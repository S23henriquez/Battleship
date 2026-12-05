package com.devchallenge.battleship.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Toda la comunicación con Supabase pasa por aquí.
 * La app nunca escribe directamente en las tablas: llama a funciones RPC
 * que validan las reglas en el servidor.
 */
class SalaRepository {

    private val supabase = Supabase.client
    private var canal: RealtimeChannel? = null

    /** Espera a que se cargue la sesión guardada; si no hay, crea una anónima. Devuelve el uid. */
    suspend fun asegurarSesion(): String {
        supabase.auth.awaitInitialization()
        if (supabase.auth.currentSessionOrNull() == null) {
            supabase.auth.signInAnonymously()
        }
        return supabase.auth.currentUserOrNull()?.id
            ?: error("No se ha podido iniciar sesión")
    }

    suspend fun crearSala(nickname: String, nJugadores: Int, flota: Flota): RespuestaSala =
        supabase.postgrest.rpc("crear_sala", buildJsonObject {
            put("p_nickname", nickname)
            put("p_n_jugadores", nJugadores)
            put("p_flota", flota.id)
        }).decodeAs()

    suspend fun unirseSala(codigo: String, nickname: String, flota: Flota): RespuestaSala =
        supabase.postgrest.rpc("unirse_sala", buildJsonObject {
            put("p_codigo", codigo)
            put("p_nickname", nickname)
            put("p_flota", flota.id)
        }).decodeAs()

    suspend fun cambiarFlota(salaId: String, flota: Flota) {
        supabase.postgrest.rpc("cambiar_flota", buildJsonObject {
            put("p_sala", salaId)
            put("p_flota", flota.id)
        })
    }

    suspend fun salirSala(salaId: String) {
        supabase.postgrest.rpc("salir_sala", buildJsonObject { put("p_sala", salaId) })
    }

    /** Solo el anfitrión, con la sala llena: el servidor genera islas, zonas y turnos. */
    suspend fun empezarPartida(salaId: String) {
        supabase.postgrest.rpc("empezar_partida", buildJsonObject { put("p_sala", salaId) })
    }

    suspend fun obtenerIslas(salaId: String): List<Isla> =
        supabase.from("islas").select {
            filter { eq("sala_id", salaId) }
        }.decodeList<Isla>()

    /** El RLS solo devuelve la zona propia: aunque pidiéramos otra, llegaría vacía. */
    suspend fun obtenerMiZona(jugadorId: String): Zona? =
        supabase.from("jugador_zonas").select {
            filter { eq("jugador_id", jugadorId) }
        }.decodeList<Zona>().firstOrNull()

    /** Envía la flota colocada. El servidor la valida (zona, islas, que no se toquen) y te marca como listo. */
    suspend fun colocarFlota(salaId: String, barcos: List<BarcoColocado>) {
        supabase.postgrest.rpc("colocar_flota", buildJsonObject {
            put("p_sala", salaId)
            put("p_barcos", buildJsonArray {
                barcos.forEach { b ->
                    add(buildJsonObject {
                        put("tamano", b.tamano)
                        put("x", b.x)
                        put("y", b.y)
                        put("horizontal", b.horizontal)
                        put("diseno", b.diseno)
                    })
                }
            })
        })
    }

    /** Se acabaron los 3 minutos: el servidor coloca al azar la flota de quien no haya terminado. */
    suspend fun cerrarColocacion(salaId: String) {
        supabase.postgrest.rpc("cerrar_colocacion", buildJsonObject { put("p_sala", salaId) })
    }

    /** Mis barcos (el RLS no deja leer los de los demás mientras no estén hundidos). */
    suspend fun obtenerMisBarcos(jugadorId: String): List<Barco> =
        supabase.from("barcos").select {
            filter { eq("jugador_id", jugadorId) }
        }.decodeList<Barco>()

    // ---------------------------------------------------------------
    // FASE 4: turnos y disparos
    // ---------------------------------------------------------------

    /** Dispara a (x, y). El servidor comprueba el turno y la casilla, y devuelve qué ha pasado. */
    suspend fun disparar(salaId: String, x: Int, y: Int): ResultadoDisparo =
        supabase.postgrest.rpc("disparar", buildJsonObject {
            put("p_sala", salaId)
            put("p_x", x)
            put("p_y", y)
        }).decodeAs()

    /** La cuenta atrás llegó a 0. El servidor solo pasa el turno si de verdad han pasado 20 s. */
    suspend fun saltarTurno(salaId: String) {
        supabase.postgrest.rpc("saltar_turno", buildJsonObject { put("p_sala", salaId) })
    }

    /** Todos los disparos de la sala, del más antiguo al más reciente. */
    suspend fun obtenerDisparos(salaId: String): List<Disparo> =
        supabase.from("disparos").select {
            filter { eq("sala_id", salaId) }
        }.decodeList<Disparo>().sortedBy { it.creado }

    /**
     * Los barcos que puedo ver en la sala: los míos (hundidos o no) y los HUNDIDOS de los demás.
     * Pedimos todos los de la sala; el RLS del servidor se encarga de no darnos el resto.
     */
    suspend fun obtenerBarcosVisibles(salaId: String): List<Barco> =
        supabase.from("barcos").select {
            filter { eq("sala_id", salaId) }
        }.decodeList<Barco>()

    // ---------------------------------------------------------------
    // FASE 5: resultado y revancha
    // ---------------------------------------------------------------

    /** El endpoint del enunciado: quién ha ganado + clasificación y estadísticas de la sala. */
    suspend fun obtenerResultado(salaId: String): ResultadoPartida =
        supabase.postgrest.rpc("resultado", buildJsonObject { put("p_sala", salaId) }).decodeAs()

    /** Otra partida: crea la sala de revancha o devuelve la que ya creó otro jugador. */
    suspend fun pedirRevancha(salaId: String): RespuestaRevancha =
        supabase.postgrest.rpc("revancha", buildJsonObject { put("p_sala", salaId) }).decodeAs()

    /** Devuelve null si la sala ya no existe o el jugador no está en ella (el RLS la oculta). */
    suspend fun obtenerSala(salaId: String): Sala? =
        supabase.from("salas").select {
            filter { eq("id", salaId) }
        }.decodeList<Sala>().firstOrNull()

    suspend fun obtenerJugadores(salaId: String): List<Jugador> =
        supabase.from("jugadores").select {
            filter { eq("sala_id", salaId) }
        }.decodeList<Jugador>().sortedBy { it.numero }

    /**
     * Se suscribe a los cambios de la sala, de sus jugadores y de los disparos.
     * Emite un aviso cada vez que algo cambia; el ViewModel vuelve a leer los datos.
     * (Releer es más simple y robusto que aplicar cada cambio a mano.)
     */
    suspend fun escucharSala(salaId: String): Flow<PostgresAction> {
        dejarDeEscuchar()
        val nuevoCanal = supabase.channel("sala-$salaId")
        val cambiosJugadores = nuevoCanal.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "jugadores"
            filter("sala_id", FilterOperator.EQ, salaId)
        }
        val cambiosSala = nuevoCanal.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "salas"
            filter("id", FilterOperator.EQ, salaId)
        }
        val cambiosDisparos = nuevoCanal.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "disparos"
            filter("sala_id", FilterOperator.EQ, salaId)
        }
        nuevoCanal.subscribe()
        canal = nuevoCanal
        return merge(cambiosJugadores, cambiosSala, cambiosDisparos)
    }

    suspend fun dejarDeEscuchar() {
        canal?.let { supabase.realtime.removeChannel(it) }
        canal = null
    }
}
