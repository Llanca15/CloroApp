package com.example.cloroapp

import com.example.cloroapp.data.AccionCorrectiva
import com.example.cloroapp.data.Alerta
import com.example.cloroapp.data.AlertaDetalle
import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.TipoDesviacion
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.ui.viewmodel.AlertaDetalleViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlertaDetalleViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repo: CloroRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = mockk(relaxed = true)

        val detalle = AlertaDetalle(
            alerta = Alerta(10L, 100L, 500L, TipoDesviacion.INSUFICIENTE, EstadoCloro.CRITICO, 1.3, 1000L),
            codigoPunto = "MEL-01",
            galpon = "Galpón 1",
            granjaId = 10L,
            granjaNombre = "Granja Melipilla"
        )
        val resumen = PuntoResumen(100L, "MEL-01", "Galpón 1", TipoPunto.TANQUE, "Salida", 10L, "Granja Melipilla", 4.0, EstadoCloro.NORMAL, 2000L)
        val accion = AccionCorrectiva(1L, 10L, 100L, 500L, "Se reguló dosificador principal.", "Camila", 1500L)

        every { repo.observarAlerta(any()) } returns flowOf(detalle)
        every { repo.observarPunto(100L) } returns flowOf(resumen)
        every { repo.observarAcciones(any()) } returns flowOf(listOf(accion))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun registrarEditarEliminarAccion_yCerrarAlerta() = runTest {
        val vm = AlertaDetalleViewModel(repo)
        val job1 = backgroundScope.launch(testDispatcher) { vm.alerta.collect() }
        val job2 = backgroundScope.launch(testDispatcher) { vm.puntoActual.collect() }
        val job3 = backgroundScope.launch(testDispatcher) { vm.acciones.collect() }

        vm.seleccionar(10L)
        assertEquals("MEL-01", vm.alerta.value?.codigoPunto)
        assertEquals(1, vm.acciones.value.size)

        // Descripción inválida
        vm.actualizarDescripcion("corta")
        assertNotNull(vm.errorDescripcion.value)
        vm.registrarAccion()
        assertNotNull(vm.mensaje.value)

        // Descripción válida
        val descValida = "Se ajustó bomba dosificadora y se purgó la línea durante 5 minutos."
        vm.actualizarDescripcion(descValida)
        assertNull(vm.errorDescripcion.value)
        coEvery { repo.registrarAccionCorrectiva(10L, descValida, null) } returns null
        vm.registrarAccion()
        assertEquals("", vm.descripcionAccion.value)
        assertTrue(vm.mensaje.value?.contains("registrada") == true)

        // Editar acción
        coEvery { repo.actualizarAccionCorrectiva(1L, descValida) } returns null
        vm.editarAccion(1L, descValida)
        assertTrue(vm.mensaje.value?.contains("actualizada") == true)

        // Eliminar acción
        coEvery { repo.eliminarAccionCorrectiva(1L) } returns null
        vm.eliminarAccion(1L)
        assertTrue(vm.mensaje.value?.contains("eliminada") == true)

        // Cerrar alerta
        coEvery { repo.cerrarAlerta(10L) } returns null
        vm.cerrarAlerta()
        assertTrue(vm.mensaje.value?.contains("cerrada") == true)

        vm.consumirMensaje()
        assertNull(vm.mensaje.value)
        vm.eliminarFoto()

        job1.cancel()
        job2.cancel()
        job3.cancel()
    }
}
