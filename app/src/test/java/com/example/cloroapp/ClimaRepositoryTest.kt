package com.example.cloroapp

import com.example.cloroapp.data.external.ClimaApiService
import com.example.cloroapp.data.external.ClimaRepository
import com.example.cloroapp.data.external.CurrentWeatherDto
import com.example.cloroapp.data.external.EstadoClima
import com.example.cloroapp.data.external.OpenMeteoResponseDto
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ClimaRepositoryTest {

    private val api = mockk<ClimaApiService>()
    private val repo = ClimaRepository(api)

    @Test
    fun obtenerClimaGranjas_respuestaExitosa_calculaAlertaTermicaYDescripcion() = runTest {
        coEvery { api.obtenerClimaActual(-33.6869, -71.2153, any()) } returns OpenMeteoResponseDto(
            latitude = -33.6869,
            longitude = -71.2153,
            current = CurrentWeatherDto("2026-11-23T12:00", temperature2m = 28.4, relativeHumidity2m = 35, weatherCode = 0)
        )
        coEvery { api.obtenerClimaActual(-33.6500, -71.1667, any()) } returns OpenMeteoResponseDto(
            latitude = -33.6500,
            longitude = -71.1667,
            current = CurrentWeatherDto("2026-11-23T12:00", temperature2m = 22.0, relativeHumidity2m = 50, weatherCode = 2)
        )
        coEvery { api.obtenerClimaActual(-33.8833, -71.4500, any()) } returns OpenMeteoResponseDto(
            latitude = -33.8833,
            longitude = -71.4500,
            current = CurrentWeatherDto("2026-11-23T12:00", temperature2m = 14.5, relativeHumidity2m = 72, weatherCode = 61)
        )

        val resultado = repo.obtenerClimaGranjas()
        assertTrue(resultado is EstadoClima.Exito)
        val climas = (resultado as EstadoClima.Exito).porGranja
        assertEquals(3, climas.size)

        val melipilla = climas["Granja Melipilla"]!!
        assertEquals(28.4, melipilla.temperaturaC, 0.01)
        assertEquals(35, melipilla.humedadRelativa)
        assertEquals("Despejado", melipilla.descripcionClima)
        assertTrue(melipilla.alertaEvaporacion)
        assertTrue(melipilla.notaOperativa.contains("evaporación"))

        val pomaire = climas["Granja Pomaire"]!!
        assertFalse(pomaire.alertaEvaporacion)
        assertEquals("Parcialmente nublado", pomaire.descripcionClima)

        val sanPedro = climas["Granja San Pedro"]!!
        assertFalse(sanPedro.alertaEvaporacion)
        assertEquals("Lluvia", sanPedro.descripcionClima)
    }

    @Test
    fun obtenerClimaGranjas_errorDeRed_devuelveEstadoError() = runTest {
        coEvery { api.obtenerClimaActual(any(), any(), any()) } throws IOException("Sin conexión a Open-Meteo")

        val resultado = repo.obtenerClimaGranjas()
        assertTrue(resultado is EstadoClima.Error)
        assertTrue((resultado as EstadoClima.Error).mensaje.contains("Sin conexión"))
    }

    @Test
    fun obtenerClimaGranjas_respuestaSinCampoCurrent_devuelveEstadoError() = runTest {
        coEvery { api.obtenerClimaActual(any(), any(), any()) } returns OpenMeteoResponseDto(current = null)

        val resultado = repo.obtenerClimaGranjas()
        assertTrue(resultado is EstadoClima.Error)
        assertTrue((resultado as EstadoClima.Error).mensaje.contains("incompleta"))
    }

    @Test
    fun descripcionesWmoYFabricaRetrofit() {
        assertEquals("Neblina", ClimaRepository.descripcionWmo(45))
        assertEquals("Nieve", ClimaRepository.descripcionWmo(71))
        assertEquals("Chubascos", ClimaRepository.descripcionWmo(80))
        assertEquals("Tormenta", ClimaRepository.descripcionWmo(95))
        assertEquals("Condición variable", ClimaRepository.descripcionWmo(999))
        assertNotNull(ClimaApiService.crear())
    }
}
