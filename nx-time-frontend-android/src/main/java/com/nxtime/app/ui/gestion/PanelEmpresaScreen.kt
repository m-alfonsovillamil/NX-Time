package com.nxtime.app.ui.gestion

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nxtime.app.BuildConfig
import com.nxtime.app.R
import com.nxtime.app.data.dto.DepartamentoDTO
import com.nxtime.app.data.dto.EmpleadoSimpleDTO
import com.nxtime.app.data.dto.ResumenAnaliticaDTO
import com.nxtime.app.ui.AppViewModelProvider
import com.nxtime.app.ui.components.BannerError
import com.nxtime.app.ui.components.BarraDeHoras
import com.nxtime.app.ui.components.EstadoCargando
import com.nxtime.app.ui.components.EstadoErrorPantalla
import com.nxtime.app.ui.components.PantallaConBarra
import com.nxtime.app.ui.informes.MIME_EXCEL
import com.nxtime.app.ui.informes.MIME_PDF
import com.nxtime.app.ui.informes.compartirInforme
import com.nxtime.app.ui.informes.guardarEnCache
import com.nxtime.app.ui.theme.elevacionDeTarjeta
import com.nxtime.app.ui.util.DateFormats
import com.nxtime.app.ui.util.MensajeUi
import com.nxtime.app.ui.util.resolver
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import okhttp3.ResponseBody

/**
 * Panel de empresa: cómo va el mes, quién está de alta y los informes.
 *
 * @param puedeGestionarEmpleados si se ofrece el alta/baja
 *   (`empleado:gestionar`, RRHH y ADMIN).
 * @param puedeConfigurarEmpleados si se ofrece editar la ficha
 *   (`empleado:configurar`). Authority distinta de la anterior aunque
 *   hoy la tengan los mismos roles: desactivar una cuenta y fijar la
 *   jornada contractual de alguien no son la misma operación.
 * @param puedeExportar si se ofrecen los informes (`informe:exportar`,
 *   mismos roles). Van separados porque son authorities distintas en el
 *   backend, aunque hoy coincidan los roles que las tienen.
 */
@Composable
fun PanelEmpresaScreen(
    onVolver: () -> Unit,
    puedeGestionarEmpleados: Boolean,
    puedeConfigurarEmpleados: Boolean,
    puedeExportar: Boolean,
    puedeVerAnalitica: Boolean,
    viewModel: PanelEmpresaViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val estado by viewModel.uiState.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var aDarDeBaja by remember { mutableStateOf<EmpleadoSimpleDTO?>(null) }
    var aConfigurar by remember { mutableStateOf<EmpleadoSimpleDTO?>(null) }
    var aBorrarDepartamento by remember { mutableStateOf<DepartamentoDTO?>(null) }

    /*
     * Escribir el fichero necesita el Context, que no tiene por qué estar
     * en el ViewModel: este devuelve el cuerpo de la descarga y aquí se
     * guarda y se abre.
     */
    val textoSinVisor = stringResource(R.string.empresa_sin_visor)
    fun abrir(cuerpo: ResponseBody, nombre: String, tipoMime: String) {
        alcance.launch {
            val fichero = guardarEnCache(contexto, cuerpo, nombre)
            try {
                compartirInforme(contexto, fichero, tipoMime)
            } catch (e: ActivityNotFoundException) {
                // Un emulador limpio no trae visor de Excel ni de PDF. El
                // informe ya está descargado, así que se avisa en vez de
                // dejar que la excepción tire la app.
                Toast.makeText(contexto, textoSinVisor, Toast.LENGTH_LONG).show()
            }
        }
    }

    PantallaConBarra(titulo = stringResource(R.string.empresa_titulo), onVolver = onVolver) { modifier ->
        when {
            // La rueda solo en la primera carga. Al recargar tras dar de baja
            // o crear un departamento, el panel se queda donde estaba y no
            // vuelve arriba.
            estado.cargando && estado.panel == null -> EstadoCargando(modifier)

            estado.panel == null -> EstadoErrorPantalla(
                mensaje = estado.error?.resolver().orEmpty(),
                onReintentar = viewModel::cargar,
                modifier = modifier
            )

            else -> Column(modifier = modifier.fillMaxSize()) {
                // El error es un banner y no una pantalla entera: el panel ya
                // cargó, y un fallo al descargar o al dar de baja no debe
                // borrar los datos que sí están. Y va FUERA de lo que se
                // desplaza: los botones que fallan (el PDF, la baja, los
                // departamentos) están abajo, y dentro quedaba arriba, fuera
                // de la vista (5/12/2026). «Reintentar» recarga el panel.
                estado.error?.let { mensaje ->
                    BannerError(mensaje = mensaje.resolver(), onReintentar = viewModel::cargar)
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Indicadores(estado)

                    if (puedeVerAnalitica) {
                        TarjetaAnalitica(estado.analitica, estado.avisoAnalitica)
                    }

                    if (puedeExportar) {
                        Spacer(Modifier.height(20.dp))
                        SelectorDeMes(estado.mes, viewModel::cambiarMes)
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(
                            onClick = { viewModel.descargarExcel { c, n -> abrir(c, n, MIME_EXCEL) } },
                            enabled = !estado.descargando,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.empresa_descargar_excel))
                        }
                    }

                    if (puedeGestionarEmpleados) {
                        Spacer(Modifier.height(24.dp))
                        Departamentos(
                            departamentos = estado.departamentos,
                            onCrear = viewModel::crearDepartamento,
                            onBorrar = { aBorrarDepartamento = it }
                        )
                    }

                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.empresa_plantilla),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(8.dp))

                    estado.empleados.forEach { empleado ->
                        FilaEmpleado(
                            empleado = empleado,
                            puedeGestionar = puedeGestionarEmpleados,
                            puedeConfigurar = puedeConfigurarEmpleados,
                            puedeExportar = puedeExportar,
                            descargando = estado.descargando,
                            onConfigurar = { aConfigurar = empleado },
                            onCambiaEstado = { activo ->
                                if (activo) {
                                    viewModel.cambiarEstadoEmpleado(empleado.id, true)
                                } else {
                                    // Dar de baja pide confirmación; reactivar
                                    // no: deshacer una baja no tiene coste.
                                    aDarDeBaja = empleado
                                }
                            },
                            onDescargaPdf = {
                                viewModel.descargarPdf(empleado.id) { c, n -> abrir(c, n, MIME_PDF) }
                            }
                        )
                    }
                }
            }
        }
    }

    aDarDeBaja?.let { empleado ->
        AlertDialog(
            onDismissRequest = { aDarDeBaja = null },
            title = { Text(stringResource(R.string.empresa_baja_titulo, empleado.nombre)) },
            text = { Text(stringResource(R.string.empresa_baja_texto)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.cambiarEstadoEmpleado(empleado.id, false)
                    aDarDeBaja = null
                }) {
                    Text(stringResource(R.string.empresa_baja_confirmar))
                }
            },
            dismissButton = {
                TextButton(onClick = { aDarDeBaja = null }) {
                    Text(stringResource(R.string.cancelar))
                }
            }
        )
    }

    aBorrarDepartamento?.let { departamento ->
        AlertDialog(
            onDismissRequest = { aBorrarDepartamento = null },
            title = { Text(stringResource(R.string.empresa_departamento_borrar_titulo, departamento.nombre)) },
            text = { Text(stringResource(R.string.empresa_departamento_borrar_texto)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.borrarDepartamento(departamento.id)
                    aBorrarDepartamento = null
                }) { Text(stringResource(R.string.empresa_departamento_borrar)) }
            },
            dismissButton = {
                TextButton(onClick = { aBorrarDepartamento = null }) {
                    Text(stringResource(R.string.cancelar))
                }
            }
        )
    }

    aConfigurar?.let { empleado ->
        DialogoFicha(
            empleado = empleado,
            departamentos = estado.departamentos,
            guardando = estado.guardandoFicha,
            error = estado.errorFicha,
            onCerrar = {
                aConfigurar = null
                viewModel.descartarErrorDeFicha()
            },
            onGuardar = { horas, dias, departamentoId ->
                viewModel.guardarFicha(empleado.id, horas, dias, departamentoId) { aConfigurar = null }
            }
        )
    }
}

/**
 * Jornada semanal y días de vacaciones de un empleado.
 *
 * Un diálogo y no una pantalla propia: son dos campos numéricos, y el
 * panel ya usa este mismo patrón para la baja. Una ruta nueva con su
 * argumento, su `navArgument` y su ViewModel sería más andamiaje que
 * formulario.
 */
@Composable
private fun DialogoFicha(
    empleado: EmpleadoSimpleDTO,
    departamentos: List<DepartamentoDTO>,
    guardando: Boolean,
    error: MensajeUi?,
    onCerrar: () -> Unit,
    onGuardar: (String, String, Long?) -> Unit
) {
    // La clave es el empleado: al abrir la fila de otro, los campos se
    // reinician con SUS valores en vez de arrastrar los del anterior.
    var horas by remember(empleado.id) { mutableStateOf(empleado.horasSemanales) }
    var dias by remember(empleado.id) { mutableStateOf(empleado.diasVacaciones.toString()) }
    var departamentoId by remember(empleado.id) { mutableStateOf(empleado.departamentoId) }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.empresa_ficha_titulo, empleado.nombre)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = horas,
                    onValueChange = { horas = it },
                    label = { Text(stringResource(R.string.empresa_ficha_horas)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dias,
                    onValueChange = { dias = it },
                    label = { Text(stringResource(R.string.empresa_ficha_dias)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (departamentos.isNotEmpty()) {
                    SelectorDeDepartamento(
                        departamentos = departamentos,
                        seleccionado = departamentoId,
                        onSelecciona = { departamentoId = it }
                    )
                }
                Text(
                    text = stringResource(R.string.empresa_ficha_ayuda),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (error != null) {
                    Text(
                        text = error.resolver(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onGuardar(horas, dias, departamentoId) }, enabled = !guardando) {
                Text(stringResource(R.string.empresa_ficha_guardar))
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) {
                Text(stringResource(R.string.empresa_ficha_cancelar))
            }
        }
    )
}

@Composable
private fun Indicadores(estado: PanelEmpresaUiState) {
    val panel = estado.panel ?: return

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Indicador(
            etiqueta = stringResource(R.string.empresa_empleados_activos),
            valor = panel.empleadosActivos.toString(),
            modifier = Modifier.weight(1f)
        )
        Indicador(
            etiqueta = stringResource(R.string.empresa_horas_mes),
            valor = DateFormats.minutos(panel.minutosMesEmpresa),
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Indicador(
            etiqueta = stringResource(R.string.empresa_ausencias_pendientes),
            valor = panel.ausenciasPendientes.toString(),
            modifier = Modifier.weight(1f)
        )
        Indicador(
            etiqueta = stringResource(R.string.empresa_incidencias),
            valor = panel.incidenciasAbiertas.toString(),
            // Las incidencias abiertas son trabajo pendiente real, no un
            // dato informativo: cuando las hay, la tarjeta lo dice en
            // rojo para que no pase desapercibida entre las demás.
            alerta = panel.incidenciasAbiertas > 0,
            ayuda = stringResource(R.string.empresa_incidencias_ayuda),
            modifier = Modifier.weight(1f)
        )
    }

    if (panel.horasPorEmpleado.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.empresa_horas_por_empleado),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(8.dp))
        /*
         * La escala se fija con la MEDIA del equipo como referencia, no
         * solo con el máximo. Con barras proporcionales al mayor, quien
         * más ha trabajado siempre llena la barra y todos los demás se
         * ven "cortos": el gráfico dice quién trabaja más, que ya se lee
         * en los números, y no dice lo único que importa -- quién se sale
         * de lo normal.
         *
         * El tope de la escala es el mayor entre el máximo y la media,
         * para que la marca de la media siempre caiga dentro del dibujo.
         */
        val media = panel.horasPorEmpleado.sumOf { it.minutos } / panel.horasPorEmpleado.size
        val maximo = panel.horasPorEmpleado.maxOf { it.minutos }.coerceAtLeast(1)
        val tope = maxOf(maximo, media).coerceAtLeast(1)

        panel.horasPorEmpleado.forEach { fila ->
            BarraDeHoras(
                etiqueta = if (fila.activo == false) stringResource(R.string.empresa_de_baja, fila.nombre) else fila.nombre,
                minutos = fila.minutos,
                proporcion = fila.minutos.toFloat() / tope,
                proporcionMedia = media.toFloat() / tope,
                porEncimaDeLaMedia = fila.minutos > media
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.empresa_media_equipo, DateFormats.minutos(media)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    /*
     * Horas por proyecto (Fase D), con la MISMA barra que las de arriba.
     *
     * Solo se pinta si hay proyectos con horas: una empresa que no los
     * usa no tiene por qué ver una sección vacía preguntándose qué le
     * falta por rellenar.
     *
     * La etiqueta es el código y no el nombre: "NX-2026-04" cabe en la
     * barra y es lo que identifica al proyecto en un informe, mientras
     * que un nombre largo se recortaría a la mitad.
     */
    if (estado.horasPorProyecto.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.proyectos_horas_por_proyecto),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(8.dp))

        val mediaProyectos =
            estado.horasPorProyecto.sumOf { it.minutos } / estado.horasPorProyecto.size
        val maximoProyectos = estado.horasPorProyecto.maxOf { it.minutos }.coerceAtLeast(1)
        val topeProyectos = maxOf(maximoProyectos, mediaProyectos).coerceAtLeast(1)

        estado.horasPorProyecto.forEach { fila ->
            BarraDeHoras(
                etiqueta = fila.codigo,
                minutos = fila.minutos,
                proporcion = fila.minutos.toFloat() / topeProyectos,
                proporcionMedia = mediaProyectos.toFloat() / topeProyectos,
                porEncimaDeLaMedia = fila.minutos > mediaProyectos
            )
        }
    }
}

/**
 * Absentismo y puntualidad del mes (Fase B4): dos porcentajes y de qué.
 *
 * Es lo único de la analítica que entra en la app. El desglose por
 * departamento o por persona es una tabla que no cabe en 400 dp y cuyo
 * público trabaja sentado; va a la web (ADR 026). Desde la versión 9 hay
 * enlace "ver el detalle": la página de la web ya existe (fase W7), y abre
 * en el navegador; sin sesión en la web, pasa por su login y vuelve a ella.
 */
@Composable
private fun TarjetaAnalitica(analitica: ResumenAnaliticaDTO?, aviso: MensajeUi?) {
    if (analitica == null && aviso == null) return

    Spacer(Modifier.height(12.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = elevacionDeTarjeta(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.analitica_titulo),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(8.dp))
            if (analitica == null) {
                Text(
                    text = aviso?.resolver().orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CifraAnalitica(
                    etiqueta = stringResource(R.string.analitica_absentismo),
                    valor = porcentaje(analitica.absentismo),
                    modifier = Modifier.weight(1f)
                )
                CifraAnalitica(
                    etiqueta = stringResource(R.string.analitica_puntualidad),
                    valor = porcentaje(analitica.puntualidad),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            val ventana = analitica.ventana
            val quien = ventana.departamento
                ?: stringResource(R.string.analitica_toda_la_empresa)
            Text(
                text = if (ventana.evaluadoHasta == null) {
                    stringResource(R.string.analitica_sin_dias)
                } else {
                    stringResource(
                        R.string.analitica_alcance, DateFormats.fechaCorta(ventana.evaluadoHasta), quien
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.analitica_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val navegador = LocalUriHandler.current
            TextButton(onClick = { navegador.openUri(BuildConfig.WEB_URL + "analitica") }) {
                Text(stringResource(R.string.analitica_ver_detalle))
            }
        }
    }
}

@Composable
private fun CifraAnalitica(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = etiqueta,
            style = MaterialTheme.typography.labelMedium,
            color = LocalContentColor.current.copy(alpha = 0.75f)
        )
        Text(text = valor, style = MaterialTheme.typography.headlineSmall)
    }
}

/**
 * "4,2 %" con coma decimal, o una raya si no hay cifra: el día 1 del mes no
 * se puede decir nada, y un "0,0 %" afirmaría que nadie ha faltado.
 */
internal fun porcentaje(valor: Double?): String =
    if (valor == null) "—" else String.format(Locale.forLanguageTag("es-ES"), "%.1f %%", valor)

@Composable
private fun Indicador(
    etiqueta: String,
    valor: String,
    modifier: Modifier = Modifier,
    alerta: Boolean = false,
    ayuda: String? = null
) {
    Card(
        modifier = modifier,
        elevation = elevacionDeTarjeta(),
        colors = CardDefaults.cardColors(
            containerColor = if (alerta) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            contentColor = if (alerta) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = etiqueta,
                style = MaterialTheme.typography.labelMedium,
                color = LocalContentColor.current.copy(alpha = 0.75f)
            )
            Spacer(Modifier.height(4.dp))
            Text(text = valor, style = MaterialTheme.typography.headlineSmall)
            if (alerta && ayuda != null) {
                Spacer(Modifier.height(4.dp))
                Text(text = ayuda, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorDeMes(mes: YearMonth, onCambia: (YearMonth) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val meses = remember { PanelEmpresaViewModel.mesesDisponibles() }

    ExposedDropdownMenuBox(
        expanded = abierto,
        onExpandedChange = { abierto = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = mes.formateado(),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.empresa_mes)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            meses.forEach { opcion ->
                DropdownMenuItem(
                    text = { Text(opcion.formateado()) },
                    onClick = { onCambia(opcion); abierto = false }
                )
            }
        }
    }
}

@Composable
private fun FilaEmpleado(
    empleado: EmpleadoSimpleDTO,
    puedeGestionar: Boolean,
    puedeConfigurar: Boolean,
    puedeExportar: Boolean,
    descargando: Boolean,
    onConfigurar: () -> Unit,
    onCambiaEstado: (Boolean) -> Unit,
    onDescargaPdf: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = empleado.nombre, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = if (empleado.activo) {
                        empleado.email
                    } else {
                        stringResource(R.string.empresa_empleado_inactivo)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (empleado.activo) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                // La ficha se enseña siempre, aunque no se pueda editar:
                // saber la jornada de alguien es parte de llevar un
                // equipo, cambiarla es cosa de RRHH.
                Text(
                    text = stringResource(
                        R.string.empresa_ficha_resumen,
                        empleado.horasSemanales,
                        empleado.diasVacaciones
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (puedeConfigurar) {
                IconButton(onClick = onConfigurar) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = stringResource(
                            R.string.empresa_ficha_editar, empleado.nombre
                        )
                    )
                }
            }
            if (puedeExportar) {
                TextButton(onClick = onDescargaPdf, enabled = !descargando) {
                    Text(stringResource(R.string.empresa_descargar_pdf))
                }
            }
            if (puedeGestionar) {
                // Va solo, entre botones: sin esto el lector de pantalla
                // decía «interruptor» sin decir de qué ni de quién.
                val etiqueta = stringResource(R.string.empresa_interruptor_activo, empleado.nombre)
                Switch(
                    checked = empleado.activo,
                    onCheckedChange = onCambiaEstado,
                    modifier = Modifier.semantics { contentDescription = etiqueta }
                )
            }
        }
        HorizontalDivider()
    }
}

/** "septiembre de 2026", en español y con la inicial en mayúscula. */
private fun YearMonth.formateado(): String {
    val es = Locale.forLanguageTag("es-ES")
    val texto = format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", es))
    return texto.replaceFirstChar { it.titlecase(es) }
}

/**
 * Departamentos de la empresa: lista, alta y borrado.
 *
 * El botón de borrar solo aparece cuando el departamento está vacío. El
 * recuento viene con cada uno justo para eso: enterarse por un 409
 * después de pulsar es peor que no poder pulsar. El servidor lo sigue
 * comprobando de todas formas — entre que se pinta la lista y se pulsa,
 * alguien puede haber metido gente dentro.
 */
@Composable
private fun Departamentos(
    departamentos: List<DepartamentoDTO>,
    onCrear: (String) -> Unit,
    onBorrar: (DepartamentoDTO) -> Unit
) {
    var nuevo by remember { mutableStateOf("") }

    Text(
        text = stringResource(R.string.empresa_departamentos),
        style = MaterialTheme.typography.titleMedium
    )
    Spacer(Modifier.height(8.dp))

    if (departamentos.isEmpty()) {
        Text(
            text = stringResource(R.string.empresa_departamentos_vacio),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    departamentos.forEach { departamento ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(departamento.nombre, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = pluralStringResource(
                        R.plurals.empresa_departamento_empleados,
                        departamento.empleados.toInt(),
                        departamento.empleados
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (departamento.empleados == 0L) {
                IconButton(onClick = { onBorrar(departamento) }) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(
                            R.string.empresa_departamento_borrar_desc, departamento.nombre
                        )
                    )
                }
            }
        }
        HorizontalDivider()
    }

    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = nuevo,
            onValueChange = { nuevo = it },
            label = { Text(stringResource(R.string.empresa_departamento_nuevo)) },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        TextButton(
            onClick = {
                onCrear(nuevo)
                nuevo = ""
            },
            enabled = nuevo.isNotBlank()
        ) {
            Text(stringResource(R.string.empresa_departamento_anadir))
        }
    }
}

/** Desplegable de departamento, con "ninguno" como opción de verdad. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorDeDepartamento(
    departamentos: List<DepartamentoDTO>,
    seleccionado: Long?,
    onSelecciona: (Long?) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    val sinDepartamento = stringResource(R.string.empresa_departamento_ninguno)
    val texto = departamentos.firstOrNull { it.id == seleccionado }?.nombre ?: sinDepartamento

    ExposedDropdownMenuBox(expanded = abierto, onExpandedChange = { abierto = !abierto }) {
        OutlinedTextField(
            value = texto,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.perfil_departamento)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            // "Ninguno" no es un hueco: es cómo se saca a alguien de su
            // departamento sin borrar el departamento.
            DropdownMenuItem(
                text = { Text(sinDepartamento) },
                onClick = { onSelecciona(null); abierto = false }
            )
            departamentos.forEach { departamento ->
                DropdownMenuItem(
                    text = { Text(departamento.nombre) },
                    onClick = { onSelecciona(departamento.id); abierto = false }
                )
            }
        }
    }
}
