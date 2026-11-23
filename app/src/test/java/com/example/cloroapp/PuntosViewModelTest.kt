package com.example.cloroapp

import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.Granja
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.data.external.ClimaGranja
import com.example.cloroapp.data.external.ClimaRepository
import com.example.cloroapp.data.external.EstadoClima
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.ui.viewmodel.PuntosViewModel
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
class PuntosViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repo: CloroRepository
    private lateinit var climaRepo: ClimaRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = mockk(relaxed = true)
        climaRepo = mockk(relaxed = true)

        every { repo.puntos } returns flowOf(
            listOf(
                PuntoResumen(1L, "MEL-01", "Galpón 1", TipoPunto.TANQUE, "Salida", 10L, "Granja Melipilla", 4.0, EstadoCloro.NORMAL, 1000L)
            )
        )
        coEvery { repo.granjasDelUsuario() } returns listOf(Granja(10L, "Granja Melipilla", "RM"))
        coEvery { climaRepo.obtenerClimaGranjas() } returns EstadoClima.Exito(
            mapOf(
                "Granja Melipilla" to ClimaGranja(
                    granja = "Granja Melipilla",
                    temperaturaC = 26.5,
                    humedadRelativa = 40,
                    codigoClima = 0,
                    descripcionClima = "Despejado",
                    notaOperativa = "Alerta evaporación",
                    alertaEvaporacion = true
                )
            )
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun puntosClimaYCreacionDePunto() = runTest {
        val vm = PuntosViewModel(repo, climaRepo)
        val job = backgroundScope.launch(testDispatcher) { vm.puntos.collect() }

        assertEquals(1, vm.puntos.value.size)
        assertTrue(vm.estadoClima.value is EstadoClima.Exito)

        vm.cargarGranjas()
        assertEquals(1, vm.granjas.value.size)

        coEvery { repo.crearPunto(10L, "MEL-05", "Galpón 5", "Línea norte", TipoPunto.BEBEDERO) } returns null
        var exitoCallback = false
        vm.crearPunto(10L, "MEL-05", "Galpón 5", "Línea norte", TipoPunto.BEBEDERO) {
            exitoCallback = true
        }
        assertTrue(exitoCallback)
        assertTrue(vm.mensaje.value?.contains("MEL-05") == true)

        vm.consumirMensaje()
        assertNull(vm.mensaje.value)

        job.cancel()
    }
}
