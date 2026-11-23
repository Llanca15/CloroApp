package com.example.cloroapp

import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.NivelCloro
import com.example.cloroapp.data.PreferenciasRepository
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.ui.viewmodel.RegistroViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class RegistroViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repo: CloroRepository
    private lateinit var prefs: PreferenciasRepository
    private val puntosFlow = MutableStateFlow(
        listOf(
            PuntoResumen(100L, "MEL-01", "Galpón 1", TipoPunto.TANQUE, "Salida", 10L, "Granja Melipilla", 4.0, EstadoCloro.NORMAL, 1000L)
        )
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = mockk(relaxed = true)
        prefs = mockk(relaxed = true)
        every { repo.puntos } returns puntosFlow
        every { repo.controlesHoy } returns flowOf(2)
        every { prefs.rangos } returns flowOf(RangosCloro())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun cambiarValor_ajustarYRegistrarMedicion() = runTest {
        val vm = RegistroViewModel(repo, prefs)
        val job = backgroundScope.launch(testDispatcher) { vm.uiState.collect() }

        vm.seleccionarPunto(100L)
        vm.cambiarTexto("3,50")
        assertEquals(3.5, vm.uiState.value.valor!!, 0.01)

        vm.ajustar(0.5)
        assertEquals(4.0, vm.uiState.value.valor!!, 0.01)

        vm.cambiarObservacion("Control de rutina")
        assertEquals("Control de rutina", vm.uiState.value.observacion)

        coEvery { repo.registrarMedicionManual(100L, 4.0, "Control de rutina", null) } returns NivelCloro(
            id = 1L,
            puntoMedicionId = 100L,
            valorPpm = 4.0,
            fechaHoraMillis = 2000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = "Luis"
        )

        vm.registrar()
        assertTrue(vm.uiState.value.registroExitoso)
        assertNotNull(vm.uiState.value.mensaje)

        vm.consumirMensaje()
        vm.consumirRegistroExitoso()
        assertNull(vm.uiState.value.mensaje)

        // Valor fuera de rango permitido
        vm.cambiarTexto("15,00")
        assertNotNull(vm.uiState.value.errorValor)
        vm.registrar()
        assertNotNull(vm.uiState.value.mensaje)

        vm.eliminarFoto()
        job.cancel()
    }
}
