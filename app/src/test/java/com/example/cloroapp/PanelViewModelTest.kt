package com.example.cloroapp

import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.EstadisticaPunto
import com.example.cloroapp.data.PreferenciasRepository
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.Periodo
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.ui.viewmodel.PanelViewModel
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PanelViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repo: CloroRepository
    private lateinit var prefs: PreferenciasRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = mockk(relaxed = true)
        prefs = mockk(relaxed = true)

        every { repo.observarEstadisticas(any()) } returns flowOf(
            listOf(EstadisticaPunto(100L, "MEL-01", "Galpón 1", 10L, "Granja Melipilla", 4.0, 3.2, 4.8, 24, 1))
        )
        every { repo.puntos } returns flowOf(
            listOf(PuntoResumen(100L, "MEL-01", "Galpón 1", TipoPunto.TANQUE, "Salida", 10L, "Granja Melipilla", 4.0, EstadoCloro.NORMAL, 1000L))
        )
        every { repo.alertasPendientes } returns flowOf(3)
        every { prefs.rangos } returns flowOf(RangosCloro())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun cambiarPeriodoYGranja_exponeIndicadores() = runTest {
        val vm = PanelViewModel(repo, prefs)
        val job1 = backgroundScope.launch(testDispatcher) { vm.estadisticas.collect() }
        val job2 = backgroundScope.launch(testDispatcher) { vm.puntosActuales.collect() }
        val job3 = backgroundScope.launch(testDispatcher) { vm.alertasPendientes.collect() }
        val job4 = backgroundScope.launch(testDispatcher) { vm.rangos.collect() }

        assertEquals(Periodo.D7, vm.periodo.value)
        assertNull(vm.granjaId.value)
        assertEquals(1, vm.estadisticas.value.size)
        assertEquals(1, vm.puntosActuales.value.size)
        assertEquals(3, vm.alertasPendientes.value)

        vm.cambiarPeriodo(Periodo.D30)
        assertEquals(Periodo.D30, vm.periodo.value)

        vm.cambiarGranja(10L)
        assertEquals(10L, vm.granjaId.value)

        job1.cancel()
        job2.cancel()
        job3.cancel()
        job4.cancel()
    }
}
