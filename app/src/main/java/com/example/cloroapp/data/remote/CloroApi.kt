package com.example.cloroapp.data.remote

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

object ApiConfig {
    /**
     * URLs de los microservicios Spring Boot locales:
     * - ms-monitoreo en el puerto 8081 (puntos y mediciones)
     * - ms-alertas en el puerto 8082 (alertas y acciones correctivas)
     * En el emulador de Android Studio, 10.0.2.2 apunta al localhost del PC.
     */
    const val BASE_URL = "http://127.0.0.1:8081/"
    // Usar "http://10.0.2.2:8081/" Si es para emulador Android
    const val ALERTAS_BASE_URL = "http://127.0.0.1:8082/"
    // Usar "http://10.0.2.2:8082/" Si es para emulador Android
    const val USAR_API_SIMULADA = false
}

/** Servicio Retrofit para el microservicio ms-monitoreo (puerto 8081). */
interface CloroApiService {
    @GET("api/puntos")
    suspend fun obtenerPuntos(): List<PuntoDto>

    @POST("api/puntos")
    suspend fun crearPunto(@Body punto: PuntoDto): PuntoDto

    @PUT("api/puntos/{codigo}")
    suspend fun actualizarPunto(
        @Path("codigo") codigo: String,
        @Body punto: PuntoDto
    ): PuntoDto

    @DELETE("api/puntos/{codigo}")
    suspend fun eliminarPunto(@Path("codigo") codigo: String)

    @GET("api/mediciones/ultimas")
    suspend fun obtenerUltimasMediciones(): List<MedicionDto>

    @GET("api/mediciones")
    suspend fun obtenerMediciones(): List<MedicionDto>

    @POST("api/mediciones")
    suspend fun enviarMedicion(@Body medicion: MedicionDto): MedicionDto

    @PUT("api/mediciones/{id}")
    suspend fun actualizarMedicion(
        @Path("id") id: Long,
        @Body medicion: MedicionDto
    ): MedicionDto

    @DELETE("api/mediciones/{id}")
    suspend fun eliminarMedicion(@Path("id") id: Long)
}

/** Servicio Retrofit para el microservicio ms-alertas (puerto 8082). */
interface AlertasApiService {
    @GET("api/alertas")
    suspend fun obtenerAlertas(): List<AlertaDto>

    @POST("api/alertas")
    suspend fun crearAlerta(@Body alerta: AlertaDto): AlertaDto

    @PUT("api/alertas/{id}")
    suspend fun actualizarAlerta(
        @Path("id") id: Long,
        @Body alerta: AlertaDto
    ): AlertaDto

    @PUT("api/alertas/{id}/cerrar")
    suspend fun cerrarAlerta(
        @Path("id") id: Long,
        @Body alerta: AlertaDto
    ): AlertaDto

    @DELETE("api/alertas/{id}")
    suspend fun eliminarAlerta(@Path("id") id: Long)

    @GET("api/alertas/{alertaId}/acciones")
    suspend fun obtenerAccionesPorAlerta(@Path("alertaId") alertaId: Long): List<AccionCorrectivaDto>

    @GET("api/acciones")
    suspend fun obtenerAcciones(): List<AccionCorrectivaDto>

    @POST("api/acciones")
    suspend fun crearAccion(@Body accion: AccionCorrectivaDto): AccionCorrectivaDto

    @PUT("api/acciones/{id}")
    suspend fun actualizarAccion(
        @Path("id") id: Long,
        @Body accion: AccionCorrectivaDto
    ): AccionCorrectivaDto

    @DELETE("api/acciones/{id}")
    suspend fun eliminarAccion(@Path("id") id: Long)
}

object ApiFactory {
    private fun crearCliente(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .apply { if (ApiConfig.USAR_API_SIMULADA) addInterceptor(ApiSimuladaInterceptor()) }
        .build()

    fun crearServicio(): CloroApiService {
        return Retrofit.Builder()
            .baseUrl(ApiConfig.BASE_URL)
            .client(crearCliente())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(CloroApiService::class.java)
    }

    fun crearServicioAlertas(): AlertasApiService {
        return Retrofit.Builder()
            .baseUrl(ApiConfig.ALERTAS_BASE_URL)
            .client(crearCliente())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AlertasApiService::class.java)
    }
}
