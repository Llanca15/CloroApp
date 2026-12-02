package com.example.cloroapp.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.room.withTransaction
import com.example.cloroapp.data.remote.AccionCorrectivaDto
import com.example.cloroapp.data.remote.AlertaDto
import com.example.cloroapp.data.remote.AlertasApiService
import com.example.cloroapp.data.remote.ApiConfig
import com.example.cloroapp.data.remote.ApiFactory
import com.example.cloroapp.data.remote.CloroApiService
import com.example.cloroapp.data.remote.MedicionDto
import com.example.cloroapp.data.remote.PuntoDto
import com.example.cloroapp.data.remote.SimuladorCloro
import com.example.cloroapp.domain.ClasificadorCloro
import com.example.cloroapp.domain.EstadoAlerta
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.EstadoResolucion
import com.example.cloroapp.domain.Formato
import com.example.cloroapp.domain.OrigenMedicion
import com.example.cloroapp.domain.Periodo
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.ResultadoClasificacion
import com.example.cloroapp.domain.Rol
import com.example.cloroapp.domain.Seguridad
import com.example.cloroapp.domain.TipoDesviacion
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.domain.ValidadorFormularios
import com.example.cloroapp.notificaciones.Notificador
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.util.Calendar

sealed interface ResultadoSync {
    data class Exito(val nuevas: Int, val enviadas: Int) : ResultadoSync
    data object SinConexion : ResultadoSync
    data class Error(val mensaje: String) : ResultadoSync
}

/**
 * Punto único de acceso a datos: combina Room (almacenamiento local), la API (Retrofit) y las
 * reglas de negocio del caso: clasificación por rangos, generación de alertas, acciones correctivas
 * y cierre validado por un supervisor.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CloroRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val api: CloroApiService,
    private val prefs: PreferenciasRepository,
    private val notificador: Notificador,
    private val alertasApi: AlertasApiService = ApiFactory.crearServicioAlertas()
) {
    private val _usuarioActual = MutableStateFlow<Usuario?>(null)
    val usuarioActual: StateFlow<Usuario?> = _usuarioActual.asStateFlow()

    private val mutexDatos = Mutex()
    private val mutexSync = Mutex()
    private var datosListos = false

    // ---------------------------------------------------------------- Sesión

    suspend fun iniciarSesion(correo: String, contrasena: String): Usuario? {
        asegurarDatosIniciales()
        val usuario = db.usuarioDao().obtenerPorCorreo(correo.trim().lowercase()) ?: return null
        if (usuario.contrasenaHash != Seguridad.hash(usuario.correo, contrasena)) return null
        _usuarioActual.value = usuario
        prefs.guardarSesion(usuario.id)
        return usuario
    }

    suspend fun restaurarSesion() {
        val id = prefs.sesionUsuarioId.first() ?: return
        _usuarioActual.value = db.usuarioDao().obtenerPorId(id)
    }

    suspend fun cerrarSesion() {
        _usuarioActual.value = null
        prefs.cerrarSesion()
    }

    suspend fun granjasDelUsuario(): List<Granja> {
        val usuario = _usuarioActual.value ?: return emptyList()
        return if (usuario.rol == Rol.JEFATURA) {
            db.granjaDao().obtenerTodas()
        } else {
            db.usuarioDao().obtenerGranjasAsignadas(usuario.id)
        }
    }

    // ---------------------------------------------------------------- Consultas observables

    /** Puntos con su última medición: todos para la jefatura, solo los asignados para los demás. */
    val puntos: Flow<List<PuntoResumen>> = _usuarioActual.flatMapLatest { u ->
        if (u == null) flowOf(emptyList())
        else db.puntoMedicionDao().observarResumen(u.rol == Rol.JEFATURA, u.id)
    }

    fun observarPunto(puntoId: Long): Flow<PuntoResumen?> =
        db.puntoMedicionDao().observarResumenPunto(puntoId)

    fun observarHistorial(puntoId: Long, desdeMillis: Long): Flow<List<NivelCloro>> =
        db.nivelCloroDao().observarHistorial(puntoId, desdeMillis)

    fun observarAlertas(soloPendientes: Boolean): Flow<List<AlertaDetalle>> =
        _usuarioActual.flatMapLatest { u ->
            if (u == null) flowOf(emptyList())
            else db.alertaDao().observarAlertas(soloPendientes, u.rol == Rol.JEFATURA, u.id)
        }

    fun observarAlerta(alertaId: Long): Flow<AlertaDetalle?> = db.alertaDao().observarAlerta(alertaId)

    fun observarAcciones(alertaId: Long): Flow<List<AccionCorrectiva>> =
        db.accionCorrectivaDao().observarPorAlerta(alertaId)

    val alertasPendientes: Flow<Int> = _usuarioActual.flatMapLatest { u ->
        if (u == null) flowOf(0)
        else db.alertaDao().observarCantidadPendientes(u.rol == Rol.JEFATURA, u.id)
    }

    fun observarEstadisticas(periodo: Periodo): Flow<List<EstadisticaPunto>> =
        _usuarioActual.flatMapLatest { u ->
            if (u == null) flowOf(emptyList())
            else db.nivelCloroDao().observarEstadisticas(periodo.desdeMillis(), u.rol == Rol.JEFATURA, u.id)
        }

    val pendientesSincronizacion: Flow<Int> = db.nivelCloroDao().observarCantidadPendientes()

    /** Controles manuales registrados hoy por el usuario con sesión activa. */
    val controlesHoy: Flow<Int> = _usuarioActual.flatMapLatest { u ->
        if (u == null) flowOf(0)
        else db.nivelCloroDao().observarControlesManuales(u.nombre, inicioDelDia())
    }

    // ---------------------------------------------------------------- CRUD de puntos de medición

    /** Crea un punto de medición en el microservicio ms-monitoreo (POST) y lo persiste en Room. */
    suspend fun crearPunto(
        granjaId: Long,
        codigo: String,
        galpon: String,
        ubicacion: String,
        tipo: TipoPunto
    ): String? {
        val usuario = _usuarioActual.value
        if (usuario != null && !usuario.rol.puedeGestionarPuntos) {
            return "Tu perfil no permite crear puntos de medición."
        }
        val errorValidacion = ValidadorFormularios.validarPunto(codigo, galpon, ubicacion)
        if (errorValidacion != null) return errorValidacion

        val codigoLimpio = codigo.trim().uppercase()
        val galponLimpio = galpon.trim()
        val ubicacionLimpia = ubicacion.trim()

        if (db.puntoMedicionDao().obtenerPorCodigo(codigoLimpio) != null) {
            return "Ya existe un punto con el código $codigoLimpio."
        }
        val granja = db.granjaDao().obtenerPorId(granjaId)
            ?: return "La granja seleccionada no existe."

        var sincronizado = false
        if (hayConexion()) {
            sincronizado = try {
                api.crearPunto(
                    PuntoDto(
                        codigo = codigoLimpio,
                        granja = granja.nombre,
                        ubicacionGranja = granja.ubicacion,
                        galpon = galponLimpio,
                        ubicacion = ubicacionLimpia,
                        tipo = tipo.name
                    )
                )
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                Log.w("CloroRepository", "Fallo al crear punto $codigoLimpio en backend (HTTP ${e.code()}): ${e.message}", e)
                e.code() == 409
            } catch (e: Exception) {
                Log.w("CloroRepository", "Fallo al crear punto $codigoLimpio en backend: ${e.message}", e)
                false
            }
        }

        val id = db.puntoMedicionDao().insertar(
            PuntoMedicion(
                granjaId = granja.id,
                galpon = galponLimpio,
                codigo = codigoLimpio,
                ubicacion = ubicacionLimpia,
                tipo = tipo,
                sincronizado = sincronizado
            )
        )
        return if (id == -1L) "No se pudo guardar el punto de medición." else null
    }

    /** Actualiza los datos de un punto de medición en ms-monitoreo (PUT) y en Room. */
    suspend fun actualizarPunto(
        puntoId: Long,
        galpon: String,
        ubicacion: String,
        tipo: TipoPunto
    ): String? {
        val usuario = _usuarioActual.value
        if (usuario != null && !usuario.rol.puedeGestionarPuntos) {
            return "Tu perfil no permite editar puntos de medición."
        }
        val errorValidacion = ValidadorFormularios.validarEdicionPunto(galpon, ubicacion)
        if (errorValidacion != null) return errorValidacion

        val actual = db.puntoMedicionDao().obtenerPorId(puntoId)
            ?: return "El punto de medición no existe."
        val granja = db.granjaDao().obtenerPorId(actual.granjaId)
        val actualizado = actual.copy(
            galpon = galpon.trim(),
            ubicacion = ubicacion.trim(),
            tipo = tipo
        )

        intentarEnBackend("actualizar punto ${actual.codigo}") {
            api.actualizarPunto(
                actual.codigo,
                PuntoDto(
                    codigo = actual.codigo,
                    granja = granja?.nombre ?: "",
                    ubicacionGranja = granja?.ubicacion ?: "",
                    galpon = actualizado.galpon,
                    ubicacion = actualizado.ubicacion,
                    tipo = actualizado.tipo.name,
                    id = actual.id
                )
            )
        }

        db.puntoMedicionDao().actualizar(actualizado)
        return null
    }

    /** Elimina un punto de medición en ms-monitoreo (DELETE) y lo borra del DAO local. */
    suspend fun eliminarPunto(puntoId: Long): String? {
        val usuario = _usuarioActual.value
        if (usuario != null && !usuario.rol.puedeGestionarPuntos) {
            return "Tu perfil no permite eliminar puntos de medición."
        }
        val actual = db.puntoMedicionDao().obtenerPorId(puntoId)
            ?: return "El punto de medición no existe."

        intentarEnBackend("eliminar punto ${actual.codigo}") {
            api.eliminarPunto(actual.codigo)
        }

        db.puntoMedicionDao().eliminarPorId(puntoId)
        return null
    }

    // ---------------------------------------------------------------- Registro de mediciones

    /**
     * Registra un control manual junto con su observación y fotografía en Room (SQLite).
     * Queda guardado localmente aunque no haya conexión y se envía a la API cuando es posible (respuesta 12).
     * Si la medición está fuera de rango se genera una alerta.
     */
    suspend fun registrarMedicionManual(
        puntoId: Long,
        valor: Double,
        observacion: String? = null,
        fotoRuta: String? = null
    ): NivelCloro {
        val usuario = _usuarioActual.value ?: throw IllegalStateException("No hay una sesión iniciada.")
        require(usuario.rol.puedeRegistrarMediciones) { "Tu perfil no permite registrar mediciones." }
        require(valor in 0.0..10.0) { "El valor debe estar entre 0,00 y 10,00 ppm." }

        val punto = db.puntoMedicionDao().obtenerPorId(puntoId)
            ?: throw IllegalArgumentException("El punto de medición no existe.")
        require(
            usuario.rol == Rol.JEFATURA ||
                db.usuarioDao().contarAsignacion(usuario.id, punto.granjaId) > 0
        ) { "No tienes asignada la granja de este punto." }

        val valorRedondeado = ClasificadorCloro.redondear(valor)
        val clasificacion = ClasificadorCloro.clasificar(valorRedondeado, prefs.rangos.first())
        val nivel = NivelCloro(
            puntoMedicionId = punto.id,
            valorPpm = valorRedondeado,
            fechaHoraMillis = System.currentTimeMillis(),
            estado = clasificacion.estado,
            registradoPor = usuario.nombre,
            origen = OrigenMedicion.MANUAL,
            sincronizado = false,
            observacion = observacion?.trim()?.takeIf { it.isNotEmpty() },
            fotoRuta = fotoRuta
        )
        val id = db.nivelCloroDao().insertar(nivel)
        if (id == -1L) throw IllegalStateException("Ya existe una medición registrada en ese instante. Inténtalo nuevamente.")

        if (clasificacion.estado == EstadoCloro.CRITICO) {
            notificador.vibrarAlertaCritica()
        } else {
            notificador.vibrarConfirmacion()
        }

        evaluarAlerta(punto, nivel.copy(id = id), clasificacion)
        enviarPendientesSiHayConexion()
        return db.nivelCloroDao().obtenerPorId(id) ?: nivel.copy(id = id)
    }

    /** Elimina una medición en el microservicio ms-monitoreo (DELETE) y la borra del DAO local. */
    suspend fun eliminarMedicion(medicionId: Long): String? {
        val medicion = db.nivelCloroDao().obtenerPorId(medicionId) ?: return "La medición no existe."
        val idRemoto = medicion.remoteId ?: medicionId
        intentarEnBackend("eliminar medición $idRemoto") {
            api.eliminarMedicion(idRemoto)
        }
        db.nivelCloroDao().eliminarPorId(medicionId)
        return null
    }

    // ---------------------------------------------------------------- Alertas y acciones correctivas

    /**
     * Crea la alerta de un punto cuando su medición sale de rango. Hay una sola alerta pendiente por punto:
     * si ya existe y la nueva medición es crítica, se eleva su gravedad. La notificación solo se emite
     * para alertas críticas nuevas o que escalan (respuesta 26).
     */
    private suspend fun evaluarAlerta(punto: PuntoMedicion, nivel: NivelCloro, clasificacion: ResultadoClasificacion) {
        val tipo = clasificacion.desviacion ?: return
        val dao = db.alertaDao()
        val existente = dao.obtenerPendienteDelPunto(punto.id)

        val alertaAfectada: Alerta? = when {
            existente == null -> {
                val nueva = Alerta(
                    puntoMedicionId = punto.id,
                    nivelCloroId = nivel.id,
                    tipo = tipo,
                    severidad = clasificacion.estado,
                    valorPpm = nivel.valorPpm,
                    fechaHoraMillis = nivel.fechaHoraMillis
                )
                val creada = nueva.copy(id = dao.insertar(nueva))
                var remoteId: Long? = null
                intentarEnBackend("crear alerta ${creada.id}") {
                    val remota = alertasApi.crearAlerta(creada.toDto(punto.codigo))
                    remoteId = remota.id.idRemotoValido()?.also { dao.actualizarRemoteId(creada.id, it) }
                }
                creada.copy(remoteId = remoteId)
            }

            clasificacion.estado == EstadoCloro.CRITICO && existente.severidad != EstadoCloro.CRITICO -> {
                val elevada = existente.copy(
                    nivelCloroId = nivel.id,
                    tipo = tipo,
                    severidad = EstadoCloro.CRITICO,
                    valorPpm = nivel.valorPpm
                )
                dao.actualizar(elevada)
                val idRemoto = elevada.remoteId ?: elevada.id
                intentarEnBackend("actualizar alerta $idRemoto") {
                    alertasApi.actualizarAlerta(idRemoto, elevada.toDto(punto.codigo))
                }
                elevada
            }

            else -> null
        }

        if (alertaAfectada != null && alertaAfectada.severidad == EstadoCloro.CRITICO) {
            notificarSiCorresponde(punto, alertaAfectada)
        }
    }

    /** Solo se avisa a operarios y supervisores responsables de la granja afectada (respuesta 20). */
    private suspend fun notificarSiCorresponde(punto: PuntoMedicion, alerta: Alerta) {
        val usuario = _usuarioActual.value ?: return
        if (usuario.rol == Rol.JEFATURA) return
        if (!prefs.notificacionesActivas.first()) return
        if (db.usuarioDao().contarAsignacion(usuario.id, punto.granjaId) == 0) return

        val granja = db.granjaDao().obtenerPorId(punto.granjaId)
        notificador.mostrarAlertaCritica(
            alertaId = alerta.id,
            titulo = "Alerta crítica · ${punto.codigo}",
            texto = "${alerta.tipo.etiqueta}: ${Formato.ppm(alerta.valorPpm)} en " +
                "${granja?.nombre ?: "la granja"}, ${punto.galpon}."
        )
    }

    /** Devuelve un mensaje de error, o null si la acción y su fotografía quedaron registradas en SQLite y ms-alertas. */
    suspend fun registrarAccionCorrectiva(
        alertaId: Long,
        descripcion: String,
        fotoRuta: String? = null
    ): String? {
        val usuario = _usuarioActual.value ?: return "No hay una sesión iniciada."
        if (!usuario.rol.puedeRegistrarMediciones) return "Tu perfil no permite registrar acciones correctivas."
        val errorValidacion = ValidadorFormularios.validarAccionCorrectiva(descripcion)
        if (errorValidacion != null) return errorValidacion
        val texto = descripcion.trim()

        val alerta = db.alertaDao().obtenerPorId(alertaId) ?: return "La alerta no existe."
        if (alerta.estado == EstadoAlerta.CERRADA) return "La alerta ya está cerrada."

        val ahora = System.currentTimeMillis()
        val accionId = db.accionCorrectivaDao().insertar(
            AccionCorrectiva(
                alertaId = alerta.id,
                puntoMedicionId = alerta.puntoMedicionId,
                nivelCloroId = alerta.nivelCloroId,
                descripcion = texto,
                responsable = usuario.nombre,
                fechaHoraMillis = ahora,
                fotoRuta = fotoRuta
            )
        )
        val punto = db.puntoMedicionDao().obtenerPorId(alerta.puntoMedicionId)
        val alertaRemotaId = alerta.remoteId ?: alerta.id
        if (alerta.estado == EstadoAlerta.ABIERTA) {
            val enGestion = alerta.copy(estado = EstadoAlerta.EN_GESTION)
            db.alertaDao().actualizar(enGestion)
            intentarEnBackend("actualizar alerta $alertaRemotaId a EN_GESTION") {
                alertasApi.actualizarAlerta(alertaRemotaId, enGestion.toDto(punto?.codigo ?: ""))
            }
        }
        intentarEnBackend("crear acción correctiva $accionId") {
            val remota = alertasApi.crearAccion(
                AccionCorrectivaDto(
                    id = null,
                    alertaId = alertaRemotaId,
                    codigoPunto = punto?.codigo ?: "",
                    descripcion = texto,
                    responsable = usuario.nombre,
                    fechaHoraMillis = ahora,
                    estadoResolucion = EstadoResolucion.REGISTRADA.aEstadoBackend(),
                    fotoRuta = fotoRuta
                )
            )
            remota.id.idRemotoValido()?.let { db.accionCorrectivaDao().actualizarRemoteId(accionId, it) }
        }
        return null
    }

    /** Edita la descripción de una acción correctiva en ms-alertas (PUT) y en Room antes de cerrar la alerta. */
    suspend fun actualizarAccionCorrectiva(accionId: Long, nuevaDescripcion: String): String? {
        val usuario = _usuarioActual.value
        if (usuario != null && !usuario.rol.puedeRegistrarMediciones) {
            return "Tu perfil no permite editar acciones correctivas."
        }
        val errorValidacion = ValidadorFormularios.validarAccionCorrectiva(nuevaDescripcion)
        if (errorValidacion != null) return errorValidacion
        val texto = nuevaDescripcion.trim()

        val accion = db.accionCorrectivaDao().obtenerPorId(accionId)
            ?: return "La acción correctiva no existe."
        val alerta = db.alertaDao().obtenerPorId(accion.alertaId)
        if (alerta?.estado == EstadoAlerta.CERRADA) {
            return "No se pueden editar acciones de una alerta cerrada."
        }
        val punto = db.puntoMedicionDao().obtenerPorId(accion.puntoMedicionId)
        val actualizada = accion.copy(descripcion = texto)
        val idRemoto = accion.remoteId ?: accion.id
        val alertaRemotaId = alerta?.remoteId ?: accion.alertaId

        intentarEnBackend("actualizar acción correctiva $idRemoto") {
            alertasApi.actualizarAccion(
                idRemoto,
                AccionCorrectivaDto(
                    id = idRemoto,
                    alertaId = alertaRemotaId,
                    codigoPunto = punto?.codigo ?: "",
                    descripcion = texto,
                    responsable = accion.responsable,
                    fechaHoraMillis = accion.fechaHoraMillis,
                    estadoResolucion = accion.estadoResolucion.aEstadoBackend(),
                    fotoRuta = accion.fotoRuta
                )
            )
        }

        db.accionCorrectivaDao().actualizar(actualizada)
        return null
    }

    /** Elimina una acción correctiva en ms-alertas (DELETE) y la borra del DAO local antes de cerrar la alerta. */
    suspend fun eliminarAccionCorrectiva(accionId: Long): String? {
        val usuario = _usuarioActual.value
        if (usuario != null && !usuario.rol.puedeRegistrarMediciones) {
            return "Tu perfil no permite eliminar acciones correctivas."
        }
        val accion = db.accionCorrectivaDao().obtenerPorId(accionId)
            ?: return "La acción correctiva no existe."
        val alerta = db.alertaDao().obtenerPorId(accion.alertaId)
        if (alerta?.estado == EstadoAlerta.CERRADA) {
            return "No se pueden eliminar acciones de una alerta cerrada."
        }

        val idRemoto = accion.remoteId ?: accion.id
        intentarEnBackend("eliminar acción correctiva $idRemoto") {
            alertasApi.eliminarAccion(idRemoto)
        }

        db.accionCorrectivaDao().eliminarPorId(accionId)
        return null
    }

    /**
     * El supervisor cierra la alerta una vez registrada la acción correctiva y verificada una nueva
     * medición dentro del rango aceptable (respuestas 21 y 22). Devuelve un mensaje de error o null.
     */
    suspend fun cerrarAlerta(alertaId: Long): String? {
        val usuario = _usuarioActual.value ?: return "No hay una sesión iniciada."
        if (!usuario.rol.puedeCerrarAlertas) return "Solo un supervisor puede cerrar alertas."

        val alerta = db.alertaDao().obtenerPorId(alertaId) ?: return "La alerta no existe."
        if (alerta.estado == EstadoAlerta.CERRADA) return "La alerta ya está cerrada."

        val ultimaAccion = db.accionCorrectivaDao().obtenerFechaUltimaAccion(alertaId)
            ?: return "Registra al menos una acción correctiva antes de cerrar la alerta."

        val ultima = db.nivelCloroDao().obtenerUltima(alerta.puntoMedicionId)
        if (ultima == null || ultima.fechaHoraMillis <= ultimaAccion) {
            return "Registra una nueva medición del punto después de la acción correctiva."
        }
        if (ultima.estado != EstadoCloro.NORMAL) {
            return "La última medición (${Formato.ppm(ultima.valorPpm)}) sigue fuera del rango normal."
        }

        val cerrada = alerta.copy(
            estado = EstadoAlerta.CERRADA,
            cerradaPor = usuario.nombre,
            fechaCierreMillis = System.currentTimeMillis()
        )
        db.accionCorrectivaDao().validarTodas(alertaId)
        db.alertaDao().actualizar(cerrada)

        val idRemoto = cerrada.remoteId ?: cerrada.id
        intentarEnBackend("cerrar alerta $idRemoto") {
            val punto = db.puntoMedicionDao().obtenerPorId(alerta.puntoMedicionId)
            alertasApi.cerrarAlerta(idRemoto, cerrada.toDto(punto?.codigo ?: ""))
        }
        return null
    }

    private fun Alerta.toDto(codigoPunto: String): AlertaDto = AlertaDto(
        id = remoteId ?: id,
        codigoPunto = codigoPunto,
        tipo = tipo.name,
        severidad = severidad.name,
        valorPpm = valorPpm,
        fechaHoraMillis = fechaHoraMillis,
        estado = estado.name,
        cerradaPor = cerradaPor,
        fechaCierreMillis = fechaCierreMillis
    )

    // ---------------------------------------------------------------- Sincronización con la API

    /**
     * Envía los puntos y controles pendientes y descarga catálogo, últimas mediciones,
     * alertas y acciones correctivas desde Spring Boot.
     * Sin conexión no hace nada: la app sigue mostrando los datos guardados localmente (respuesta 12).
     */
    suspend fun sincronizar(): ResultadoSync = mutexSync.withLock {
        if (!hayConexion()) return@withLock ResultadoSync.SinConexion
        try {
            enviarPuntosPendientes()
            val enviadas = enviarPendientes()
            sincronizarCatalogo()

            val rangos = prefs.rangos.first()
            var nuevas = 0
            val medicionesAEvaluar = mutableListOf<Pair<PuntoMedicion, NivelCloro>>()
            for (dto in api.obtenerUltimasMediciones()) {
                val evaluable = procesarMedicionRemota(dto, rangos)
                if (evaluable.insertada) nuevas++
                if (evaluable.ultimaParaEvaluar != null) {
                    medicionesAEvaluar += evaluable.ultimaParaEvaluar
                }
            }
            sincronizarAlertasRemotas()
            for ((punto, ultima) in medicionesAEvaluar) {
                evaluarAlerta(punto, ultima, ClasificadorCloro.clasificar(ultima.valorPpm, rangos))
            }
            sincronizarAccionesRemotas()
            prefs.guardarUltimaSincronizacion(System.currentTimeMillis())
            ResultadoSync.Exito(nuevas, enviadas)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CloroRepository", "Fallo al sincronizar con backend: ${e.message}", e)
            ResultadoSync.Error(e.message ?: "Error de comunicación con el servidor")
        }
    }

    private data class ResultadoMedicionRemota(
        val insertada: Boolean,
        val ultimaParaEvaluar: Pair<PuntoMedicion, NivelCloro>? = null
    )

    private suspend fun procesarMedicionRemota(dto: MedicionDto, rangos: RangosCloro): ResultadoMedicionRemota {
        val punto = db.puntoMedicionDao().obtenerPorCodigo(dto.codigoPunto)
            ?: return ResultadoMedicionRemota(insertada = false)
        val valor = ClasificadorCloro.redondear(dto.valorPpm)
        val clasificacion = ClasificadorCloro.clasificar(valor, rangos)

        val id = db.nivelCloroDao().insertar(
            NivelCloro(
                puntoMedicionId = punto.id,
                valorPpm = valor,
                fechaHoraMillis = dto.fechaHoraMillis,
                estado = clasificacion.estado,
                registradoPor = dto.registradoPor?.takeIf { it.isNotBlank() } ?: "Sistema de monitoreo",
                origen = OrigenMedicion.API,
                sincronizado = true,
                observacion = dto.observacion?.takeIf { it.isNotBlank() },
                remoteId = dto.id.idRemotoValido()
            )
        )

        val ultima = db.nivelCloroDao().obtenerUltima(punto.id)
        val paraEvaluar = if (ultima != null && ultima.fechaHoraMillis == dto.fechaHoraMillis) {
            punto to ultima
        } else {
            null
        }
        return ResultadoMedicionRemota(insertada = id != -1L, ultimaParaEvaluar = paraEvaluar)
    }

    private suspend fun sincronizarCatalogo() {
        val granjaDao = db.granjaDao()
        val puntoDao = db.puntoMedicionDao()
        for (dto in api.obtenerPuntos()) {
            var granja = granjaDao.obtenerPorNombre(dto.granja)
            if (granja == null) {
                val id = granjaDao.insertar(Granja(nombre = dto.granja, ubicacion = dto.ubicacionGranja))
                granja = granjaDao.obtenerPorId(id) ?: continue
            }
            val tipoRemoto = runCatching { TipoPunto.valueOf(dto.tipo) }.getOrDefault(TipoPunto.BEBEDERO)
            val existente = puntoDao.obtenerPorCodigo(dto.codigo)
            if (existente == null) {
                puntoDao.insertar(
                    PuntoMedicion(
                        granjaId = granja.id,
                        galpon = dto.galpon,
                        codigo = dto.codigo,
                        ubicacion = dto.ubicacion,
                        tipo = tipoRemoto,
                        sincronizado = true
                    )
                )
            } else if (
                existente.galpon != dto.galpon ||
                existente.ubicacion != dto.ubicacion ||
                existente.tipo != tipoRemoto ||
                !existente.sincronizado
            ) {
                puntoDao.actualizar(
                    existente.copy(
                        galpon = dto.galpon,
                        ubicacion = dto.ubicacion,
                        tipo = tipoRemoto,
                        sincronizado = true
                    )
                )
            }
        }
    }

    private suspend fun sincronizarAlertasRemotas() {
        val puntoDao = db.puntoMedicionDao()
        val nivelDao = db.nivelCloroDao()
        val alertaDao = db.alertaDao()

        for (localSinSync in alertaDao.obtenerSinSincronizar()) {
            val punto = puntoDao.obtenerPorId(localSinSync.puntoMedicionId) ?: continue
            val remota = alertasApi.crearAlerta(localSinSync.toDto(punto.codigo))
            val idRemoto = remota.id.idRemotoValido() ?: continue
            alertaDao.actualizarRemoteId(localSinSync.id, idRemoto)
            if (localSinSync.estado == EstadoAlerta.CERRADA) {
                alertasApi.cerrarAlerta(idRemoto, localSinSync.copy(remoteId = idRemoto).toDto(punto.codigo))
            }
        }

        for (dto in alertasApi.obtenerAlertas()) {
            val punto = puntoDao.obtenerPorCodigo(dto.codigoPunto) ?: continue
            val ultima = nivelDao.obtenerUltima(punto.id) ?: continue
            val tipo = runCatching { TipoDesviacion.valueOf(dto.tipo) }.getOrNull() ?: continue
            val severidad = runCatching { EstadoCloro.valueOf(dto.severidad) }.getOrNull() ?: continue
            val estado = runCatching { EstadoAlerta.valueOf(dto.estado) }.getOrDefault(EstadoAlerta.ABIERTA)
            val idRemoto = dto.id.idRemotoValido()

            val existente = idRemoto?.let { alertaDao.obtenerPorRemoteId(it) }
                ?: alertaDao.obtenerPendienteDelPunto(punto.id)

            if (existente == null && estado != EstadoAlerta.CERRADA) {
                alertaDao.insertar(
                    Alerta(
                        puntoMedicionId = punto.id,
                        nivelCloroId = ultima.id,
                        tipo = tipo,
                        severidad = severidad,
                        valorPpm = dto.valorPpm,
                        fechaHoraMillis = dto.fechaHoraMillis,
                        estado = estado,
                        cerradaPor = dto.cerradaPor,
                        fechaCierreMillis = dto.fechaCierreMillis,
                        remoteId = idRemoto
                    )
                )
            } else if (existente != null) {
                if (existente.remoteId == null && idRemoto != null) {
                    alertaDao.actualizarRemoteId(existente.id, idRemoto)
                }
                if (estado == EstadoAlerta.CERRADA && existente.estado != EstadoAlerta.CERRADA) {
                    alertaDao.actualizar(
                        existente.copy(
                            estado = EstadoAlerta.CERRADA,
                            cerradaPor = dto.cerradaPor ?: existente.cerradaPor,
                            fechaCierreMillis = dto.fechaCierreMillis ?: System.currentTimeMillis(),
                            remoteId = idRemoto ?: existente.remoteId
                        )
                    )
                }
            }
        }
    }

    private suspend fun sincronizarAccionesRemotas() {
        val alertaDao = db.alertaDao()
        val puntoDao = db.puntoMedicionDao()
        val accionDao = db.accionCorrectivaDao()

        for (accion in accionDao.obtenerSinSincronizar()) {
            val alerta = alertaDao.obtenerPorId(accion.alertaId) ?: continue
            val alertaRemotaId = alerta.remoteId.idRemotoValido() ?: continue
            val punto = puntoDao.obtenerPorId(accion.puntoMedicionId)
            val remota = alertasApi.crearAccion(
                AccionCorrectivaDto(
                    id = null,
                    alertaId = alertaRemotaId,
                    codigoPunto = punto?.codigo ?: "",
                    descripcion = accion.descripcion,
                    responsable = accion.responsable,
                    fechaHoraMillis = accion.fechaHoraMillis,
                    estadoResolucion = accion.estadoResolucion.aEstadoBackend(),
                    fotoRuta = accion.fotoRuta
                )
            )
            remota.id.idRemotoValido()?.let { accionDao.actualizarRemoteId(accion.id, it) }
        }

        for (dto in alertasApi.obtenerAcciones()) {
            val idRemoto = dto.id.idRemotoValido() ?: continue
            if (accionDao.obtenerPorRemoteId(idRemoto) != null) continue
            val alertaLocal = alertaDao.obtenerPorRemoteId(dto.alertaId) ?: continue
            accionDao.insertar(
                AccionCorrectiva(
                    alertaId = alertaLocal.id,
                    puntoMedicionId = alertaLocal.puntoMedicionId,
                    nivelCloroId = alertaLocal.nivelCloroId,
                    descripcion = dto.descripcion,
                    responsable = dto.responsable,
                    fechaHoraMillis = dto.fechaHoraMillis,
                    estadoResolucion = estadoResolucionDesdeBackend(dto.estadoResolucion),
                    fotoRuta = dto.fotoRuta,
                    remoteId = idRemoto
                )
            )
        }
    }

    private suspend fun enviarPuntosPendientes() {
        for (punto in db.puntoMedicionDao().obtenerPendientes()) {
            val granja = db.granjaDao().obtenerPorId(punto.granjaId) ?: continue
            try {
                api.crearPunto(
                    PuntoDto(
                        codigo = punto.codigo,
                        granja = granja.nombre,
                        ubicacionGranja = granja.ubicacion,
                        galpon = punto.galpon,
                        ubicacion = punto.ubicacion,
                        tipo = punto.tipo.name
                    )
                )
                db.puntoMedicionDao().marcarSincronizado(punto.id)
            } catch (e: HttpException) {
                if (e.code() == 409) {
                    db.puntoMedicionDao().marcarSincronizado(punto.id)
                } else {
                    throw e
                }
            }
        }
    }

    private suspend fun enviarPendientes(): Int {
        var enviadas = 0
        for (nivel in db.nivelCloroDao().obtenerPendientes()) {
            val punto = db.puntoMedicionDao().obtenerPorId(nivel.puntoMedicionId) ?: continue
            val respuesta = api.enviarMedicion(
                MedicionDto(
                    codigoPunto = punto.codigo,
                    valorPpm = nivel.valorPpm,
                    fechaHoraMillis = nivel.fechaHoraMillis,
                    id = nivel.remoteId,
                    observacion = nivel.observacion,
                    registradoPor = nivel.registradoPor
                )
            )
            db.nivelCloroDao().marcarSincronizada(nivel.id)
            respuesta.id.idRemotoValido()?.let { db.nivelCloroDao().actualizarRemoteId(nivel.id, it) }
            enviadas++
        }
        return enviadas
    }

    private suspend fun enviarPendientesSiHayConexion() {
        mutexSync.withLock {
            if (!hayConexion()) return@withLock
            try {
                enviarPuntosPendientes()
                enviarPendientes()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CloroRepository", "Fallo al enviar pendientes al backend: ${e.message}", e)
            }
        }
    }

    private suspend inline fun intentarEnBackend(
        operacion: String,
        crossinline bloque: suspend () -> Unit
    ): Boolean {
        if (!hayConexion()) return false
        return try {
            bloque()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CloroRepository", "Fallo al $operacion en backend: ${e.message}", e)
            false
        }
    }

    private fun Long?.idRemotoValido(): Long? = this?.takeIf { it > 0L }

    private fun EstadoResolucion.aEstadoBackend(): String = when (this) {
        EstadoResolucion.REGISTRADA -> "REGISTRADA"
        EstadoResolucion.VALIDADA -> "VERIFICADA"
    }

    private fun estadoResolucionDesdeBackend(valor: String): EstadoResolucion =
        when (valor.trim().uppercase()) {
            "VERIFICADA", "VALIDADA" -> EstadoResolucion.VALIDADA
            else -> EstadoResolucion.REGISTRADA
        }

    private suspend fun hayConexion(): Boolean = when {
        prefs.simularSinConexion.first() -> false
        ApiConfig.USAR_API_SIMULADA -> true
        else -> redDisponible()
    }

    private fun redDisponible(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val red = manager.activeNetwork ?: return false
        val capacidades = manager.getNetworkCapabilities(red) ?: return false
        return capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ---------------------------------------------------------------- Datos iniciales ficticios

    /** Carga usuarios, granjas, puntos e historial ficticios la primera vez que se abre la app. */
    suspend fun asegurarDatosIniciales() = mutexDatos.withLock {
        if (datosListos) return@withLock
        db.withTransaction {
            if (db.usuarioDao().contar() == 0) cargarUsuariosGranjasYPuntos()
            if (db.nivelCloroDao().contar() == 0) cargarHistorial()
        }
        datosListos = true
    }

    private suspend fun cargarUsuariosGranjasYPuntos() {
        val granjaIds = mutableListOf<Long>()
        for (g in SimuladorCloro.puntos.distinctBy { it.granja }) {
            granjaIds += db.granjaDao().insertar(Granja(nombre = g.granja, ubicacion = g.ubicacionGranja))
        }
        for (p in SimuladorCloro.puntos) {
            val granja = db.granjaDao().obtenerPorNombre(p.granja) ?: continue
            db.puntoMedicionDao().insertar(
                PuntoMedicion(granjaId = granja.id, galpon = p.galpon, codigo = p.codigo, ubicacion = p.ubicacion, tipo = p.tipo)
            )
        }
        for (u in DatosIniciales.usuarios) {
            val usuarioId = db.usuarioDao().insertar(
                Usuario(
                    nombre = u.nombre,
                    correo = u.correo,
                    contrasenaHash = Seguridad.hash(u.correo, DatosIniciales.CLAVE_DEMO),
                    rol = u.rol
                )
            )
            for (indice in u.granjas) {
                granjaIds.getOrNull(indice)?.let { db.usuarioDao().asignarGranja(UsuarioGranja(usuarioId, it)) }
            }
        }
    }

    private suspend fun cargarHistorial() {
        val rangos = RangosCloro()
        val idPorCodigo = db.puntoMedicionDao().let { dao ->
            SimuladorCloro.puntos.mapNotNull { p -> dao.obtenerPorCodigo(p.codigo)?.let { p.codigo to it.id } }.toMap()
        }
        val mediciones = SimuladorCloro.historial(dias = 30, ahoraMs = System.currentTimeMillis())
            .mapNotNull { dto ->
                val puntoId = idPorCodigo[dto.codigoPunto] ?: return@mapNotNull null
                NivelCloro(
                    puntoMedicionId = puntoId,
                    valorPpm = dto.valorPpm,
                    fechaHoraMillis = dto.fechaHoraMillis,
                    estado = ClasificadorCloro.clasificar(dto.valorPpm, rangos).estado,
                    registradoPor = "Sistema de monitoreo",
                    origen = OrigenMedicion.API,
                    sincronizado = true
                )
            }
        db.nivelCloroDao().insertarTodas(mediciones)
    }

    private fun inicioDelDia(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
