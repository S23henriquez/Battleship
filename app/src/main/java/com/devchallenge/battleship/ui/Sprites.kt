package com.devchallenge.battleship.ui

import androidx.annotation.DrawableRes
import com.devchallenge.battleship.R

/** Sprite (Vector Drawable) de un barco según la flota y el diseño ("4a", "3b"...). */
@DrawableRes
fun spriteBarco(flota: String, diseno: String): Int = when ("${flota}_$diseno") {
    "pirata_4a" -> R.drawable.pirata_4a
    "pirata_4b" -> R.drawable.pirata_4b
    "pirata_3a" -> R.drawable.pirata_3a
    "pirata_3b" -> R.drawable.pirata_3b
    "pirata_2a" -> R.drawable.pirata_2a
    "pirata_2b" -> R.drawable.pirata_2b
    "vikinga_4a" -> R.drawable.vikinga_4a
    "vikinga_4b" -> R.drawable.vikinga_4b
    "vikinga_3a" -> R.drawable.vikinga_3a
    "vikinga_3b" -> R.drawable.vikinga_3b
    "vikinga_2a" -> R.drawable.vikinga_2a
    "vikinga_2b" -> R.drawable.vikinga_2b
    "juguetes_4a" -> R.drawable.juguetes_4a
    "juguetes_4b" -> R.drawable.juguetes_4b
    "juguetes_3a" -> R.drawable.juguetes_3a
    "juguetes_3b" -> R.drawable.juguetes_3b
    "juguetes_2a" -> R.drawable.juguetes_2a
    "juguetes_2b" -> R.drawable.juguetes_2b
    "futurista_4a" -> R.drawable.futurista_4a
    "futurista_4b" -> R.drawable.futurista_4b
    "futurista_3a" -> R.drawable.futurista_3a
    "futurista_3b" -> R.drawable.futurista_3b
    "futurista_2a" -> R.drawable.futurista_2a
    "futurista_2b" -> R.drawable.futurista_2b
    else -> R.drawable.pirata_2a
}

/** Pecio (barco hundido): es el mismo para todas las flotas. */
@DrawableRes
fun spritePecio(tamano: Int): Int = when (tamano) {
    4 -> R.drawable.pecio_4
    3 -> R.drawable.pecio_3
    else -> R.drawable.pecio_2
}
