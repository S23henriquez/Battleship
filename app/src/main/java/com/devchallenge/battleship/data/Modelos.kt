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
    val tamano: Int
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
    val eliminado: Boolean = false
)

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
