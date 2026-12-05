package com.devchallenge.battleship

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.devchallenge.battleship.ui.FondoMar
import com.devchallenge.battleship.ui.GestorSonido
import com.devchallenge.battleship.ui.Pantalla
import com.devchallenge.battleship.ui.PantallaInicio
import com.devchallenge.battleship.ui.PantallaMapa
import com.devchallenge.battleship.ui.PantallaSalaEspera
import com.devchallenge.battleship.ui.SalaViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                App()
            }
        }
    }
}

@Composable
fun App(vm: SalaViewModel = viewModel()) {
    val estado by vm.estado.collectAsStateWithLifecycle()

    // Música y efectos según lo que pasa en la partida (fase 6)
    GestorSonido(estado)

    when (estado.pantalla) {
        Pantalla.CARGANDO -> FondoMar {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        }
        Pantalla.INICIO -> PantallaInicio(estado, vm)
        Pantalla.SALA_ESPERA -> PantallaSalaEspera(estado, vm)
        Pantalla.MAPA -> PantallaMapa(estado, vm)
    }
}
