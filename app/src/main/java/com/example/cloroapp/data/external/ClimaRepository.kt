package com.example.cloroapp.data.external

import kotlinx.coroutines.CancellationException

data class CoordenadaGranja(
    val nombreGranja: String,
    val latitud: Double,
    val longitud: Double
)

data class ClimaGranja(
    val granja: String,
    val temperaturaC: Double,
    val humedadRelativa: Int,
    val codigoClima: Int,
    val descripcionClima: String,
    val notaOperativa: String,
    val alertaEvaporacion: Boolean
)

sealed interface EstadoClima {
    data object Cargando : EstadoClima
    data class Exito(val porGranja: Map<String, ClimaGranja>) : EstadoClima
    data class Error(val mensaje: String) : EstadoClima
}

/**
 * Repositorio de clima externo (Open-Meteo) desacoplado de Room y de los microservicios locales.
 * Consulta temperatura y humedad en tiempo real para las 3 granjas avícolas (Melipilla, Pomaire y San Pedro).
 */
class ClimaRepository(
    private val api: ClimaApiService = ClimaApiService.crear()
) {
    companion object {
        const val UMBRAL_EVAPORACION_C = 25.0

        val GRANJAS: List<CoordenadaGranja> = listOf(
            CoordenadaGranja("Granja Melipilla", -33.6869, -71.2153),
            CoordenadaGranja("Granja Pomaire", -33.6500, -71.1667),
            CoordenadaGranja("Granja San Pedro", -33.8833, -71.4500)
        )

        fun notaOperativaPara(temperaturaC: Double): String = when {
            temperaturaC > UMBRAL_EVAPORACION_C ->
                "Advertencia (> 25 °C): mayor evaporación de cloro libre en estanques y líneas. Verificar dosificación."
            temperaturaC >= 20.0 ->
                "Temperatura templada: evaporación moderada, mantener monitoreo regular de cloro libre."
            else ->
                "Temperatura fresca: buena estabilidad del cloro residual en la red de distribución."
        }

        fun descripcionWmo(codigo: Int): String = when (codigo) {
            0 -> "Despejado"
            1, 2, 3 -> "Parcialmente nublado"
            45, 48 -> "Neblina"
            51, 53, 55, 61, 63, 65 -> "Lluvia"
            71, 73, 75 -> "Nieve"
            80, 81, 82 -> "Chubascos"
            95, 96, 99 -> "Tormenta"
            else -> "Condición variable"
        }
    }

    suspend fun obtenerClimaGranjas(): EstadoClima {
        return try {
            val resultado = LinkedHashMap<String, ClimaGranja>()
            for (g in GRANJAS) {
                val respuesta = api.obtenerClimaActual(
                    latitude = g.latitud,
                    longitude = g.longitud
                )
                val actual = respuesta.current
                    ?: return EstadoClima.Error("Respuesta incompleta del servicio meteorológico Open-Meteo.")
                resultado[g.nombreGranja] = ClimaGranja(
                    granja = g.nombreGranja,
                    temperaturaC = actual.temperature2m,
                    humedadRelativa = actual.relativeHumidity2m,
                    codigoClima = actual.weatherCode,
                    descripcionClima = descripcionWmo(actual.weatherCode),
                    notaOperativa = notaOperativaPara(actual.temperature2m),
                    alertaEvaporacion = actual.temperature2m > UMBRAL_EVAPORACION_C
                )
            }
            EstadoClima.Exito(resultado)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            EstadoClima.Error(
                e.message ?: "No fue posible obtener el clima externo. Verifica tu conexión a internet."
            )
        }
    }
}
