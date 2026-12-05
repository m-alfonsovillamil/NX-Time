package com.nxtime.app.ui.gestion

import com.nxtime.app.R
import com.nxtime.app.ReglaDispatcherPrincipal
import com.nxtime.app.data.dto.DepartamentoDTO
import com.nxtime.app.data.dto.EmpleadoSimpleDTO
import com.nxtime.app.data.dto.HorasPorProyectoDTO
import com.nxtime.app.data.dto.PanelEmpresaDTO
import com.nxtime.app.data.dto.ResumenAnaliticaDTO
import com.nxtime.app.data.dto.VentanaAnaliticaDTO
import com.nxtime.app.data.repository.AuthRepository
import com.nxtime.app.ui.util.MensajeUi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response

/**
 * La ficha de empleado del panel de empresa.
 *
 * Lo que se prueba aquí, sobre todo, es que los valores imposibles se
 * paran en el móvil: el backend también los rechaza (espeja los CHECK de
 * la base), pero un 400 de ida y vuelta para decir que 61 horas no caben
 * en una semana es un viaje que sobra.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PanelEmpresaViewModelTest {

    @get:Rule
    val reglaDispatcher = ReglaDispatcherPrincipal()

    private val repositorio: AuthRepository = mock()

    private val empleado = EmpleadoSimpleDTO(
        id = 10L,
        nombre = "Ana Fernández",
        email = "ana@nxtime.test",
        activo = true,
        horasSemanales = "40.0",
        diasVacaciones = 22
    )

    private suspend fun conPanelCargado() {
        whenever(repositorio.getPanelEmpresa()).thenReturn(
            Response.success(
                PanelEmpresaDTO(
                    empleadosActivos = 1,
                    minutosMesEmpresa = 9_600,
                    ausenciasPendientes = 0,
                    incidenciasAbiertas = 0
                )
            )
        )
        whenever(repositorio.getMisEmpleados()).thenReturn(Response.success(listOf(empleado)))
        whenever(repositorio.getDepartamentos()).thenReturn(Response.success(emptyList()))
        // Guardar la ficha mira también esta respuesta: sin ella, el doble
        // devuelve null y el guardado acaba en el `catch`.
        whenever(repositorio.asignarDepartamento(any(), anyOrNull())).thenReturn(Response.success(null))
    }

    @Test
    fun `una jornada fuera de rango no sale a la red`() = runTest {
        conPanelCargado()
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        var guardado = false
        viewModel.guardarFicha(10L, horas = "61", dias = "22", departamentoId = null) { guardado = true }
        advanceUntilIdle()

        assertFalse(guardado)
        assertEquals(
            MensajeUi.Recurso(R.string.empresa_ficha_horas_invalidas),
            viewModel.uiState.value.errorFicha
        )
        verify(repositorio, never()).configurarFichaEmpleado(any(), anyOrNull(), anyOrNull())
    }

    @Test
    fun `una jornada que no es un numero tampoco`() = runTest {
        conPanelCargado()
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.guardarFicha(10L, horas = "ocho", dias = "22", departamentoId = null) {}
        advanceUntilIdle()

        assertEquals(
            MensajeUi.Recurso(R.string.empresa_ficha_horas_invalidas),
            viewModel.uiState.value.errorFicha
        )
        verify(repositorio, never()).configurarFichaEmpleado(any(), anyOrNull(), anyOrNull())
    }

    @Test
    fun `unos dias de vacaciones negativos se paran aqui`() = runTest {
        conPanelCargado()
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.guardarFicha(10L, horas = "40", dias = "-1", departamentoId = null) {}
        advanceUntilIdle()

        assertEquals(
            MensajeUi.Recurso(R.string.empresa_ficha_dias_invalidos),
            viewModel.uiState.value.errorFicha
        )
        verify(repositorio, never()).configurarFichaEmpleado(any(), anyOrNull(), anyOrNull())
    }

    @Test
    fun `la coma decimal se traduce a punto antes de enviarla`() = runTest {
        // En un teclado español lo natural es escribir "37,5", y el
        // backend espera un decimal con punto.
        conPanelCargado()
        whenever(repositorio.configurarFichaEmpleado(eq(10L), eq("37.5"), eq(25)))
            .thenReturn(Response.success(empleado))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        var guardado = false
        viewModel.guardarFicha(10L, horas = "37,5", dias = "25", departamentoId = null) { guardado = true }
        advanceUntilIdle()

        assertTrue(guardado)
        verify(repositorio).configurarFichaEmpleado(eq(10L), eq("37.5"), eq(25))
    }

    @Test
    fun `guardar bien recarga el panel`() = runTest {
        conPanelCargado()
        whenever(repositorio.configurarFichaEmpleado(any(), anyOrNull(), anyOrNull()))
            .thenReturn(Response.success(empleado))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.guardarFicha(10L, horas = "37.5", dias = "25", departamentoId = null) {}
        advanceUntilIdle()

        // Una en el init y otra al guardar: se recarga en vez de retocar
        // la lista en local, igual que hace el alta/baja.
        verify(repositorio, times(2)).getMisEmpleados()
        assertFalse(viewModel.uiState.value.guardandoFicha)
        assertEquals(null, viewModel.uiState.value.errorFicha)
    }

    @Test
    fun `guardar la ficha manda tambien el departamento, que es otro endpoint`() = runTest {
        conPanelCargado()
        whenever(repositorio.configurarFichaEmpleado(any(), anyOrNull(), anyOrNull()))
            .thenReturn(Response.success(empleado))
        whenever(repositorio.asignarDepartamento(any(), anyOrNull()))
            .thenReturn(Response.success(null))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.guardarFicha(10L, horas = "40", dias = "22", departamentoId = 3L) {}
        advanceUntilIdle()

        // Jornada/vacaciones y departamento son authorities distintas en
        // el backend, así que son dos llamadas.
        verify(repositorio).configurarFichaEmpleado(eq(10L), eq("40"), eq(22))
        verify(repositorio).asignarDepartamento(eq(10L), eq(3L))
    }

    @Test
    fun `si el departamento no se puede asignar la ficha no se cierra y se dice por que`() = runTest {
        conPanelCargado()
        whenever(repositorio.configurarFichaEmpleado(any(), anyOrNull(), anyOrNull()))
            .thenReturn(Response.success(empleado))
        whenever(repositorio.asignarDepartamento(any(), anyOrNull())).thenReturn(
            Response.error(
                404,
                """{"status":404,"detail":"Ese departamento ya no existe."}"""
                    .toResponseBody("application/problem+json".toMediaType())
            )
        )
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        var cerrada = false
        viewModel.guardarFicha(10L, horas = "40", dias = "22", departamentoId = 3L) { cerrada = true }
        advanceUntilIdle()

        // Antes la respuesta ni se miraba: la ficha se cerraba y el cambio se perdía.
        assertFalse(cerrada)
        assertEquals(MensajeUi.Texto("Ese departamento ya no existe."), viewModel.uiState.value.errorFicha)
        assertFalse(viewModel.uiState.value.guardandoFicha)
    }

    @Test
    fun `sacar a alguien de su departamento manda null, que ahi si significa algo`() = runTest {
        conPanelCargado()
        whenever(repositorio.configurarFichaEmpleado(any(), anyOrNull(), anyOrNull()))
            .thenReturn(Response.success(empleado))
        whenever(repositorio.asignarDepartamento(any(), anyOrNull()))
            .thenReturn(Response.success(null))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.guardarFicha(10L, horas = "40", dias = "22", departamentoId = null) {}
        advanceUntilIdle()

        verify(repositorio).asignarDepartamento(eq(10L), eq(null))
    }

    @Test
    fun `un departamento sin nombre no sale a la red`() = runTest {
        conPanelCargado()
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.crearDepartamento("   ")
        advanceUntilIdle()

        assertEquals(
            MensajeUi.Recurso(R.string.empresa_departamento_vacio),
            viewModel.uiState.value.error
        )
        verify(repositorio, never()).crearDepartamento(any())
    }

    @Test
    fun `crear un departamento recorta el nombre y recarga`() = runTest {
        conPanelCargado()
        whenever(repositorio.crearDepartamento(any()))
            .thenReturn(Response.success(DepartamentoDTO(1L, "Ventas", 0L)))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        viewModel.crearDepartamento("  Ventas  ")
        advanceUntilIdle()

        verify(repositorio).crearDepartamento(eq("Ventas"))
        // Una carga en el init y otra tras crear.
        verify(repositorio, times(2)).getDepartamentos()
    }

    @Test
    fun `si el servidor rechaza la ficha, el dialogo no se cierra`() = runTest {
        conPanelCargado()
        whenever(repositorio.configurarFichaEmpleado(any(), anyOrNull(), anyOrNull()))
            .thenReturn(Response.error(403, okhttp3.ResponseBody.create(null, "")))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        var guardado = false
        viewModel.guardarFicha(10L, horas = "37.5", dias = "25", departamentoId = null) { guardado = true }
        advanceUntilIdle()

        assertFalse(guardado)
        assertEquals(
            MensajeUi.Recurso(R.string.error_sin_permisos),
            viewModel.uiState.value.errorFicha
        )
    }

    // ------------------------------------------------------------------
    // La tarjeta de analítica (Fase B4)
    // ------------------------------------------------------------------

    private val resumen = ResumenAnaliticaDTO(
        ventana = VentanaAnaliticaDTO(
            periodo = "MES", desde = "2026-09-01", hasta = "2026-09-30",
            evaluadoHasta = "2026-09-25", alcance = "DEPARTAMENTO", departamento = "Ventas"
        ),
        personas = 8,
        absentismo = 4.2,
        puntualidad = 93.5
    )

    @Test
    fun `la analitica llega a la tarjeta`() = runTest {
        conPanelCargado()
        whenever(repositorio.getResumenAnalitica()).thenReturn(Response.success(resumen))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        assertEquals(4.2, viewModel.uiState.value.analitica?.absentismo)
        assertNull(viewModel.uiState.value.avisoAnalitica)
    }

    @Test
    fun `un gestor sin departamento ve por que no hay cifras`() = runTest {
        conPanelCargado()
        val problema = """{"status":409,"detail":"No tienes departamento asignado."}"""
            .toResponseBody("application/problem+json".toMediaType())
        whenever(repositorio.getResumenAnalitica()).thenReturn(Response.error(409, problema))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.analitica)
        assertEquals(MensajeUi.Texto("No tienes departamento asignado."), viewModel.uiState.value.avisoAnalitica)
    }

    @Test
    fun `si la analitica falla el panel carga igual y sin banner`() = runTest {
        conPanelCargado()
        whenever(repositorio.getHorasPorProyecto(any(), any()))
            .thenReturn(Response.success(HorasPorProyectoDTO(anio = 2026, mes = 9)))
        whenever(repositorio.getResumenAnalitica()).thenThrow(RuntimeException("sin red"))
        val viewModel = PanelEmpresaViewModel(repositorio)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.analitica)
        assertNull(viewModel.uiState.value.avisoAnalitica)
        assertNotNull(viewModel.uiState.value.panel)
    }

    @Test
    fun `los porcentajes llevan coma decimal y una raya si no hay cifra`() {
        assertEquals("4,2 %", porcentaje(4.2))
        assertEquals("100,0 %", porcentaje(100.0))
        assertEquals("—", porcentaje(null))
    }
}
