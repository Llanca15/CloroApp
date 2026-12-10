package com.example.cloroapp.domain

/**
 * Clase base de los perfiles de usuario. Por defecto no concede ningún permiso:
 * cada subclase sobrescribe solo lo que le corresponde (herencia y polimorfismo).
 */
abstract class PerfilUsuario {
    open val puedeRegistrarMediciones: Boolean = false
    open val puedeCerrarAlertas: Boolean = false
    open val puedeConfigurarRangos: Boolean = false
    open val puedeGestionarPuntos: Boolean = false

    /** Cada perfil está obligado a explicar qué hace. */
    abstract fun descripcion(): String
}

/** Registra controles y acciones correctivas en terreno. */
open class PerfilOperario : PerfilUsuario() {
    override val puedeRegistrarMediciones: Boolean = true

    override fun descripcion(): String = "Registra controles de cloro y acciones correctivas."
}

/** Hereda del operario y además gestiona puntos, rangos y cierra alertas (respuestas 21 y 22). */
class PerfilSupervisor : PerfilOperario() {
    override val puedeCerrarAlertas: Boolean = true
    override val puedeConfigurarRangos: Boolean = true
    override val puedeGestionarPuntos: Boolean = true

    override fun descripcion(): String = "Registra controles, gestiona puntos y cierra alertas."
}

/** No registra mediciones: supervisa, configura rangos y gestiona puntos. */
class PerfilJefatura : PerfilUsuario() {
    override val puedeConfigurarRangos: Boolean = true
    override val puedeGestionarPuntos: Boolean = true

    override fun descripcion(): String = "Supervisa todas las granjas y gestiona los puntos de medición."
}

/** Perfiles de usuario definidos en el caso (respuesta 13 del docente). */
enum class Rol(val etiqueta: String, private val perfil: PerfilUsuario) {
    OPERARIO("Operario", PerfilOperario()),
    SUPERVISOR("Supervisor", PerfilSupervisor()),
    JEFATURA("Jefatura", PerfilJefatura());

    // El resultado depende de la subclase real de "perfil" (polimorfismo).
    val puedeRegistrarMediciones: Boolean get() = perfil.puedeRegistrarMediciones
    val puedeCerrarAlertas: Boolean get() = perfil.puedeCerrarAlertas
    val puedeConfigurarRangos: Boolean get() = perfil.puedeConfigurarRangos
    val puedeGestionarPuntos: Boolean get() = perfil.puedeGestionarPuntos
    val descripcion: String get() = perfil.descripcion()
}

enum class EstadoCloro(val etiqueta: String) {
    NORMAL("Normal"),
    ADVERTENCIA("Advertencia"),
    CRITICO("Crítico")
}

/** Una desviación puede ser por cloro insuficiente o excesivo (respuesta 5). */
enum class TipoDesviacion(val etiqueta: String) {
    INSUFICIENTE("Cloro insuficiente"),
    EXCESIVO("Cloro excesivo")
}

enum class EstadoAlerta(val etiqueta: String) {
    ABIERTA("Abierta"),
    EN_GESTION("En gestión"),
    CERRADA("Cerrada")
}

enum class EstadoResolucion(val etiqueta: String) {
    REGISTRADA("Registrada"),
    VALIDADA("Validada por supervisor")
}

enum class OrigenMedicion(val etiqueta: String) {
    API("Sistema de monitoreo"),
    MANUAL("Control manual")
}

/** Tipos de punto citados en la respuesta 4: tanque, línea de distribución o bebedero. */
enum class TipoPunto(val etiqueta: String) {
    TANQUE("Tanque"),
    LINEA_DISTRIBUCION("Línea de distribución"),
    BEBEDERO("Bebedero")
}

/** Períodos de consulta de historial recomendados en la respuesta 27. */
enum class Periodo(val etiqueta: String, val horas: Long) {
    H24("24 horas", 24L),
    D7("7 días", 7L * 24L),
    D30("30 días", 30L * 24L);

    fun desdeMillis(ahora: Long = System.currentTimeMillis()): Long = ahora - horas * 3_600_000L
}
