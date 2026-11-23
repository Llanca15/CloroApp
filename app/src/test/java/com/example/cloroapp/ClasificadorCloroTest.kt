package com.example.cloroapp

import com.example.cloroapp.domain.ClasificadorCloro
import com.example.cloroapp.domain.EstadoAlerta
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.EstadoResolucion
import com.example.cloroapp.domain.Formato
import com.example.cloroapp.domain.OrigenMedicion
import com.example.cloroapp.domain.Periodo
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.Rol
import com.example.cloroapp.domain.Seguridad
import com.example.cloroapp.domain.TipoDesviacion
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.domain.ValidadorFormularios
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifica los rangos propuestos en la respuesta 1 del docente (normal 3–5 ppm, etc.). */
class ClasificadorCloroTest {

    private fun estado(ppm: Double) = ClasificadorCloro.clasificar(ppm).estado

    @Test
    fun normal_entre3y5ppm_incluyendoLosExtremos() {
        listOf(3.0, 3.5, 4.0, 5.0).forEach { assertEquals(EstadoCloro.NORMAL, estado(it)) }
        assertNull(ClasificadorCloro.clasificar(4.0).desviacion)
    }

    @Test
    fun advertencia_entre2yMenosDe3ppm() {
        listOf(2.0, 2.5, 2.99).forEach {
            val r = ClasificadorCloro.clasificar(it)
            assertEquals(EstadoCloro.ADVERTENCIA, r.estado)
            assertEquals(TipoDesviacion.INSUFICIENTE, r.desviacion)
        }
    }

    @Test
    fun advertencia_sobre5yHasta6ppm() {
        listOf(5.01, 5.5, 6.0).forEach {
            val r = ClasificadorCloro.clasificar(it)
            assertEquals(EstadoCloro.ADVERTENCIA, r.estado)
            assertEquals(TipoDesviacion.EXCESIVO, r.desviacion)
        }
    }

    @Test
    fun critico_bajo2ppm_o_sobre6ppm() {
        listOf(0.0, 1.0, 1.99).forEach {
            val r = ClasificadorCloro.clasificar(it)
            assertEquals(EstadoCloro.CRITICO, r.estado)
            assertEquals(TipoDesviacion.INSUFICIENTE, r.desviacion)
        }
        listOf(6.01, 7.0, 10.0).forEach {
            val r = ClasificadorCloro.clasificar(it)
            assertEquals(EstadoCloro.CRITICO, r.estado)
            assertEquals(TipoDesviacion.EXCESIVO, r.desviacion)
        }
    }

    @Test
    fun losRangosAnterioresYaNoSeConsideranNormales() {
        // Antes 1,5 ppm era "normal"; con los rangos del docente es crítico.
        assertEquals(EstadoCloro.CRITICO, estado(1.5))
    }

    @Test
    fun clasificaCadaCentesimaSinHuecos() {
        var centesimas = 0
        while (centesimas <= 1000) {
            ClasificadorCloro.clasificar(centesimas / 100.0)
            centesimas++
        }
    }

    @Test
    fun redondeaADosDecimales() {
        assertEquals(2.99, ClasificadorCloro.redondear(2.994), 0.0)
        assertEquals(EstadoCloro.NORMAL, estado(5.004))
    }

    @Test
    fun rangosPersonalizadosSeRespetan() {
        val rangos = RangosCloro(criticoMin = 1.0, normalMin = 2.0, normalMax = 3.0, criticoMax = 4.0)
        assertEquals(EstadoCloro.NORMAL, ClasificadorCloro.clasificar(2.5, rangos).estado)
        assertEquals(EstadoCloro.CRITICO, ClasificadorCloro.clasificar(4.5, rangos).estado)
    }

    @Test
    fun validaQueLosRangosVayanDeMenorAMayor() {
        assertTrue(RangosCloro().esValido())
        assertFalse(RangosCloro(criticoMin = 3.0, normalMin = 2.0).esValido())
    }

    @Test
    fun formatoChilenoConDosDecimales() {
        assertEquals("3,50 ppm", Formato.ppm(3.5))
        assertEquals(3.5, Formato.parsear("3,5")!!, 0.0)
        assertNull(Formato.parsear("abc"))
    }

    @Test
    fun validadorFormularios_validaCamposDeManeraDesacoplada() {
        assertNull(ValidadorFormularios.validarCorreo("operario1@cloroapp.cl"))
        assertNotNull(ValidadorFormularios.validarCorreo("correo_sin_arroba"))

        assertNull(ValidadorFormularios.validarContrasena("cloro123"))
        assertNotNull(ValidadorFormularios.validarContrasena("123"))

        assertNull(ValidadorFormularios.validarValorPpm("3,80"))
        assertNotNull(ValidadorFormularios.validarValorPpm("15,00"))

        assertNull(ValidadorFormularios.validarAccionCorrectiva("Se ajustó la bomba dosificadora principal."))
        assertNotNull(ValidadorFormularios.validarAccionCorrectiva("ok"))

        assertTrue(ValidadorFormularios.validarRangos("2,00", "3,00", "5,00", "6,00").esValido)
        assertFalse(ValidadorFormularios.validarRangos("4,00", "3,00", "5,00", "6,00").esValido)
        assertFalse(ValidadorFormularios.validarRangos("", "abc", "0,00", "12,00").esValido)
        assertFalse(ValidadorFormularios.validarRangos("1,00", "3,00", "2,00", "1,50").esValido)

        assertNull(ValidadorFormularios.validarCodigoPunto("MEL-05"))
        assertNotNull(ValidadorFormularios.validarCodigoPunto(""))
        assertNotNull(ValidadorFormularios.validarCodigoPunto("A"))
        assertNotNull(ValidadorFormularios.validarCodigoPunto("A".repeat(40)))
        assertNotNull(ValidadorFormularios.validarCodigoPunto("MEL 05!"))

        assertNull(ValidadorFormularios.validarGalpon("Galpón 5"))
        assertNotNull(ValidadorFormularios.validarGalpon(""))
        assertNotNull(ValidadorFormularios.validarGalpon("1"))
        assertNotNull(ValidadorFormularios.validarGalpon("G".repeat(90)))

        assertNull(ValidadorFormularios.validarUbicacionPunto("Salida de tanque"))
        assertNotNull(ValidadorFormularios.validarUbicacionPunto(""))
        assertNotNull(ValidadorFormularios.validarUbicacionPunto("AB"))
        assertNotNull(ValidadorFormularios.validarUbicacionPunto("U".repeat(170)))

        assertNull(ValidadorFormularios.validarPunto("MEL-05", "Galpón 5", "Salida de tanque"))
        assertNotNull(ValidadorFormularios.validarPunto("", "Galpón 5", "Salida de tanque"))
        assertNull(ValidadorFormularios.validarEdicionPunto("Galpón 5", "Salida de tanque"))
        assertNotNull(ValidadorFormularios.validarEdicionPunto("", "Salida de tanque"))
    }

    @Test
    fun mensajesYFormatosYModelosDelDominio() {
        val rangos = RangosCloro()
        assertTrue(ClasificadorCloro.mensaje(ClasificadorCloro.clasificar(4.0, rangos), rangos).contains("Nivel adecuado"))
        assertTrue(ClasificadorCloro.mensaje(ClasificadorCloro.clasificar(2.5, rangos), rangos).contains("bajo el rango"))
        assertTrue(ClasificadorCloro.mensaje(ClasificadorCloro.clasificar(5.5, rangos), rangos).contains("sobre el rango"))
        assertTrue(ClasificadorCloro.mensaje(ClasificadorCloro.clasificar(1.2, rangos), rangos).contains("insuficiente"))
        assertTrue(ClasificadorCloro.mensaje(ClasificadorCloro.clasificar(7.0, rangos), rangos).contains("excesivo"))

        val base = 1_700_000_000_000L
        assertTrue(Formato.fechaHora(base).isNotBlank())
        assertTrue(Formato.hora(base).isNotBlank())
        assertEquals("hace instantes", Formato.antiguedad(base, base + 10_000L))
        assertEquals("hace 15 min", Formato.antiguedad(base, base + 15 * 60_000L))
        assertTrue(Formato.antiguedad(base, base + 120 * 60_000L).contains("h"))
        assertTrue(Formato.antiguedad(base, base + 3_000 * 60_000L).contains("d"))

        assertEquals(64, Seguridad.hash("Operario1@cloroapp.cl", "cloro123").length)

        assertTrue(Rol.OPERARIO.puedeRegistrarMediciones)
        assertFalse(Rol.OPERARIO.puedeCerrarAlertas)
        assertFalse(Rol.OPERARIO.puedeConfigurarRangos)
        assertFalse(Rol.OPERARIO.puedeGestionarPuntos)
        assertTrue(Rol.SUPERVISOR.puedeCerrarAlertas)
        assertTrue(Rol.SUPERVISOR.puedeGestionarPuntos)
        assertFalse(Rol.JEFATURA.puedeRegistrarMediciones)
        assertTrue(Rol.JEFATURA.puedeConfigurarRangos)
        assertTrue(Rol.JEFATURA.puedeGestionarPuntos)

        assertTrue(Periodo.H24.desdeMillis(base) < base)
        assertEquals(3, EstadoAlerta.entries.size)
        assertEquals(2, EstadoResolucion.entries.size)
        assertEquals(2, OrigenMedicion.entries.size)
        assertEquals(3, TipoPunto.entries.size)
    }
}
