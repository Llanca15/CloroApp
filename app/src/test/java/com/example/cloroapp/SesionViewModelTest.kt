package com.example.cloroapp

import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.ContenedorApp
import com.example.cloroapp.data.Granja
import com.example.cloroapp.data.PreferenciasRepository
import com.example.cloroapp.data.ResultadoSync
import com.example.cloroapp.data.Usuario
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.Rol
import com.example.cloroapp.ui.viewmodel.SesionViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SesionViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var contenedor: ContenedorApp
    private lateinit var repo: CloroRepository
    private lateinit var prefs: PreferenciasRepository
    private val usuarioFlow = MutableStateFlow<Usuario?>(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        contenedor = mockk(relaxed = true)
        repo = mockk(relaxed = true)
        prefs = mockk(relaxed = true)

        every { contenedor.repositorio } returns repo
        every { contenedor.preferencias } returns prefs
        every { repo.usuarioActual } returns usuarioFlow
        every { repo.pendientesSincronizacion } returns flowOf(1)
        every { repo.alertasPendientes } returns flowOf(2)
        every { prefs.rangos } returns flowOf(RangosCloro())
        every { prefs.notificacionesActivas } returns flowOf(true)
        every { prefs.simularSinConexion } returns flowOf(false)
        every { prefs.ultimaSincronizacion } returns flowOf(1000L)
        coEvery { repo.sincronizar() } returns ResultadoSync.Exito(2, 1)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun validacionFormularioLogin_iniciarYCerrarSesion() = runTest {
        val vm = SesionViewModel(contenedor)

        vm.actualizarCorreo("correo_invalido")
        assertNotNull(vm.sesion.value.errorCorreo)

        vm.actualizarContrasena("123")
        assertNotNull(vm.sesion.value.errorContrasena)

        // Intento con campos inválidos
        vm.iniciarSesion("malo", "12")
        assertNotNull(vm.sesion.value.error)

        // Credenciales demo válidas pero usuario no existe
        vm.completarCredencialesDemo("operario1@cloroapp.cl")
        assertEquals("operario1@cloroapp.cl", vm.sesion.value.correo)
        coEvery { repo.iniciarSesion("operario1@cloroapp.cl", "cloro123") } returns null
        vm.iniciarSesion()
        assertNotNull(vm.sesion.value.error)

        // Login exitoso
        val usuario = Usuario(1L, "Luis", "operario1@cloroapp.cl", "hash", Rol.OPERARIO)
        coEvery { repo.iniciarSesion("operario1@cloroapp.cl", "cloro123") } coAnswers {
            usuarioFlow.value = usuario
            usuario
        }
        vm.iniciarSesion()
        assertEquals(usuario, vm.sesion.value.usuario)
        assertNull(vm.sesion.value.error)

        // Cerrar sesión
        coEvery { repo.cerrarSesion() } coAnswers { usuarioFlow.value = null }
        vm.cerrarSesion()
        assertNull(vm.sesion.value.usuario)
    }

    @Test
    fun sincronizacionYConfiguracionRangos() = runTest {
        val vm = SesionViewModel(contenedor)

        coEvery { repo.sincronizar() } returns ResultadoSync.SinConexion
        vm.sincronizarAhora()
        assertTrue(vm.estadoSync.value.mensaje?.contains("Sin conexión") == true)

        coEvery { repo.sincronizar() } returns ResultadoSync.Error("Timeout")
        vm.sincronizarAhora()
        assertTrue(vm.estadoSync.value.mensaje?.contains("Timeout") == true)

        vm.cambiarNotificaciones(false)
        coVerify { prefs.guardarNotificaciones(false) }

        vm.cambiarSimularSinConexion(true)
        coVerify { prefs.guardarSimularSinConexion(true) }

        assertFalse(vm.guardarRangos(RangosCloro(criticoMin = 5.0, normalMin = 3.0)))
        assertTrue(vm.guardarRangos(RangosCloro(1.5, 2.5, 4.5, 5.5)))
        coVerify { prefs.guardarRangos(RangosCloro(1.5, 2.5, 4.5, 5.5)) }

        vm.restablecerRangos()
        coVerify { prefs.restablecerRangos() }

        coEvery { repo.granjasDelUsuario() } returns listOf(Granja(1L, "Granja Melipilla", "RM"))
        assertEquals(1, vm.obtenerGranjas().size)
    }
}
