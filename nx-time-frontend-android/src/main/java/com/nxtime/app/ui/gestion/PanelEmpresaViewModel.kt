package com.nxtime.app.ui.gestion

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxtime.app.R
import com.nxtime.app.data.dto.DepartamentoDTO
import com.nxtime.app.data.dto.EmpleadoSimpleDTO
import com.nxtime.app.data.dto.HorasProyectoDTO
import com.nxtime.app.data.dto.PanelEmpresaDTO
import com.nxtime.app.data.dto.ResumenAnaliticaDTO
import com.nxtime.app.data.network.ApiErrorParser
import com.nxtime.app.data.repository.AuthRepository
import com.nxtime.app.ui.util.DateFormats
import com.nxtime.app.ui.util.MensajeUi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.ResponseBody
import java.time.LocalDate
import java.time.YearMonth

data class PanelEmpresaUiState(
    val cargando: Boolean = true,
    val panel: PanelEmpresaDTO? = null,
    val empleados: List<EmpleadoSimpleDTO> = emptyList(),
    // En hora de España y no del dispositivo: un movil en otro huso, el dia
    // 1 a las 00:30, abriria el panel en el mes anterior. Misma politica que
    // el resto de la app (ver DateFormats).
    val mes: YearMonth = YearMonth.now(DateFormats.zona),
    val descargando: Boolean = false,
    val departamentos: List<DepartamentoDTO> = emptyList(),
    /**
     * Horas por proyecto del mes en curso (Fase D). Vacía si la empresa
     * no usa proyectos todavía, y entonces la sección no se pinta: una
     * gráfica sin barras no dice nada.
     */
    val horasPorProyecto: List<HorasProyectoDTO> = emptyList(),
    /**
     * Absentismo y puntualidad del mes (Fase B4). Null mientras carga o si
     * falló: la tarjeta no se pinta y el resto del panel sigue igual.
     */
    val analitica: ResumenAnaliticaDTO? = null,
    /**
     * Por qué no hay analítica cuando el servidor lo explica: un gestor sin
     * departamento recibe un 409 que dice que pida uno a RRHH. Eso sí se
     * enseña, en la propia tarjeta, porque es algo que puede arreglar.
     */
    val avisoAnalitica: MensajeUi? = null,
    val guardandoFicha: Boolean = false,
    val errorFicha: MensajeUi? = null,
    val error: MensajeUi? = null
)

/**
 * Panel de empresa: indicadores del mes, alta/baja de empleados y
 * descarga de los informes.
 *
 * Junta las tres cosas en una pantalla porque son el mismo trabajo: mirar
 * cómo va la empresa este mes y actuar sobre lo que salga. Separarlas
 * obligaría a navegar entre tres sitios para responder a un solo dato.
 */
class PanelEmpresaViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PanelEmpresaUiState())
    val uiState: StateFlow<PanelEmpresaUiState> = _uiState.asStateFlow()

    init {
        cargar()
    }

    fun cargar() {
        _uiState.update { it.copy(cargando = true, error = null) }
        cargarAnalitica()
        viewModelScope.launch {
            try {
                // Independientes: van a la vez, así la pantalla tarda lo
                // que la más lenta y no la suma de ambas.
                val panelDiferido = async { authRepository.getPanelEmpresa() }
                val empleadosDiferido = async { authRepository.getMisEmpleados() }
                val departamentosDiferido = async { authRepository.getDepartamentos() }
                // El mes de los proyectos es el ACTUAL, no el del
                // selector de informes: ese selector es solo para las
                // descargas, y los indicadores de arriba también hablan
                // del mes en curso.
                val ahora = YearMonth.now(DateFormats.zona)
                val proyectosDiferido =
                    async { authRepository.getHorasPorProyecto(ahora.year, ahora.monthValue) }
                val panel = panelDiferido.await()
                val empleados = empleadosDiferido.await()
                val departamentos = departamentosDiferido.await()
                val proyectos = proyectosDiferido.await()

                if (!panel.isSuccessful) {
                    _uiState.update {
                        it.copy(cargando = false, error = ApiErrorParser.mensajeDe(panel))
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        cargando = false,
                        panel = panel.body(),
                        empleados = empleados.body().orEmpty(),
                        departamentos = departamentos.body().orEmpty(),
                        // Si esta falla no se enseña error: el panel se
                        // ve igual sin la gráfica de proyectos, y un
                        // banner por algo secundario taparía los
                        // indicadores que sí cargaron.
                        horasPorProyecto = proyectos.body()?.proyectos.orEmpty()
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(cargando = false, error = ApiErrorParser.mensajeDeRed(e))
                }
            }
        }
    }

    /**
     * La tarjeta de analítica, en su propia corrutina y con su propio
     * `try`: es la consulta más lenta del servidor (la primera vez del día;
     * luego sale de caché) y no puede retrasar ni tumbar los indicadores,
     * que no dependen de ella.
     *
     * Solo el 409 se enseña. Cualquier otro fallo deja la tarjeta sin
     * pintar: un banner por un dato secundario taparía los que sí cargaron.
     */
    private fun cargarAnalitica() {
        viewModelScope.launch {
            try {
                val respuesta = authRepository.getResumenAnalitica()
                _uiState.update {
                    when {
                        respuesta.isSuccessful ->
                            it.copy(analitica = respuesta.body(), avisoAnalitica = null)
                        respuesta.code() == 409 ->
                            it.copy(analitica = null, avisoAnalitica = ApiErrorParser.mensajeDe(respuesta))
                        else -> it.copy(analitica = null, avisoAnalitica = null)
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(analitica = null, avisoAnalitica = null) }
            }
        }
    }

    fun cambiarMes(mes: YearMonth) = _uiState.update { it.copy(mes = mes) }

    fun descartarError() = _uiState.update { it.copy(error = null) }

    /**
     * Da de alta o de baja a un empleado.
     *
     * Al terminar se recarga la lista entera en vez de retocar el estado
     * en local: el alta/baja también mueve `empleadosActivos` del panel,
     * y dejar los dos números desincronizados en pantalla sería peor que
     * esperar medio segundo.
     */
    fun cambiarEstadoEmpleado(empleadoId: Long, activo: Boolean) {
        viewModelScope.launch {
            try {
                val respuesta = authRepository.cambiarEstadoEmpleado(empleadoId, activo)
                if (respuesta.isSuccessful) {
                    cargar()
                } else {
                    _uiState.update { it.copy(error = ApiErrorParser.mensajeDe(respuesta)) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = ApiErrorParser.mensajeDeRed(e)) }
            }
        }
    }

    fun descartarErrorDeFicha() = _uiState.update { it.copy(errorFicha = null) }

    /**
     * Crea un departamento.
     *
     * El nombre repetido lo rechaza el servidor con un 409 y su mensaje;
     * aquí solo se para el nombre vacío, que no merece un viaje.
     */
    fun crearDepartamento(nombre: String) {
        if (nombre.isBlank()) {
            _uiState.update { it.copy(error = MensajeUi.Recurso(R.string.empresa_departamento_vacio)) }
            return
        }
        viewModelScope.launch {
            try {
                val respuesta = authRepository.crearDepartamento(nombre.trim())
                if (respuesta.isSuccessful) {
                    cargar()
                } else {
                    _uiState.update { it.copy(error = ApiErrorParser.mensajeDe(respuesta)) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = ApiErrorParser.mensajeDeRed(e)) }
            }
        }
    }

    /**
     * Borra un departamento.
     *
     * No se comprueba aquí que esté vacío: el recuento que viene con
     * cada uno decide si se ofrece el botón, y el servidor sigue siendo
     * quien lo garantiza -- entre que se pintó la lista y se pulsa,
     * alguien puede haber metido gente dentro.
     */
    fun borrarDepartamento(id: Long) {
        viewModelScope.launch {
            try {
                val respuesta = authRepository.borrarDepartamento(id)
                if (respuesta.isSuccessful) {
                    cargar()
                } else {
                    _uiState.update { it.copy(error = ApiErrorParser.mensajeDe(respuesta)) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = ApiErrorParser.mensajeDeRed(e)) }
            }
        }
    }

    /**
     * Guarda la ficha de un empleado: jornada semanal y días de
     * vacaciones del año en curso.
     *
     * Valida en local antes de salir a la red, igual que hace
     * `AltaUsuarioViewModel`: el backend también lo comprueba (espeja
     * los CHECK de la base), pero un 400 de ida y vuelta para decir que
     * 61 horas no caben en una semana es un viaje que no hace falta.
     *
     * @param alGuardar se llama solo si el servidor acepta, para que la
     *   pantalla pueda cerrar el diálogo.
     */
    fun guardarFicha(
        empleadoId: Long,
        horas: String,
        dias: String,
        departamentoId: Long?,
        alGuardar: () -> Unit
    ) {
        val horasNormalizadas = horas.trim().replace(',', '.')
        val horasNumero = horasNormalizadas.toDoubleOrNull()
        if (horasNumero == null || horasNumero <= 0.0 || horasNumero > 60.0) {
            _uiState.update {
                it.copy(errorFicha = MensajeUi.Recurso(R.string.empresa_ficha_horas_invalidas))
            }
            return
        }

        val diasNumero = dias.trim().toIntOrNull()
        if (diasNumero == null || diasNumero < 0) {
            _uiState.update {
                it.copy(errorFicha = MensajeUi.Recurso(R.string.empresa_ficha_dias_invalidos))
            }
            return
        }

        _uiState.update { it.copy(guardandoFicha = true, errorFicha = null) }
        viewModelScope.launch {
            try {
                val respuesta = authRepository.configurarFichaEmpleado(
                    empleadoId, horasNormalizadas, diasNumero
                )
                // El departamento es otro endpoint y otra authority: se
                // manda aparte, y solo si la ficha ha ido bien.
                if (respuesta.isSuccessful) {
                    val departamento = authRepository.asignarDepartamento(empleadoId, departamentoId)
                    if (departamento.isSuccessful) {
                        _uiState.update { it.copy(guardandoFicha = false, errorFicha = null) }
                        alGuardar()
                    } else {
                        // La jornada y los días ya están guardados; el
                        // departamento no. Antes no se miraba esta respuesta:
                        // la ficha se cerraba como si todo hubiera ido bien y
                        // el cambio de departamento se perdía sin decirlo.
                        _uiState.update {
                            it.copy(guardandoFicha = false, errorFicha = ApiErrorParser.mensajeDe(departamento))
                        }
                    }
                    // Recargar en vez de retocar la lista en local, igual
                    // que el alta/baja: un solo camino de código.
                    cargar()
                } else {
                    _uiState.update {
                        it.copy(guardandoFicha = false, errorFicha = ApiErrorParser.mensajeDe(respuesta))
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(guardandoFicha = false, errorFicha = ApiErrorParser.mensajeDeRed(e))
                }
            }
        }
    }

    /**
     * Descarga el Excel de horas de la empresa del mes elegido.
     *
     * El fichero no se toca aquí: se devuelve el cuerpo al llamante, que
     * es quien tiene el `Context` para escribirlo. Un ViewModel que
     * guarda ficheros necesitaría el contexto de la aplicación y sería
     * mucho más difícil de probar.
     */
    fun descargarExcel(alTener: (ResponseBody, String) -> Unit) {
        val mes = _uiState.value.mes
        descargar(
            peticion = { authRepository.descargarExcelDeHoras(mes.year, mes.monthValue) },
            nombre = "horas-$mes.xlsx",
            alTener = alTener
        )
    }

    fun descargarPdf(empleadoId: Long, alTener: (ResponseBody, String) -> Unit) {
        val mes = _uiState.value.mes
        descargar(
            peticion = { authRepository.descargarPdfMensual(empleadoId, mes.year, mes.monthValue) },
            nombre = "registro-$empleadoId-$mes.pdf",
            alTener = alTener
        )
    }

    private fun descargar(
        peticion: suspend () -> retrofit2.Response<ResponseBody>,
        nombre: String,
        alTener: (ResponseBody, String) -> Unit
    ) {
        _uiState.update { it.copy(descargando = true, error = null) }
        viewModelScope.launch {
            try {
                val respuesta = peticion()
                val cuerpo = respuesta.body()
                if (respuesta.isSuccessful && cuerpo != null) {
                    alTener(cuerpo, nombre)
                    _uiState.update { it.copy(descargando = false) }
                } else {
                    _uiState.update {
                        it.copy(descargando = false, error = ApiErrorParser.mensajeDe(respuesta))
                    }
                }
            } catch (e: Exception) {
                /*
                 * Se registra la excepción real porque `mensajeDeRed`
                 * traduce CUALQUIER fallo a "no se ha podido conectar", y
                 * eso oculta la causa: el primer intento de descarga
                 * moría con un `EOFException` del interceptor de logging
                 * (ver RetrofitClient) y la pantalla solo decía que no
                 * había conexión, con el servidor respondiendo 200.
                 */
                Log.w("NxTimeInformes", "Fallo al descargar el informe", e)
                _uiState.update {
                    it.copy(descargando = false, error = ApiErrorParser.mensajeDeRed(e))
                }
            }
        }
    }

    companion object {
        /**
         * Los meses que se ofrecen: este y los once anteriores. Hacia
         * adelante no hay nada que informar, y un selector abierto
         * invitaría a pedir un informe vacío.
         */
        fun mesesDisponibles(
            hoy: LocalDate = LocalDate.now(DateFormats.zona)
        ): List<YearMonth> {
            val actual = YearMonth.from(hoy)
            return (0..11).map { actual.minusMonths(it.toLong()) }
        }
    }
}
