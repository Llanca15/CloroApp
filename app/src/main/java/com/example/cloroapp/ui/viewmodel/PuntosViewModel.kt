package com.example.cloroapp.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cloroapp.data.CloroRepository
import com.example.cloroapp.data.Granja
import com.example.cloroapp.data.NivelCloro
import com.example.cloroapp.data.PreferenciasRepository
import com.example.cloroapp.data.PuntoResumen
import com.example.cloroapp.data.external.ClimaRepository
import com.example.cloroapp.data.external.EstadoClima
import com.example.cloroapp.domain.Periodo
import com.example.cloroapp.domain.RangosCloro
import com.example.cloroapp.domain.TipoPunto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lista de granjas y puntos con su estado actual, clima externo por granja (Open-Meteo) y creación de nuevos puntos (POST). */
class PuntosViewModel(
    private val repo: CloroRepository,
    private val climaRepo: ClimaRepository = ClimaRepository()
) : ViewModel() {
    val puntos: StateFlow<List<PuntoResumen>> =
        repo.puntos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _granjas = MutableStateFlow<List<Granja>>(emptyList())
    val granjas: StateFlow<List<Granja>> = _granjas.asStateFlow()

    private val _mensaje = MutableStateFlow<String?>(null)
    val mensaje: StateFlow<String?> = _mensaje.asStateFlow()

    private val _estadoClima = MutableStateFlow<EstadoClima>(EstadoClima.Cargando)
    val estadoClima: StateFlow<EstadoClima> = _estadoClima.asStateFlow()

    init {
        actualizarClima()
    }

    fun actualizarClima() {
        viewModelScope.launch {
            _estadoClima.value = EstadoClima.Cargando
            _estadoClima.value = climaRepo.obtenerClimaGranjas()
        }
    }

    fun cargarGranjas() {
        viewModelScope.launch {
            _granjas.value = repo.granjasDelUsuario()
        }
    }

    fun consumirMensaje() {
        _mensaje.value = null
    }

    fun crearPunto(
        granjaId: Long,
        codigo: String,
        galpon: String,
        ubicacion: String,
        tipo: TipoPunto,
        onExito: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val error = repo.crearPunto(granjaId, codigo, galpon, ubicacion, tipo)
            if (error == null) {
                _mensaje.value = "Punto ${codigo.trim().uppercase()} creado correctamente."
                onExito()
            } else {
                _mensaje.value = error
            }
        }
    }
}

/** Detalle de un punto: estado actual, edición (PUT), eliminación (DELETE) e historial por período. */
@OptIn(ExperimentalCoroutinesApi::class)
class PuntoDetalleViewModel(private val repo: CloroRepository, prefs: PreferenciasRepository) : ViewModel() {

    private val puntoId = MutableStateFlow(-1L)
    private val _periodo = MutableStateFlow(Periodo.H24)
    val periodo: StateFlow<Periodo> = _periodo.asStateFlow()

    private val _mensaje = MutableStateFlow<String?>(null)
    val mensaje: StateFlow<String?> = _mensaje.asStateFlow()

    fun seleccionarPunto(id: Long) {
        puntoId.value = id
    }

    fun cambiarPeriodo(nuevo: Periodo) {
        _periodo.value = nuevo
    }

    fun consumirMensaje() {
        _mensaje.value = null
    }

    fun actualizarPunto(
        galpon: String,
        ubicacion: String,
        tipo: TipoPunto,
        onExito: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val error = repo.actualizarPunto(puntoId.value, galpon, ubicacion, tipo)
            if (error == null) {
                _mensaje.value = "Punto de medición actualizado correctamente."
                onExito()
            } else {
                _mensaje.value = error
            }
        }
    }

    fun eliminarPunto(onEliminado: () -> Unit = {}) {
        viewModelScope.launch {
            val error = repo.eliminarPunto(puntoId.value)
            if (error == null) {
                onEliminado()
            } else {
                _mensaje.value = error
            }
        }
    }

    val punto: StateFlow<PuntoResumen?> = puntoId
        .flatMapLatest { repo.observarPunto(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val historial: StateFlow<List<NivelCloro>> = combine(puntoId, _periodo) { id, periodo -> id to periodo }
        .flatMapLatest { (id, periodo) -> repo.observarHistorial(id, periodo.desdeMillis()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val rangos: StateFlow<RangosCloro> =
        prefs.rangos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RangosCloro())
}
