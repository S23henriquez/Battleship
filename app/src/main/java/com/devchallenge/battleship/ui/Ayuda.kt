package com.devchallenge.battleship.ui

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------
// FASE 6: "Cómo jugar" y "Ajustes"
// Las instrucciones ya no ocupan la pantalla de juego: están aquí, a un toque.
// ---------------------------------------------------------------

/** ¿Está TalkBack (o otro lector que explora tocando) activado? Se mira al abrir la pantalla. */
@Composable
fun talkBackActivo(): Boolean {
    val contexto = LocalContext.current
    return remember {
        (contexto.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true
    }
}

/** Paneles de botones: si el jugador los ha activado en Ajustes, o siempre con TalkBack. */
@Composable
fun usarControlesBotones(estado: EstadoUi): Boolean = estado.controlesBotones || talkBackActivo()

/** Los dos botones de arriba: "Cómo jugar" y "Ajustes". */
@Composable
fun BotonesAyuda(onComoJugar: () -> Unit, onAjustes: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotonCartoon("❓ Cómo jugar", onComoJugar, color = Color.White, modifier = Modifier.weight(1f))
        BotonCartoon("⚙ Ajustes", onAjustes, color = Color.White, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Seccion(titulo: String, vararg lineas: String) {
    Text(titulo, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Tinta,
        modifier = Modifier.semantics { heading() })
    lineas.forEach { Text("• $it", color = Tinta, fontSize = 15.sp) }
}

/** Las reglas, cortas y por partes. Se abre desde el inicio y desde la partida (botón ❓). */
@Composable
fun DialogoComoJugar(onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Arena,
        title = { Text("Cómo jugar", fontWeight = FontWeight.ExtraBold, color = Tinta) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Seccion("🎯 Objetivo",
                    "Hunde los barcos de los demás.",
                    "Gana el último jugador con barcos a flote.")
                Seccion("⚓ Empezar",
                    "Crea una sala (2, 3 o 4 jugadores) o únete con su código de 4 letras.",
                    "El anfitrión empieza cuando la sala está llena.")
                Seccion("🚢 Colocar barcos (3 minutos)",
                    "Toca un barco de la bandeja para ponerlo en tu zona.",
                    "Arrástralo para moverlo: sombra verde = cabe, roja = no cabe.",
                    "Tócalo para girarlo. Sácalo de tu zona para devolverlo a la bandeja.",
                    "Pueden ir pegados, pero no encima de otro barco ni de una isla.",
                    "Si se acaba el tiempo, se colocan solos.")
                Seccion("💥 Disparar",
                    "En tu turno, toca una casilla fuera de tu zona.",
                    "Tienes 20 segundos. Si pierdes 3 turnos seguidos, quedas eliminado.",
                    "💧 agua · 💥 tocado · ☠ hundido (se ve de quién era).")
                Seccion("♿ Sin tocar el mapa",
                    "En Ajustes activa \"Controles con botones\" para colocar y disparar con flechas.",
                    "Con TalkBack se activan solos.")
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text("Entendido", color = Tinta) } }
    )
}

/** Una fila de ajuste con interruptor. Toda la fila se puede pulsar (y TalkBack la lee como interruptor). */
@Composable
private fun FilaAjuste(
    titulo: String,
    detalle: String?,
    activo: Boolean,
    habilitado: Boolean = true,
    onCambio: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = activo, enabled = habilitado, role = Role.Switch, onValueChange = { onCambio() }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, color = Tinta, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (detalle != null) Text(detalle, color = Tinta, fontSize = 13.sp)
        }
        Switch(checked = activo, onCheckedChange = null, enabled = habilitado)
    }
}

/** Ajustes: sonido y accesibilidad. Se guardan en el móvil. */
@Composable
fun DialogoAjustes(estado: EstadoUi, vm: SalaViewModel, onCerrar: () -> Unit) {
    val conTalkBack = talkBackActivo()
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Arena,
        title = { Text("Ajustes", fontWeight = FontWeight.ExtraBold, color = Tinta) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilaAjuste("🎵 Música", null, estado.musicaActiva, onCambio = vm::alternarMusica)
                FilaAjuste("🔊 Efectos de sonido", null, estado.efectosActivos, onCambio = vm::alternarEfectos)
                FilaAjuste(
                    "♿ Controles con botones",
                    if (conTalkBack) "Siempre activados con TalkBack"
                    else "Colocar y disparar con flechas, sin tocar el mapa",
                    activo = estado.controlesBotones || conTalkBack,
                    habilitado = !conTalkBack,
                    onCambio = vm::alternarControlesBotones
                )
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text("Cerrar", color = Tinta) } }
    )
}

/** Botones pequeños ❓ y ⚙ para dentro de la partida (48 dp, con nombre para TalkBack). */
@Composable
fun BotonesAyudaPequenos(onComoJugar: () -> Unit, onAjustes: () -> Unit) {
    Row {
        OutlinedButton(onClick = onComoJugar, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("❓ Ayuda", color = Tinta, fontSize = 14.sp)
        }
        OutlinedButton(onClick = onAjustes, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("⚙ Ajustes", color = Tinta, fontSize = 14.sp)
        }
    }
}
