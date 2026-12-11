package com.devchallenge.battleship.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "battleship")

/**
 * Guarda en el dispositivo la sala actual y el último nickname.
 * Sirve para la reconexión: si la app se cierra, al abrirla volvemos a la sala.
 * (La sesión anónima ya la guarda Supabase por su cuenta.)
 */
class Preferencias(private val context: Context) {

    private val claveSala = stringPreferencesKey("sala_id")
    private val claveNickname = stringPreferencesKey("nickname")

    suspend fun salaGuardada(): String? = context.dataStore.data.first()[claveSala]
    suspend fun nicknameGuardado(): String = context.dataStore.data.first()[claveNickname] ?: ""

    suspend fun guardarSala(salaId: String) {
        context.dataStore.edit { it[claveSala] = salaId }
    }

    suspend fun guardarNickname(nickname: String) {
        context.dataStore.edit { it[claveNickname] = nickname }
    }

    // Sonido: música y efectos se pueden apagar por separado
    private val claveMusica = booleanPreferencesKey("musica")
    private val claveEfectos = booleanPreferencesKey("efectos")

    suspend fun musicaActiva(): Boolean = context.dataStore.data.first()[claveMusica] ?: true
    suspend fun efectosActivos(): Boolean = context.dataStore.data.first()[claveEfectos] ?: true

    suspend fun guardarSonido(musica: Boolean, efectos: Boolean) {
        context.dataStore.edit {
            it[claveMusica] = musica
            it[claveEfectos] = efectos
        }
    }

    // Accesibilidad: jugar con botones en vez de tocar/arrastrar el mapa
    private val claveBotones = booleanPreferencesKey("controles_botones")

    suspend fun controlesBotones(): Boolean = context.dataStore.data.first()[claveBotones] ?: false

    suspend fun guardarControlesBotones(activo: Boolean) {
        context.dataStore.edit { it[claveBotones] = activo }
    }

    suspend fun olvidarSala() {
        context.dataStore.edit { it.remove(claveSala) }
    }
}
