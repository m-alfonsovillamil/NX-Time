package com.nxtime.app.ui.ausencias

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nxtime.app.R
import com.nxtime.app.data.dto.TipoAusencia
import com.nxtime.app.ui.AppViewModelProvider
import com.nxtime.app.ui.components.BannerError
import com.nxtime.app.ui.components.BotonPrincipal
import com.nxtime.app.ui.components.ColumnaFormulario
import com.nxtime.app.ui.components.CampoFecha
import com.nxtime.app.ui.components.PantallaConBarra
import com.nxtime.app.ui.util.DateFormats
import com.nxtime.app.ui.util.etiqueta
import com.nxtime.app.ui.util.resolver
import java.time.LocalDate

@Composable
fun SolicitudScreen(
    onEnviada: () -> Unit,
    onVolver: () -> Unit,
    viewModel: SolicitudViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val estado by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(estado.enviada) {
        if (estado.enviada) onEnviada()
    }

    PantallaConBarra(
        titulo = stringResource(R.string.solicitud_titulo),
        onVolver = onVolver
    ) { modifier ->
        ColumnaFormulario(modifier = modifier) {

            estado.error?.let { BannerError(mensaje = it.resolver()) }

            SelectorTipo(
                seleccionado = estado.tipo,
                onSelecciona = viewModel::onTipoCambia
            )

            CampoFecha(
                etiqueta = stringResource(R.string.solicitud_desde),
                fecha = estado.fechaInicio,
                onElige = viewModel::onFechaInicioCambia
            )
            CampoFecha(
                etiqueta = stringResource(R.string.solicitud_hasta),
                fecha = estado.fechaFin,
                onElige = viewModel::onFechaFinCambia
            )

            // Medio día (ADR 063): solo cuando las dos fechas son el mismo
            // día. Con un rango se apaga sola, en vez de dejar que el
            // servidor rechace la petición.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = estado.pideMedioDia,
                        enabled = estado.unSoloDia,
                        role = Role.Switch,
                        onValueChange = viewModel::onMedioDiaCambia
                    )
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.solicitud_medio_dia),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.solicitud_medio_dia_ayuda),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Sin onCheckedChange: toda la fila es el interruptor, y así
                // el lector de pantalla lo anuncia con su texto.
                Switch(checked = estado.pideMedioDia, onCheckedChange = null, enabled = estado.unSoloDia)
            }

            OutlinedTextField(
                value = estado.motivo,
                onValueChange = viewModel::onMotivoCambia,
                label = { Text(stringResource(R.string.solicitud_motivo)) },
                minLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )

            BotonPrincipal(
                texto = stringResource(R.string.solicitud_enviar),
                onClick = viewModel::enviar,
                cargando = estado.cargando
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Elige el tipo de ausencia.
 *
 * Sustituye al `AutoCompleteTextView` con `ArrayAdapter` que mostraba
 * los nombres del enum en crudo ("FALLECIMIENTO_FAMILIAR"). El valor
 * que viaja al backend sigue siendo el enum; lo que cambia es lo que
 * lee la persona.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorTipo(
    seleccionado: TipoAusencia,
    onSelecciona: (TipoAusencia) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = abierto,
        onExpandedChange = { abierto = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        OutlinedTextField(
            value = stringResource(seleccionado.etiqueta),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.solicitud_tipo)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            TipoAusencia.entries.forEach { tipo ->
                DropdownMenuItem(
                    text = { Text(stringResource(tipo.etiqueta)) },
                    onClick = {
                        onSelecciona(tipo)
                        abierto = false
                    }
                )
            }
        }
    }
}
