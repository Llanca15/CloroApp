package com.example.cloroapp.data.remote

/** Punto de medición tal como lo entrega o recibe el microservicio ms-monitoreo (8081). */
data class PuntoDto(
    val codigo: String,
    val granja: String,
    val ubicacionGranja: String = "",
    val galpon: String,
    val ubicacion: String,
    val tipo: String,
    val id: Long? = null
)

/** Medición de cloro libre tal como la entrega o recibe el microservicio ms-monitoreo (8081). */
data class MedicionDto(
    val codigoPunto: String,
    val valorPpm: Double,
    val fechaHoraMillis: Long,
    val id: Long? = null,
    val observacion: String? = null,
    val registradoPor: String? = null
)

/** Alerta de cloro fuera de rango tal como la entrega o recibe el microservicio ms-alertas (8082). */
data class AlertaDto(
    val id: Long? = null,
    val codigoPunto: String,
    val tipo: String,
    val severidad: String,
    val valorPpm: Double,
    val fechaHoraMillis: Long,
    val estado: String = "ABIERTA",
    val cerradaPor: String? = null,
    val fechaCierreMillis: Long? = null
)

/** Acción correctiva asociada a una alerta en el microservicio ms-alertas (8082). */
data class AccionCorrectivaDto(
    val id: Long? = null,
    val alertaId: Long,
    val codigoPunto: String = "",
    val descripcion: String,
    val responsable: String,
    val fechaHoraMillis: Long,
    val estadoResolucion: String = "REGISTRADA",
    val fotoRuta: String? = null
)
