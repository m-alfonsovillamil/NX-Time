package com.nxtime.app.ui.ausencias

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxtime.app.data.dto.RespuestaAusencia
import com.nxtime.app.data.network.ApiErrorParser
import com.nxtime.app.data.network.Paginas
import com.nxtime.app.data.repository.AuthRepository
import com.nxtime.app.ui.util.MensajeUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AusenciasUiState(
    val cargando: Boolean = true,
    val peticiones: List<RespuestaAusencia> = emptyList(),
    val filtro: FiltroAusencias = FiltroAusencias(),
    val error: MensajeUi? = null,
    /** Id de la que se está cancelando ahora mismo (ADR 058). */
    val cancelando: Long? = null,
    /** Lo que dijo el servidor al no dejar cancelar; aparte de [error], que deja la pantalla sin lista. */
    val errorAlCancelar: MensajeUi? = null
) {
    /** Lo que se pinta: las peticiones que pasan el filtro. */
    val visibles: List<RespuestaAusencia> get() = FiltroAusencias.filtrar(peticiones, filtro)
}

/** Las ausencias que ha pedido el propio empleado, con su estado. */
class AusenciasViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AusenciasUiState())
    val uiState: StateFlow<AusenciasUiState> = _uiState.asStateFlow()

    init {
        cargar()
    }

    /**
     * El filtro se conserva al recargar: tirar para refrescar no debe
     * devolver la lista entera a quien estaba mirando sus vacaciones de 2025.
     */
    fun cambiarFiltro(filtro: FiltroAusencias) = _uiState.update { it.copy(filtro = filtro) }

    fun quitarFiltros() = _uiState.update { it.copy(filtro = FiltroAusencias()) }

    /**
     * Retira una ausencia propia (ADR 058). Si se puede ya lo ha dicho el
     * servidor en `puedoCancelar`; aquí solo se manda y se recarga, para ver
     * el estado nuevo y quién la canceló.
     */
    fun cancelar(peticionId: Long, motivo: String?) {
        _uiState.update { it.copy(cancelando = peticionId, errorAlCancelar = null) }
        viewModelScope.launch {
            try {
                val respuesta = authRepository.cancelarAusencia(peticionId, motivo)
                if (respuesta.isSuccessful) {
                    _uiState.update { it.copy(cancelando = null) }
                    cargar()
                } else {
                    // El servidor la ha rechazado (ya empezó, o alguien la
                    // resolvió mientras tanto): se vuelve a pedir la lista
                    // para que no siga ofreciendo lo que ya no vale, y el
                    // motivo se queda a la vista.
                    _uiState.update { it.copy(cancelando = null, errorAlCancelar = ApiErrorParser.mensajeDe(respuesta)) }
                    cargar()
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(cancelando = null, errorAlCancelar = ApiErrorParser.mensajeDeRed(e)) }
            }
        }
    }

    /** El «Reintentar» del error de cancelar: lo olvida y vuelve a pedir la lista. */
    fun reintentar() {
        _uiState.update { it.copy(errorAlCancelar = null) }
        cargar()
    }

    fun cargar() {
        _uiState.update { it.copy(cargando = true, error = null) }
        viewModelScope.launch {
            try {
                // Todas las páginas: el filtro de año, tipo y estado es local,
                // y filtrar solo la primera página escondería las de años
                // anteriores. Las de una persona son pocas decenas.
                val respuesta = Paginas.todas { pagina ->
                    authRepository.getMisPeticiones(pagina = pagina, tamano = Paginas.TAMANO_MAXIMO)
                }
                val cuerpo = respuesta.body()
                if (respuesta.isSuccessful && cuerpo != null) {
                    _uiState.update {
                        it.copy(cargando = false, peticiones = cuerpo, error = null)
                    }
                } else {
                    _uiState.update {
                        it.copy(cargando = false, error = ApiErrorParser.mensajeDe(respuesta))
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(cargando = false, error = ApiErrorParser.mensajeDeRed(e))
                }
            }
        }
    }
}
