package com.nxtime.app.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Por qué ha fallado lo que se lanzó desde un diálogo, **dentro** del diálogo.
 *
 * El error de la pantalla se pinta en la pantalla, y un diálogo abierto la
 * tapa: se pulsaba «Presentarme» o «Enviar», fallaba y no se veía nada
 * (repaso del 4/12/2026). Va arriba del contenido y no al final, porque un
 * expediente con una conversación larga se desplaza y abajo no se vería.
 *
 * Con `liveRegion`, para que el lector de pantalla lo diga al aparecer.
 */
@Composable
fun ErrorEnDialogo(mensaje: String?, modifier: Modifier = Modifier) {
    if (mensaje == null) return
    Text(
        text = mensaje,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .padding(bottom = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}
