package com.nxtime.app.ui.components

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.nxtime.app.ui.util.MensajeUi
import com.nxtime.app.ui.util.resolver

/**
 * Dice que algo se ha hecho («Corrección aprobada.») y lo da por dicho.
 *
 * Nueve pantallas llevaban ese aviso en su estado y lo descartaban sin
 * enseñarlo (repaso del 4/12/2026): se aprobaba o se rechazaba algo, la
 * lista cambiaba —o no, si lo decidido seguía en ella— y la pantalla no
 * decía nada. Nunca fue una decisión: el aviso se escribía en cada
 * ViewModel y nadie lo pintaba.
 *
 * Un Toast y no un banner dentro de la pantalla: sobrevive a que la lista
 * se recargue debajo, no empuja el contenido y se va solo.
 *
 * [alMostrar] lo quita del estado, para que girar el móvil no lo repita.
 */
@Composable
fun AvisoDeHecho(aviso: MensajeUi?, alMostrar: () -> Unit) {
    val contexto = LocalContext.current
    val texto = aviso?.resolver()
    LaunchedEffect(aviso) {
        if (texto != null) {
            Toast.makeText(contexto, texto, Toast.LENGTH_SHORT).show()
            alMostrar()
        }
    }
}
