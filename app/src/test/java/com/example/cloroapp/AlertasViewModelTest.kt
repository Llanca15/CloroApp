package com.example.cloroapp

import com.example.cloroapp.data.Alerta
import com.example.cloroapp.data.AlertaDetalle
import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.TipoDesviacion
import com.example.cloroapp.ui.viewmodel.AlertasViewModel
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlertasViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repo: CloroRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = mockk(relaxed = true)
        val detalle = AlertaDetalle(
            alerta = Alerta(1L, 100L, 500L, TipoDesviacion.INSUFICIENTE, EstadoCloro.CRITICO, 1.5, 1000L),
            codigoPunto = "MEL-01",
            galpon = "Galpón 1",
            granjaId = 10L,
            granjaNombre = "Granja Melipilla"
        )
        every { repo.observarAlertas(true) } returns flowOf(listOf(detalle))
        every { repo.observarAlertas(false) } returns flowOf(listOf(detalle, detalle.copy(codigoPunto = "MEL-02")))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun cambiarFiltro_actualizaListaDeAlertas() = runTest {
        val vm = AlertasViewModel(repo)
        val job = backgroundScope.launch(testDispatcher) { vm.alertas.collect() }

        assertTrue(vm.soloPendientes.value)
        assertEquals(1, vm.alertas.value.size)

        vm.cambiarFiltro(false)
        assertFalse(vm.soloPendientes.value)
        assertEquals(2, vm.alertas.value.size)

        job.cancel()
    }
}
