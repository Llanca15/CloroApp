package com.example.cloroapp

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.room.withTransaction
import com.example.cloroapp.data.AccionCorrectiva
import com.example.cloroapp.data.AccionCorrectivaDao
import com.example.cloroapp.data.Alerta
import com.example.cloroapp.data.AlertaDao
import com.example.cloroapp.data.AlertaDetalle
import com.example.cloroapp.data.AppDatabase
import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.DatosIniciales
import com.example.cloroapp.data.EstadisticaPunto
import com.example.cloroapp.data.Granja
import com.example.cloroapp.data.GranjaDao
import com.example.cloroapp.data.NivelCloro
import com.example.cloroapp.data.NivelCloroDao
import com.example.cloroapp.data.PreferenciasRepository
import com.example.cloroapp.data.PuntoMedicion
import com.example.cloroapp.data.PuntoMedicionDao
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.data.ResultadoSync
import com.example.cloroapp.data.Usuario
import com.example.cloroapp.data.UsuarioDao
import com.example.cloroapp.data.UsuarioGranja
import com.example.cloroapp.data.remote.AccionCorrectivaDto
import com.example.cloroapp.data.remote.AlertaDto
import com.example.cloroapp.data.remote.AlertasApiService
import com.example.cloroapp.data.remote.ApiFactory
import com.example.cloroapp.data.remote.CloroApiService
import com.example.cloroapp.data.remote.MedicionDto
import com.example.cloroapp.data.remote.PuntoDto
import com.example.cloroapp.domain.EstadoAlerta
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.EstadoResolucion
import com.example.cloroapp.domain.Periodo
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.Rol
import com.example.cloroapp.domain.Seguridad
import com.example.cloroapp.domain.TipoDesviacion
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.notificaciones.Notificador
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class CloroRepositoryTest {

    private lateinit var context: Context
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var network: Network
    private lateinit var capabilities: NetworkCapabilities
    private lateinit var db: AppDatabase
    private lateinit var usuarioDao: UsuarioDao
    private lateinit var granjaDao: GranjaDao
    private lateinit var puntoDao: PuntoMedicionDao
    private lateinit var nivelDao: NivelCloroDao
    private lateinit var alertaDao: AlertaDao
    private lateinit var accionDao: AccionCorrectivaDao
    private lateinit var api: CloroApiService
    private lateinit var alertasApi: AlertasApiService
    private lateinit var prefs: PreferenciasRepository
    private lateinit var notificador: Notificador
    private lateinit var repo: CloroRepository

    private val operario = Usuario(
        id = 1L,
        nombre = "Luis Contreras",
        correo = "operario1@cloroapp.cl",
        contrasenaHash = Seguridad.hash("operario1@cloroapp.cl", "cloro123"),
        rol = Rol.OPERARIO
    )
    private val supervisor = Usuario(
        id = 2L,
        nombre = "Camila Rojas",
        correo = "supervisor1@cloroapp.cl",
        contrasenaHash = Seguridad.hash("supervisor1@cloroapp.cl", "cloro123"),
        rol = Rol.SUPERVISOR
    )
    private val jefatura = Usuario(
        id = 3L,
        nombre = "Marcela Soto",
        correo = "jefatura1@cloroapp.cl",
        contrasenaHash = Seguridad.hash("jefatura1@cloroapp.cl", "cloro123"),
        rol = Rol.JEFATURA
    )
    private val granjaMelipilla = Granja(id = 10L, nombre = "Granja Melipilla", ubicacion = "Melipilla, RM")
    private val puntoMel01 = PuntoMedicion(
        id = 100L,
        granjaId = 10L,
        galpon = "Galpón 1",
        codigo = "MEL-01",
        ubicacion = "Salida de tanque",
        tipo = TipoPunto.TANQUE
    )

    @Before
    fun setUp() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        context = mockk(relaxed = true)
        connectivityManager = mockk(relaxed = true)
        network = mockk(relaxed = true)
        capabilities = mockk(relaxed = true)

        every { context.getSystemService(ConnectivityManager::class.java) } returns connectivityManager
        every { connectivityManager.activeNetwork } returns network
        every { connectivityManager.getNetworkCapabilities(network) } returns capabilities
        every { capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) } returns true

        db = mockk(relaxed = true)
        usuarioDao = mockk(relaxed = true)
        granjaDao = mockk(relaxed = true)
        puntoDao = mockk(relaxed = true)
        nivelDao = mockk(relaxed = true)
        alertaDao = mockk(relaxed = true)
        accionDao = mockk(relaxed = true)
        api = mockk(relaxed = true)
        alertasApi = mockk(relaxed = true)
        prefs = mockk(relaxed = true)
        notificador = mockk(relaxed = true)

        every { db.usuarioDao() } returns usuarioDao
        every { db.granjaDao() } returns granjaDao
        every { db.puntoMedicionDao() } returns puntoDao
        every { db.nivelCloroDao() } returns nivelDao
        every { db.alertaDao() } returns alertaDao
        every { db.accionCorrectivaDao() } returns accionDao

        val transactionLambda = slot<suspend () -> Any?>()
        coEvery { db.withTransaction(capture(transactionLambda)) } coAnswers {
            transactionLambda.captured.invoke()
        }

        coEvery { usuarioDao.contar() } returns 15
        coEvery { nivelDao.contar() } returns 100
        every { prefs.rangos } returns flowOf(RangosCloro())
        every { prefs.notificacionesActivas } returns flowOf(true)
        every { prefs.simularSinConexion } returns flowOf(false)
        every { prefs.sesionUsuarioId } returns flowOf(null)
        every { nivelDao.observarCantidadPendientes() } returns flowOf(0)
        coEvery { alertaDao.obtenerPorRemoteId(any()) } returns null
        coEvery { accionDao.obtenerPorRemoteId(any()) } returns null

        repo = CloroRepository(
            context = context,
            db = db,
            api = api,
            prefs = prefs,
            notificador = notificador,
            alertasApi = alertasApi
        )
    }

    @After
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Test
    fun iniciarSesion_validoEInvalido_yRestaurarCerrarSesion() = runTest {
        coEvery { usuarioDao.obtenerPorCorreo("operario1@cloroapp.cl") } returns operario
        coEvery { usuarioDao.obtenerPorCorreo("noexiste@cloroapp.cl") } returns null

        assertNull(repo.iniciarSesion("noexiste@cloroapp.cl", "cloro123"))
        assertNull(repo.iniciarSesion("operario1@cloroapp.cl", "claveIncorrecta"))

        val exito = repo.iniciarSesion("operario1@cloroapp.cl", "cloro123")
        assertEquals(operario, exito)
        assertEquals(operario, repo.usuarioActual.value)
        coVerify { prefs.guardarSesion(operario.id) }

        coEvery { usuarioDao.obtenerGranjasAsignadas(operario.id) } returns listOf(granjaMelipilla)
        assertEquals(1, repo.granjasDelUsuario().size)

        repo.cerrarSesion()
        assertNull(repo.usuarioActual.value)

        every { prefs.sesionUsuarioId } returns flowOf(jefatura.id)
        coEvery { usuarioDao.obtenerPorId(jefatura.id) } returns jefatura
        coEvery { granjaDao.obtenerTodas() } returns listOf(granjaMelipilla)
        repo.restaurarSesion()
        assertEquals(jefatura, repo.usuarioActual.value)
        assertEquals(1, repo.granjasDelUsuario().size)
    }

    @Test
    fun asegurarDatosIniciales_cargaSemillaCuandoBaseEstaVacia() = runTest {
        coEvery { usuarioDao.contar() } returns 0
        coEvery { nivelDao.contar() } returns 0
        coEvery { granjaDao.insertar(any()) } returns 10L
        coEvery { granjaDao.obtenerPorNombre(any()) } returns granjaMelipilla
        coEvery { puntoDao.insertar(any()) } returns 100L
        coEvery { puntoDao.obtenerPorCodigo(any()) } returns puntoMel01
        coEvery { usuarioDao.insertar(any()) } returns 1L

        repo.asegurarDatosIniciales()

        coVerify(atLeast = 1) { granjaDao.insertar(any()) }
        coVerify(atLeast = 1) { puntoDao.insertar(any()) }
        coVerify(atLeast = 1) { usuarioDao.insertar(any()) }
        coVerify(atLeast = 1) { nivelDao.insertarTodas(any()) }
        assertEquals(15, DatosIniciales.usuarios.size)
    }

    @Test
    fun registrarMedicionManual_calculaEstado_creaYEscalaAlerta() = runTest {
        coEvery { usuarioDao.obtenerPorCorreo(operario.correo) } returns operario
        repo.iniciarSesion(operario.correo, "cloro123")

        coEvery { puntoDao.obtenerPorId(100L) } returns puntoMel01
        coEvery { usuarioDao.contarAsignacion(operario.id, 10L) } returns 1
        coEvery { granjaDao.obtenerPorId(10L) } returns granjaMelipilla
        coEvery { nivelDao.obtenerPendientes() } returns emptyList()

        // 1) Medición en advertencia (2.5 ppm) -> crea alerta ABIERTA con severidad ADVERTENCIA
        coEvery { nivelDao.insertar(any()) } returns 501L
        coEvery { nivelDao.obtenerPorId(501L) } returns null
        coEvery { alertaDao.obtenerPendienteDelPunto(100L) } returns null
        coEvery { alertaDao.insertar(any()) } returns 900L

        val nivelAdv = repo.registrarMedicionManual(100L, 2.5, "Leve baja", "/tmp/foto1.jpg")
        assertEquals(EstadoCloro.ADVERTENCIA, nivelAdv.estado)
        verify { notificador.vibrarConfirmacion() }
        coVerify { alertaDao.insertar(match { it.severidad == EstadoCloro.ADVERTENCIA && it.tipo == TipoDesviacion.INSUFICIENTE }) }
        coVerify { alertasApi.crearAlerta(any()) }

        // 2) Medición crítica (1.2 ppm) -> escala la alerta existente a CRITICO y emite notificación
        val alertaPrevia = Alerta(
            id = 900L,
            puntoMedicionId = 100L,
            nivelCloroId = 501L,
            tipo = TipoDesviacion.INSUFICIENTE,
            severidad = EstadoCloro.ADVERTENCIA,
            valorPpm = 2.5,
            fechaHoraMillis = 1000L
        )
        coEvery { nivelDao.insertar(any()) } returns 502L
        coEvery { nivelDao.obtenerPorId(502L) } returns null
        coEvery { alertaDao.obtenerPendienteDelPunto(100L) } returns alertaPrevia

        val nivelCrit = repo.registrarMedicionManual(100L, 1.2, "Bomba detenida")
        assertEquals(EstadoCloro.CRITICO, nivelCrit.estado)
        verify { notificador.vibrarAlertaCritica() }
        coVerify { alertaDao.actualizar(match { it.id == 900L && it.severidad == EstadoCloro.CRITICO }) }
        verify { notificador.mostrarAlertaCritica(eq(900L), any(), any()) }
    }

    @Test
    fun accionesCorrectivas_registrarEditarEliminar_yCerrarAlertaPorSupervisor() = runTest {
        coEvery { usuarioDao.obtenerPorCorreo(supervisor.correo) } returns supervisor
        repo.iniciarSesion(supervisor.correo, "cloro123")

        val alertaAbierta = Alerta(
            id = 900L,
            puntoMedicionId = 100L,
            nivelCloroId = 501L,
            tipo = TipoDesviacion.INSUFICIENTE,
            severidad = EstadoCloro.CRITICO,
            valorPpm = 1.4,
            fechaHoraMillis = 1000L,
            estado = EstadoAlerta.ABIERTA
        )
        coEvery { alertaDao.obtenerPorId(900L) } returns alertaAbierta
        coEvery { puntoDao.obtenerPorId(100L) } returns puntoMel01
        coEvery { accionDao.insertar(any()) } returns 300L

        // Registrar acción correctiva (POST)
        val errCorta = repo.registrarAccionCorrectiva(900L, "corta")
        assertNotNull(errCorta)

        val okRegistro = repo.registrarAccionCorrectiva(900L, "Se reguló la bomba dosificadora y se purgó la línea.")
        assertNull(okRegistro)
        coVerify { alertaDao.actualizar(match { it.estado == EstadoAlerta.EN_GESTION }) }
        coVerify { alertasApi.crearAccion(any()) }

        // Editar acción correctiva (PUT)
        val accionGuardada = AccionCorrectiva(
            id = 300L,
            alertaId = 900L,
            puntoMedicionId = 100L,
            nivelCloroId = 501L,
            descripcion = "Se reguló la bomba dosificadora y se purgó la línea.",
            responsable = supervisor.nombre,
            fechaHoraMillis = 2000L
        )
        coEvery { accionDao.obtenerPorId(300L) } returns accionGuardada
        val okEditar = repo.actualizarAccionCorrectiva(300L, "Se reemplazó válvula inyectora y se purgó la red por 10 minutos.")
        assertNull(okEditar)
        coVerify { alertasApi.actualizarAccion(eq(300L), any()) }
        coVerify { accionDao.actualizar(match { it.descripcion.contains("reemplazó válvula") }) }

        // Eliminar acción correctiva (DELETE)
        val okEliminar = repo.eliminarAccionCorrectiva(300L)
        assertNull(okEliminar)
        coVerify { alertasApi.eliminarAccion(300L) }
        coVerify { accionDao.eliminarPorId(300L) }

        // Cerrar alerta: falla si la última medición no es posterior o no es NORMAL
        coEvery { accionDao.obtenerFechaUltimaAccion(900L) } returns 2000L
        coEvery { nivelDao.obtenerUltima(100L) } returns NivelCloro(
            id = 502L,
            puntoMedicionId = 100L,
            valorPpm = 2.1,
            fechaHoraMillis = 3000L,
            estado = EstadoCloro.ADVERTENCIA,
            registradoPor = supervisor.nombre
        )
        assertNotNull(repo.cerrarAlerta(900L))

        // Cerrar alerta exitoso cuando la nueva medición es NORMAL
        coEvery { nivelDao.obtenerUltima(100L) } returns NivelCloro(
            id = 503L,
            puntoMedicionId = 100L,
            valorPpm = 4.1,
            fechaHoraMillis = 4000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = supervisor.nombre
        )
        assertNull(repo.cerrarAlerta(900L))
        coVerify { accionDao.validarTodas(900L) }
        coVerify { alertaDao.actualizar(match { it.estado == EstadoAlerta.CERRADA && it.cerradaPor == supervisor.nombre }) }
        coVerify { alertasApi.cerrarAlerta(eq(900L), any()) }
    }

    @Test
    fun crudPuntosYMediciones_postPutDelete() = runTest {
        coEvery { usuarioDao.obtenerPorCorreo(supervisor.correo) } returns supervisor
        repo.iniciarSesion(supervisor.correo, "cloro123")

        // POST Crear punto
        coEvery { puntoDao.obtenerPorCodigo("MEL-05") } returns null
        coEvery { granjaDao.obtenerPorId(10L) } returns granjaMelipilla
        coEvery { puntoDao.insertar(any()) } returns 105L

        val errCrear = repo.crearPunto(10L, "MEL-05", "Galpón 5", "Línea norte de bebederos", TipoPunto.BEBEDERO)
        assertNull(errCrear)
        coVerify { api.crearPunto(match { it.codigo == "MEL-05" && it.galpon == "Galpón 5" }) }
        coVerify { puntoDao.insertar(match { it.codigo == "MEL-05" }) }

        // PUT Actualizar punto
        coEvery { puntoDao.obtenerPorId(100L) } returns puntoMel01
        val errActualizar = repo.actualizarPunto(100L, "Galpón 1 Renovado", "Tanque principal norte", TipoPunto.TANQUE)
        assertNull(errActualizar)
        coVerify { api.actualizarPunto(eq("MEL-01"), match { it.galpon == "Galpón 1 Renovado" }) }
        coVerify { puntoDao.actualizar(match { it.galpon == "Galpón 1 Renovado" }) }

        // DELETE Eliminar punto
        val errEliminarPunto = repo.eliminarPunto(100L)
        assertNull(errEliminarPunto)
        coVerify { api.eliminarPunto("MEL-01") }
        coVerify { puntoDao.eliminarPorId(100L) }

        // DELETE Eliminar medición
        val medicion = NivelCloro(
            id = 700L,
            puntoMedicionId = 100L,
            valorPpm = 3.9,
            fechaHoraMillis = 5000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = supervisor.nombre
        )
        coEvery { nivelDao.obtenerPorId(700L) } returns medicion
        assertNull(repo.eliminarMedicion(700L))
        coVerify { api.eliminarMedicion(700L) }
        coVerify { nivelDao.eliminarPorId(700L) }
    }

    @Test
    fun sincronizar_exitosoYSinConexionYManejoError() = runTest {
        // Sin conexión
        every { prefs.simularSinConexion } returns flowOf(true)
        assertEquals(ResultadoSync.SinConexion, repo.sincronizar())

        // Con conexión: envía pendientes, sincroniza catálogo, mediciones y alertas
        every { prefs.simularSinConexion } returns flowOf(false)
        val pendiente = NivelCloro(
            id = 600L,
            puntoMedicionId = 100L,
            valorPpm = 4.0,
            fechaHoraMillis = 1000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = "Luis Contreras",
            sincronizado = false
        )
        coEvery { nivelDao.obtenerPendientes() } returns listOf(pendiente)
        coEvery { puntoDao.obtenerPorId(100L) } returns puntoMel01
        coEvery { api.obtenerPuntos() } returns listOf(
            PuntoDto("MEL-01", "Granja Melipilla", "Melipilla, RM", "Galpón 1 Actualizado", "Salida tanque", "TANQUE")
        )
        coEvery { granjaDao.obtenerPorNombre("Granja Melipilla") } returns granjaMelipilla
        coEvery { puntoDao.obtenerPorCodigo("MEL-01") } returns puntoMel01
        coEvery { api.obtenerUltimasMediciones() } returns listOf(
            MedicionDto("MEL-01", 4.2, 9000L, id = 10L, observacion = "OK", registradoPor = "Sensor")
        )
        coEvery { nivelDao.insertar(any()) } returns 601L
        coEvery { nivelDao.obtenerUltima(100L) } returns NivelCloro(
            id = 601L,
            puntoMedicionId = 100L,
            valorPpm = 4.2,
            fechaHoraMillis = 9000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = "Sensor"
        )
        coEvery { alertasApi.obtenerAlertas() } returns listOf(
            AlertaDto(
                id = 1L,
                codigoPunto = "MEL-01",
                tipo = "INSUFICIENTE",
                severidad = "CRITICO",
                valorPpm = 1.5,
                fechaHoraMillis = 8000L,
                estado = "ABIERTA"
            )
        )
        coEvery { alertaDao.obtenerPendienteDelPunto(100L) } returns null

        val resultado = repo.sincronizar()
        assertEquals(ResultadoSync.Exito(nuevas = 1, enviadas = 1), resultado)
        coVerify { nivelDao.marcarSincronizada(600L) }
        coVerify { puntoDao.actualizar(any()) }
        coVerify { alertaDao.insertar(any()) }

        // Error de red
        coEvery { nivelDao.obtenerPendientes() } throws IOException("Fallo de servidor")
        val resError = repo.sincronizar()
        assertTrue(resError is ResultadoSync.Error)
    }

    @Test
    fun flujosObservablesYModelosDtos() = runTest {
        coEvery { usuarioDao.obtenerPorCorreo(jefatura.correo) } returns jefatura
        val resumen = PuntoResumen(100L, "MEL-01", "Galpón 1", TipoPunto.TANQUE, "Salida", 10L, "Granja Melipilla", 4.0, EstadoCloro.NORMAL, 1000L)
        every { puntoDao.observarResumen(true, jefatura.id) } returns flowOf(listOf(resumen))
        every { puntoDao.observarResumenPunto(100L) } returns flowOf(resumen)
        every { nivelDao.observarHistorial(100L, any()) } returns flowOf(emptyList())
        every { alertaDao.observarAlertas(true, true, jefatura.id) } returns flowOf(emptyList())
        every { alertaDao.observarAlerta(1L) } returns flowOf(null)
        every { accionDao.observarPorAlerta(1L) } returns flowOf(emptyList())
        every { alertaDao.observarCantidadPendientes(true, jefatura.id) } returns flowOf(2)
        every { nivelDao.observarEstadisticas(any(), true, jefatura.id) } returns flowOf(
            listOf(EstadisticaPunto(100L, "MEL-01", "Galpón 1", 10L, "Granja Melipilla", 4.0, 3.5, 4.5, 10, 0))
        )
        every { nivelDao.observarControlesManuales(jefatura.nombre, any()) } returns flowOf(3)

        repo.iniciarSesion(jefatura.correo, "cloro123")

        assertEquals(1, repo.puntos.first().size)
        assertEquals(resumen, repo.observarPunto(100L).first())
        assertTrue(repo.observarHistorial(100L, 0L).first().isEmpty())
        assertTrue(repo.observarAlertas(true).first().isEmpty())
        assertNull(repo.observarAlerta(1L).first())
        assertTrue(repo.observarAcciones(1L).first().isEmpty())
        assertEquals(2, repo.alertasPendientes.first())
        assertEquals(1, repo.observarEstadisticas(Periodo.D7).first().size)
        assertEquals(3, repo.controlesHoy.first())

        val alertaDetalle = AlertaDetalle(
            alerta = Alerta(1L, 100L, 500L, TipoDesviacion.EXCESIVO, EstadoCloro.ADVERTENCIA, 5.5, 1000L),
            codigoPunto = "MEL-01",
            galpon = "Galpón 1",
            granjaId = 10L,
            granjaNombre = "Granja Melipilla"
        )
        assertEquals("MEL-01", alertaDetalle.codigoPunto)
        assertEquals(10L, UsuarioGranja(1L, 10L).granjaId)
        assertEquals(EstadoResolucion.REGISTRADA.name, AccionCorrectivaDto(alertaId = 1L, descripcion = "OK", responsable = "Op", fechaHoraMillis = 1L).estadoResolucion)
        assertNotNull(ApiFactory.crearServicio())
        assertNotNull(ApiFactory.crearServicioAlertas())
    }

    @Test
    fun sincronizaIdsRemotos_enAlertasAccionesMedicionesYPuntosOffline() = runTest {
        coEvery { usuarioDao.obtenerPorCorreo(supervisor.correo) } returns supervisor
        repo.iniciarSesion(supervisor.correo, "cloro123")

        // 1) Alerta creada localmente guarda el ID asignado por ms-alertas
        coEvery { puntoDao.obtenerPorId(100L) } returns puntoMel01
        coEvery { usuarioDao.contarAsignacion(supervisor.id, 10L) } returns 1
        coEvery { granjaDao.obtenerPorId(10L) } returns granjaMelipilla
        coEvery { nivelDao.insertar(any()) } returns 510L
        coEvery { nivelDao.obtenerPorId(510L) } returns null
        coEvery { alertaDao.obtenerPendienteDelPunto(100L) } returns null
        coEvery { alertaDao.insertar(any()) } returns 1L
        coEvery { alertasApi.crearAlerta(any()) } returns AlertaDto(
            id = 42L,
            codigoPunto = "MEL-01",
            tipo = "INSUFICIENTE",
            severidad = "CRITICO",
            valorPpm = 1.5,
            fechaHoraMillis = 1000L
        )
        coEvery { nivelDao.obtenerPendientes() } returns emptyList()

        repo.registrarMedicionManual(100L, 1.5, "Bajo cloro")
        coVerify { alertaDao.actualizarRemoteId(1L, 42L) }

        // 2) Acción correctiva y cierre usan el remoteId (42L) de la alerta y guardan el remoteId (77L) de la acción
        val alertaConRemoteId = Alerta(
            id = 1L,
            puntoMedicionId = 100L,
            nivelCloroId = 510L,
            tipo = TipoDesviacion.INSUFICIENTE,
            severidad = EstadoCloro.CRITICO,
            valorPpm = 1.5,
            fechaHoraMillis = 1000L,
            estado = EstadoAlerta.ABIERTA,
            remoteId = 42L
        )
        coEvery { alertaDao.obtenerPorId(1L) } returns alertaConRemoteId
        coEvery { accionDao.insertar(any()) } returns 5L
        coEvery { alertasApi.crearAccion(any()) } returns AccionCorrectivaDto(
            id = 77L,
            alertaId = 42L,
            codigoPunto = "MEL-01",
            descripcion = "Se calibró la bomba dosificadora en terreno.",
            responsable = supervisor.nombre,
            fechaHoraMillis = 2000L
        )

        assertNull(repo.registrarAccionCorrectiva(1L, "Se calibró la bomba dosificadora en terreno."))
        coVerify { alertasApi.actualizarAlerta(eq(42L), any()) }
        coVerify {
            alertasApi.crearAccion(match { it.id == null && it.alertaId == 42L && it.estadoResolucion == "REGISTRADA" })
        }
        coVerify { accionDao.actualizarRemoteId(5L, 77L) }

        val accionConRemoteId = AccionCorrectiva(
            id = 5L,
            alertaId = 1L,
            puntoMedicionId = 100L,
            nivelCloroId = 510L,
            descripcion = "Se calibró la bomba dosificadora en terreno.",
            responsable = supervisor.nombre,
            fechaHoraMillis = 2000L,
            remoteId = 77L
        )
        coEvery { accionDao.obtenerPorId(5L) } returns accionConRemoteId
        assertNull(repo.actualizarAccionCorrectiva(5L, "Se calibró y verificó la bomba dosificadora."))
        coVerify { alertasApi.actualizarAccion(eq(77L), match { it.id == 77L && it.alertaId == 42L }) }

        assertNull(repo.eliminarAccionCorrectiva(5L))
        coVerify { alertasApi.eliminarAccion(77L) }

        coEvery { accionDao.obtenerFechaUltimaAccion(1L) } returns 2000L
        coEvery { nivelDao.obtenerUltima(100L) } returns NivelCloro(
            id = 511L,
            puntoMedicionId = 100L,
            valorPpm = 4.0,
            fechaHoraMillis = 3000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = supervisor.nombre
        )
        assertNull(repo.cerrarAlerta(1L))
        coVerify { alertasApi.cerrarAlerta(eq(42L), any()) }

        // 3) Sincronización envía puntos pendientes antes de mediciones, guarda remoteId de medición y descarga acciones
        val puntoOffline = puntoMel01.copy(id = 200L, codigo = "MEL-09", sincronizado = false)
        val medicionPendiente = NivelCloro(
            id = 610L,
            puntoMedicionId = 200L,
            valorPpm = 3.8,
            fechaHoraMillis = 4000L,
            estado = EstadoCloro.NORMAL,
            registradoPor = supervisor.nombre,
            sincronizado = false
        )
        coEvery { puntoDao.obtenerPendientes() } returns listOf(puntoOffline)
        coEvery { puntoDao.obtenerPorId(200L) } returns puntoOffline
        coEvery { nivelDao.obtenerPendientes() } returns listOf(medicionPendiente)
        coEvery { api.enviarMedicion(any()) } returns MedicionDto("MEL-09", 3.8, 4000L, id = 99L)
        coEvery { api.obtenerPuntos() } returns emptyList()
        coEvery { api.obtenerUltimasMediciones() } returns emptyList()
        coEvery { alertasApi.obtenerAlertas() } returns emptyList()
        coEvery { alertaDao.obtenerPorRemoteId(42L) } returns alertaConRemoteId
        coEvery { alertasApi.obtenerAcciones() } returns listOf(
            AccionCorrectivaDto(
                id = 88L,
                alertaId = 42L,
                codigoPunto = "MEL-01",
                descripcion = "Acción remota aplicada",
                responsable = "Operario 1",
                fechaHoraMillis = 5000L,
                estadoResolucion = "APLICADA"
            )
        )

        val syncRes = repo.sincronizar()
        assertEquals(ResultadoSync.Exito(nuevas = 0, enviadas = 1), syncRes)
        coVerify { api.crearPunto(match { it.codigo == "MEL-09" }) }
        coVerify { puntoDao.marcarSincronizado(200L) }
        coVerify { nivelDao.actualizarRemoteId(610L, 99L) }
        coVerify {
            accionDao.insertar(match { it.remoteId == 88L && it.alertaId == 1L && it.estadoResolucion == EstadoResolucion.REGISTRADA })
        }

        // 4) Error en ms-alertas durante sincronizar() se reporta como ResultadoSync.Error
        coEvery { puntoDao.obtenerPendientes() } returns emptyList()
        coEvery { nivelDao.obtenerPendientes() } returns emptyList()
        coEvery { alertasApi.obtenerAlertas() } throws IOException("ms-alertas no disponible")
        val syncErr = repo.sincronizar()
        assertTrue(syncErr is ResultadoSync.Error)
    }
}
