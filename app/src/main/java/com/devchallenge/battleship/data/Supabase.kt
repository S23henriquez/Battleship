package com.devchallenge.battleship.data

import com.devchallenge.battleship.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

/**
 * Cliente único de Supabase para toda la app.
 * La URL y la clave salen de local.properties a través de BuildConfig:
 * nunca se escriben en el código ni se suben a GitHub.
 * Solo se usa la clave PUBLISHABLE (pública); la seguridad la ponen las políticas RLS.
 */
object Supabase {
    val client: SupabaseClient = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_KEY
    ) {
        install(Auth)       // sesión anónima (se guarda sola en el dispositivo)
        install(Postgrest)  // tablas y funciones RPC
        install(Realtime)   // cambios en tiempo real de la sala
    }
}
