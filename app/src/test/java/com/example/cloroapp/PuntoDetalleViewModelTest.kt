package com.example.cloroapp

import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.NivelCloro
import com.example.cloroapp.data.PreferenciasRepository
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.Periodo
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.ui.viewmodel.PuntoDetalleViewModel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PuntoDetalleViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repo: CloroRepository
    private lateinit var prefs: PreferenciasRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = mockk(relaxed = true)
        prefs = mockk(relaxed = true)

        val resumen = PuntoResumen(100L, "MEL-01", "Galpón 1", TipoPunto.TANQUE, "Salida", 10L, "Granja Melipilla", 4.1, EstadoCloro.NORMAL, 1000L)
        every { repo.observarPunto(any()) } returns flowOf(resumen)
        every { repo.observarHistorial(any(), any()) } returns flowOf(
            listOf(NivelCloro(1L, 100L, 4.1, 1000L, EstadoCloro.NORMAL, "Sensor"))
        )
        every { prefs.rangos } returns flowOf(RangosCloro())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun seleccionarPunto_cambiarPeriodo_actualizarYEliminar() = runTest {
        val vm = PuntoDetalleViewModel(repo, prefs)
        val job1 = backgroundScope.launch(testDispatcher) { vm.punto.collect() }
        val job2 = backgroundScope.launch(testDispatcher) { vm.historial.collect() }
        val job3 = backgroundScope.launch(testDispatcher) { vm.rangos.collect() }

        vm.seleccionarPunto(100L)
        assertEquals("MEL-01", vm.punto.value?.codigo)
        assertEquals(1, vm.historial.value.size)

        vm.cambiarPeriodo(Periodo.D7)
        assertEquals(Periodo.D7, vm.periodo.value)

        coEvery { repo.actualizarPunto(100L, "Galpón 2", "Línea central", TipoPunto.LINEA_DISTRIBUCION) } returns null
        var editado = false
        vm.actualizarPunto("Galpón 2", "Línea central", TipoPunto.LINEA_DISTRIBUCION) { editado = true }
        assertTrue(editado)
        assertTrue(vm.mensaje.value?.contains("actualizado") == true)

        vm.consumirMensaje()
        assertNull(vm.mensaje.value)

        coEvery { repo.eliminarPunto(100L) } returns null
        var eliminado = false
        vm.eliminarPunto { eliminado = true }
        assertTrue(eliminado)

        job1.cancel()
        job2.cancel()
        job3.cancel()
    }
}
