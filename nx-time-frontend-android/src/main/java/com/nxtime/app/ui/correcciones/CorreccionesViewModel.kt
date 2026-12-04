package com.nxtime.app.ui.correcciones

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxtime.app.R
import com.nxtime.app.data.dto.CorreccionDTO
import com.nxtime.app.data.network.ApiErrorParser
import com.nxtime.app.data.repository.AuthRepository
import com.nxtime.app.ui.util.EstadoDePaginas
import com.nxtime.app.ui.util.MensajeUi
import com.nxtime.app.ui.util.pedirSiguiente
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.Response

data class CorreccionesUiState(
    val cargando: Boolean = false,
    /** Las que me toca resolver a mí. */
    val pendientes: List<CorreccionDTO> = emptyList(),
    /** Las que he pedido yo, para ver en qué han quedado. */
    val mias: List<CorreccionDTO> = emptyList(),
    /** Las mías van por páginas (Fase A7); las pendientes no: son trabajo por hacer. */
    val paginasMias: EstadoDePaginas = EstadoDePaginas(),
    /** Hay una decisión viajando: mientras, los botones se apagan y no se manda otra. */
    val enviando: Boolean = false,
    val error: MensajeUi? = null,
    val aviso: MensajeUi? = null
)

/**
 * Las correcciones de fichaje que me afectan (Fase E).
 *
 * Dos listas en una pantalla porque son las dos caras de lo mismo: lo
 * que espera por mí y lo que yo espero de otros. Y la primera mezcla a
 * propósito las de mi equipo con las que alguien ha pedido sobre MIS
 * fichajes: para quien mira son la misma cosa —cosas que tiene que
 * decidir—, aunque por debajo lleguen por caminos distintos.
 *
 * **La app no decide quién puede resolver qué.** Cada solicitud viene
 * con `puedoResolver` y `puedoDisputar` ya calculados por el servidor,
 * porque la regla depende de quién pidió la corrección y tenerla
 * duplicada aquí es garantizar que las dos copias acaben discrepando.
 */
class CorreccionesViewModel(private val authRepository: AuthRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(CorreccionesUiState())
    val uiState: StateFlow<CorreccionesUiState> = _uiState.asStateFlow()

    init {
        cargar()
    }

    fun cargar() = pedir(conservar = null)

    /**
     * `conservar` es el motivo de una decisión que el servidor acaba de
     * rechazar: la lista se vuelve a pedir, pero el motivo sigue a la vista.
     */
    private fun pedir(conservar: MensajeUi?) {
        _uiState.update { it.copy(cargando = true, error = conservar) }
        viewModelScope.launch {
            try {
                val pendientes = authRepository.getCorreccionesPendientes()
                val mias = authRepository.getMisCorrecciones()

                if (!pendientes.isSuccessful) {
                    _uiState.update {
                        it.copy(cargando = false, error = ApiErrorParser.mensajeDe(pendientes))
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        cargando = false,
                        pendientes = pendientes.body().orEmpty(),
                        // Si falla solo esta, la pantalla se ve igual: lo
                        // que hay que resolver es lo urgente.
                        mias = mias.body()?.contenido.orEmpty(),
                        paginasMias = mias.body()?.let(EstadoDePaginas::tras) ?: EstadoDePaginas(),
                        error = conservar
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(cargando = false, error = conservar ?: ApiErrorParser.mensajeDeRed(e)) }
            }
        }
    }

    /** La página siguiente de las mías, al llegar al final de la lista. */
    fun cargarMasMias() {
        val estado = _uiState.value
        if (!estado.paginasMias.puedeCargarMas) return
        _uiState.update { it.copy(paginasMias = it.paginasMias.copy(cargandoMas = true, fallo = false)) }
        viewModelScope.launch {
            val siguiente = pedirSiguiente(estado.paginasMias, estado.mias, CorreccionDTO::id) {
                authRepository.getMisCorrecciones(it)
            }
            _uiState.update { it.copy(mias = it.mias + siguiente.nuevos, paginasMias = siguiente.estado) }
        }
    }

    fun aprobar(correccionId: Long, comentario: String?) {
        ejecutar(R.string.correcciones_aprobada) {
            authRepository.resolverCorreccion(correccionId, aprobada = true, comentario = comentario)
        }
    }

    fun rechazar(correccionId: Long, comentario: String) {
        ejecutar(R.string.correcciones_rechazada) {
            authRepository.resolverCorreccion(correccionId, aprobada = false, comentario = comentario)
        }
    }

    fun disputar(correccionId: Long, motivo: String) {
        ejecutar(R.string.correcciones_disputada) {
            authRepository.disputarCorreccion(correccionId, motivo)
        }
    }

    fun avisoMostrado() = _uiState.update { it.copy(aviso = null) }

    /**
     * Recarga siempre después de escribir: resolver una corrección
     * cambia también el historial de fichajes y el contador de avisos, y
     * retocar la lista en local dejaría el resto desincronizado.
     *
     * También si el servidor la rechaza: lo normal es que otra persona ya
     * la hubiera resuelto, y sin recargar seguía en pantalla como pendiente,
     * con unos botones que fallaban una y otra vez.
     */
    private fun ejecutar(avisoOk: Int, accion: suspend () -> Response<CorreccionDTO>) {
        // Una decisión cada vez: «Aprobar» no pregunta, y un segundo toque
        // mientras viaja la primera mandaba otra.
        if (_uiState.value.enviando) return
        _uiState.update { it.copy(enviando = true, error = null) }
        viewModelScope.launch {
            try {
                val respuesta = accion()
                if (respuesta.isSuccessful) {
                    _uiState.update { it.copy(enviando = false, aviso = MensajeUi.de(avisoOk)) }
                    cargar()
                } else {
                    _uiState.update { it.copy(enviando = false) }
                    pedir(conservar = ApiErrorParser.mensajeDe(respuesta))
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(enviando = false, error = ApiErrorParser.mensajeDeRed(e)) }
            }
        }
    }
}
