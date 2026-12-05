package com.devchallenge.battleship.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Fila de la tabla "salas". Los nombres en snake_case se mapean con @SerialName. */
@Serializable
data class Sala(
    val id: String,
    val codigo: String,
    val host: String,
    @SerialName("n_jugadores") val nJugadores: Int,
    val estado: String,
    val tamano: Int,                 // filas del mapa (16)
    val ancho: Int = 16,             // columnas: 8 con 2 jugadores, 16 con 3 o 4
    val ganador: String? = null,     // uid del ganador cuando estado = "terminada"
    @SerialName("turno_actual") val turnoActual: Int? = null,     // NÚMERO (1-4) del jugador al que le toca
    @SerialName("turno_inicio") val turnoInicio: String? = null,  // cuándo empezó el turno o la colocación
    val revancha: String? = null     // id de la sala de revancha, si alguien la ha pedido
)

/** Fila de la tabla "jugadores". */
@Serializable
data class Jugador(
    val id: String,
    @SerialName("sala_id") val salaId: String,
    val uid: String,
    val nickname: String,
    val numero: Int,
    val color: String,
    val flota: String,
    val eliminado: Boolean = false,
    @SerialName("orden_turno") val ordenTurno: Int? = null,
    val listo: Boolean = false,      // ya ha colocado su flota
    @SerialName("turnos_saltados") val turnosSaltados: Int = 0   // turnos seguidos sin disparar (3 = eliminado)
)

/** Fila de la tabla "barcos". Solo se pueden leer los propios (y los hundidos de la sala). */
@Serializable
data class Barco(
    val id: String,
    @SerialName("jugador_id") val jugadorId: String,
    val tamano: Int,
    val x: Int,
    val y: Int,
    val horizontal: Boolean,
    val hundido: Boolean = false,
    val diseno: String = "2a"        // sprite: 4a, 4b, 3a, 3b, 2a o 2b
)

/** Fila de la tabla "disparos". Todos los de la sala ven todos los disparos. */
@Serializable
data class Disparo(
    val id: String,
    @SerialName("jugador_id") val jugadorId: String,
    val x: Int,
    val y: Int,
    val resultado: String,           // "agua", "tocado" o "hundido"
    val creado: String
)

/** Lo que devuelve la función disparar del servidor. */
@Serializable
data class ResultadoDisparo(
    val resultado: String,
    val tamano: Int? = null,         // solo si es "hundido"
    val dueno: String? = null,       // nickname del dueño, solo si es "hundido"
    val eliminado: String? = null,   // nickname del jugador eliminado con este disparo
    val terminada: Boolean = false
)

/** Lo que devuelve resultado(sala): el endpoint con el ganador y las estadísticas. */
@Serializable
data class ResultadoPartida(
    val estado: String,
    val terminada: Boolean,
    @SerialName("duracion_segundos") val duracionSegundos: Int? = null,
    @SerialName("total_disparos") val totalDisparos: Int = 0,
    @SerialName("revancha_codigo") val revanchaCodigo: String? = null,
    val jugadores: List<ResultadoJugador> = emptyList()
)

/** Una fila de la clasificación. motivo: null (sigue / ha ganado), "hundido", "sin_disparar" o "abandono". */
@Serializable
data class ResultadoJugador(
    val puesto: Int,
    val nickname: String,
    val numero: Int,
    val color: String,
    val flota: String,
    @SerialName("soy_yo") val soyYo: Boolean = false,
    val ganador: Boolean = false,
    val eliminado: Boolean = false,
    val motivo: String? = null,
    val disparos: Int = 0,
    val aciertos: Int = 0,
    val punteria: Int = 0,
    @SerialName("barcos_hundidos") val barcosHundidos: Int = 0,
    @SerialName("barcos_a_flote") val barcosAFlote: Int = 0
)

/** Lo que devuelve revancha(sala). creada = true si la sala nueva la acabas de crear tú (eres el anfitrión). */
@Serializable
data class RespuestaRevancha(
    @SerialName("sala_id") val salaId: String,
    val codigo: String,
    val creada: Boolean
)

/** Una casilla de isla del mapa (las islas de 2 casillas son 2 filas). */
@Serializable
data class Isla(val x: Int, val y: Int)

/** Zona (cuadrante 8x8) del jugador. Solo se puede leer la propia (RLS). */
@Serializable
data class Zona(
    @SerialName("jugador_id") val jugadorId: String,
    val cuadrante: Int? = null,
    val x0: Int, val y0: Int,
    val x1: Int, val y1: Int
) {
    fun contiene(x: Int, y: Int) = x in x0..x1 && y in y0..y1
}

/** Respuesta de las funciones crear_sala y unirse_sala. */
@Serializable
data class RespuestaSala(
    @SerialName("sala_id") val salaId: String,
    val codigo: String,
    val numero: Int
)

/** Flotas disponibles: el "id" es el valor que se guarda en la base de datos. */
enum class Flota(val id: String, val nombre: String) {
    PIRATA("pirata", "Pirata"),
    VIKINGA("vikinga", "Vikinga"),
    JUGUETES("juguetes", "Juguetes de bañera"),
    FUTURISTA("futurista", "Futurista");

    companion object {
        fun desdeId(id: String) = entries.firstOrNull { it.id == id } ?: PIRATA
    }
}
