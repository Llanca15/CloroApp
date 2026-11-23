package com.example.cloroapp.data.external

import com.google.gson.annotations.SerializedName

/** Respuesta JSON de la API externa Open-Meteo (https://api.open-meteo.com/v1/forecast). */
data class OpenMeteoResponseDto(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val current: CurrentWeatherDto? = null
)

/** Variables meteorológicas actuales entregadas por Open-Meteo. */
data class CurrentWeatherDto(
    val time: String? = null,
    @SerializedName("temperature_2m")
    val temperature2m: Double = 0.0,
    @SerializedName("relative_humidity_2m")
    val relativeHumidity2m: Int = 0,
    @SerializedName("weather_code")
    val weatherCode: Int = 0
)
