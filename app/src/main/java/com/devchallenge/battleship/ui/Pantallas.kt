package com.devchallenge.battleship.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devchallenge.battleship.data.Flota
import com.devchallenge.battleship.data.Jugador

// ---------------------------------------------------------------
// Estilo cartoon: mar de fondo, tarjetas blancas redondeadas, bordes gruesos
// ---------------------------------------------------------------

val Mar = Color(0xFF3BA4E0)
val MarOscuro = Color(0xFF1B6FA8)
val Tinta = Color(0xFF14213D)        // texto y contornos: contraste alto sobre blanco
val Arena = Color(0xFFFFF8E7)

/** Icono por número de jugador: el color nunca va solo (accesibilidad para daltónicos). */
fun iconoJugador(numero: Int) = when (numero) {
    1 -> "⚓"; 2 -> "★"; 3 -> "▲"; else -> "◆"
}

fun nombreIcono(numero: Int) = when (numero) {
    1 -> "ancla"; 2 -> "estrella"; 3 -> "triángulo"; else -> "rombo"
}

fun colorDesdeHex(hex: String): Color =
    Color(android.graphics.Color.parseColor(hex))

@Composable
fun FondoMar(contenido: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Mar, MarOscuro)))
            .safeDrawingPadding()      // respeta barra de estado, de navegación y teclado
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) { contenido() }
}

@Composable
fun TarjetaCartoon(modifier: Modifier = Modifier, contenido: @Composable () -> Unit) {
    Card(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .border(4.dp, Tinta, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Arena)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            contenido()
        }
    }
}

@Composable
fun BotonCartoon(
    texto: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    color: Color = Color(0xFFFFC93C),
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),          // zona táctil > 48dp
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Tinta),
        border = androidx.compose.foundation.BorderStroke(3.dp, Tinta)
    ) {
        Text(texto, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

@Composable
fun MensajeError(error: String?, onCerrar: () -> Unit) {
    if (error == null) return
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE3E3)),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Assertive }   // TalkBack lo lee al aparecer
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("⚠", fontSize = 20.sp, modifier = Modifier.semantics { contentDescription = "Aviso" })
            Spacer(Modifier.size(8.dp))
            Text(error, color = Tinta, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text("OK") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectorFlota(seleccionada: Flota, onElegir: (Flota) -> Unit) {
    Text("Tu flota", fontWeight = FontWeight.Bold, color = Tinta)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Flota.entries.chunked(2).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { flota ->
                    FilterChip(
                        selected = flota == seleccionada,
                        onClick = { onElegir(flota) },
                        label = { Text(flota.nombre) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------
// PANTALLA DE INICIO
// ---------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaInicio(estado: EstadoUi, vm: SalaViewModel) {
    var nJugadores by remember { mutableIntStateOf(2) }
    var codigo by remember { mutableStateOf("") }
    var verComoJugar by remember { mutableStateOf(false) }
    var verAjustes by remember { mutableStateOf(false) }

    if (verComoJugar) DialogoComoJugar { verComoJugar = false }
    if (verAjustes) DialogoAjustes(estado, vm) { verAjustes = false }

    FondoMar {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Hundir la flota",
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )

            // Reglas y ajustes, a un toque (antes la información estaba repartida por las pantallas)
            BotonesAyuda(onComoJugar = { verComoJugar = true }, onAjustes = { verAjustes = true },
                modifier = Modifier.widthIn(max = 480.dp))

            TarjetaCartoon {
                OutlinedTextField(
                    value = estado.nickname,
                    onValueChange = vm::cambiarNickname,
                    label = { Text("Tu nickname") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SelectorFlota(estado.flota, vm::elegirFlota)
            }

            TarjetaCartoon {
                Text("Crear sala", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
                    modifier = Modifier.semantics { heading() })
                Text("¿Cuántos jugadores?", color = Tinta)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(2, 3, 4).forEachIndexed { i, n ->
                        SegmentedButton(
                            selected = nJugadores == n,
                            onClick = { nJugadores = n },
                            shape = SegmentedButtonDefaults.itemShape(i, 3),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("$n") }
                    }
                }
                BotonCartoon("Crear sala", { vm.crearSala(nJugadores) }, enabled = !estado.ocupado)
            }

            TarjetaCartoon {
                Text("Unirse a una sala", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
                    modifier = Modifier.semantics { heading() })
                OutlinedTextField(
                    value = codigo,
                    onValueChange = { codigo = it.uppercase().filter { c -> c.isLetter() }.take(4) },
                    label = { Text("Código de 4 letras") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth()
                )
                BotonCartoon("Unirse", { vm.unirseSala(codigo) },
                    enabled = !estado.ocupado && codigo.length == 4,
                    color = Color(0xFF8BD3E6))
            }

            if (estado.ocupado) CircularProgressIndicator(color = Color.White)
            MensajeError(estado.error, vm::cerrarError)
        }
    }
}

// ---------------------------------------------------------------
// SALA DE ESPERA
// ---------------------------------------------------------------

@Composable
fun PantallaSalaEspera(estado: EstadoUi, vm: SalaViewModel) {
    val sala = estado.sala ?: return

    FondoMar {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TarjetaCartoon {
                Text("Código de la sala", color = Tinta, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
                Text(
                    sala.codigo,
                    fontSize = 56.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 8.sp,
                    color = Tinta,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        // TalkBack deletrea el código letra a letra
                        .semantics { contentDescription = "Código: " + sala.codigo.toList().joinToString(" ") }
                )
                Text(
                    "Jugadores: ${estado.jugadores.size} de ${sala.nJugadores}",
                    color = Tinta,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            TarjetaCartoon {
                Text("Tripulación", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Tinta,
                    modifier = Modifier.semantics { heading() })
                estado.jugadores.forEach { j -> FilaJugador(j, esHost = j.uid == sala.host, soyYo = j.uid == estado.miUid) }
                // Huecos libres
                repeat(sala.nJugadores - estado.jugadores.size) {
                    Text("· Esperando jugador…", color = Tinta.copy(alpha = 0.7f),
                        modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 12.dp))
                }
            }

            TarjetaCartoon {
                SelectorFlota(estado.flota, vm::elegirFlota)
            }

            if (estado.soyHost) {
                BotonCartoon(
                    if (estado.salaLlena) "¡Empezar partida!" else "Esperando a que se llene la sala",
                    vm::empezarPartida,
                    enabled = estado.salaLlena && !estado.ocupado,
                    color = Color(0xFF7BD389),
                    modifier = Modifier.widthIn(max = 480.dp)
                )
            } else {
                Text("El anfitrión empezará la partida cuando la sala esté llena",
                    color = Color.White, textAlign = TextAlign.Center)
            }

            OutlinedButton(
                onClick = vm::salirSala,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Salir de la sala", color = Color.White) }

            MensajeError(estado.error, vm::cerrarError)
        }
    }
}

@Composable
fun FilaJugador(j: Jugador, esHost: Boolean, soyYo: Boolean) {
    val color = colorDesdeHex(j.color)
    val descripcion = buildString {
        append("Jugador ${j.numero}, ${j.nickname}, icono ${nombreIcono(j.numero)}, flota ${Flota.desdeId(j.flota).nombre}")
        if (esHost) append(", anfitrión")
        if (soyYo) append(", eres tú")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) { contentDescription = descripcion },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(color, CircleShape)
                .border(3.dp, Tinta, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(iconoJugador(j.numero), fontSize = 22.sp, color = Tinta)
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                j.nickname + (if (soyYo) " (tú)" else ""),
                fontWeight = FontWeight.Bold, color = Tinta, fontSize = 17.sp
            )
            Text("J${j.numero} · ${Flota.desdeId(j.flota).nombre}", color = Tinta.copy(alpha = 0.8f))
        }
        if (esHost) Text("👑", fontSize = 22.sp)
    }
    Spacer(Modifier.height(4.dp))
}
