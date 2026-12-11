package com.example.cloroapp.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cloroapp.data.Granja
import com.example.cloroapp.data.Usuario
import com.example.cloroapp.data.external.ClimaGranja
import com.example.cloroapp.data.external.EstadoClima
import com.example.cloroapp.domain.EstadoCloro
import com.example.cloroapp.domain.Formato
import com.example.cloroapp.domain.TipoPunto
import com.example.cloroapp.domain.ValidadorFormularios
import com.example.cloroapp.ui.AppViewModelProvider
import com.example.cloroapp.ui.componentes.SelectorDesplegable
import com.example.cloroapp.ui.componentes.TarjetaDato
import com.example.cloroapp.ui.componentes.TarjetaPunto
import com.example.cloroapp.ui.componentes.paleta
import com.example.cloroapp.ui.viewmodel.PuntosViewModel
import com.example.cloroapp.ui.viewmodel.SesionViewModel

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext

@Composable
fun PuntosScreen(
    usuario: Usuario,
    sesionVm: SesionViewModel,
    onAbrirPunto: (Long) -> Unit,
    vm: PuntosViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val puntos by vm.puntos.collectAsStateWithLifecycle()
    val granjas by vm.granjas.collectAsStateWithLifecycle()
    val mensaje by vm.mensaje.collectAsStateWithLifecycle()
    val estadoClima by vm.estadoClima.collectAsStateWithLifecycle()
    val estadoSync by sesionVm.estadoSync.collectAsStateWithLifecycle()
    val ultimaSync by sesionVm.ultimaSincronizacion.collectAsStateWithLifecycle()
    val agrupados = remember(puntos) { puntos.groupBy { it.granjaNombre } }

    var mostrarDialogoNuevo by remember { mutableStateOf(false) }

    LaunchedEffect(usuario.id) {
        vm.cargarGranjas()
    }

    val contexto = LocalContext.current
    LaunchedEffect(mensaje) {
        mensaje?.let {
            Toast.makeText(contexto, it, Toast.LENGTH_LONG).show()
            vm.consumirMensaje()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hola, ${usuario.nombre}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${usuario.rol.etiqueta} · Estado del cloro libre por punto de medición",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (usuario.rol.puedeGestionarPuntos) {
                        OutlinedButton(onClick = { mostrarDialogoNuevo = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" Nuevo punto")
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (estado in EstadoCloro.entries) {
                        TarjetaDato(
                            titulo = estado.etiqueta,
                            valor = puntos.count { it.estado == estado }.toString(),
                            color = estado.paleta().texto,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (ultimaSync > 0L) "Última actualización: ${Formato.fechaHora(ultimaSync)}"
                        else "Aún sin sincronizar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = sesionVm::sincronizarAhora, enabled = !estadoSync.sincronizando) {
                        if (estadoSync.sincronizando) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Text("  Actualizar")
                    }
                }
                if (estadoSync.mensaje != null) {
                    Text(
                        text = estadoSync.mensaje ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (mensaje != null) {
                    Text(
                        text = mensaje ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            when (val climaActual = estadoClima) {
                is EstadoClima.Cargando -> {
                    item(key = "clima-cargando") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Consultando clima de las granjas en Open-Meteo…",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                is EstadoClima.Error -> {
                    item(key = "clima-error") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Clima externo no disponible (Open-Meteo)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = climaActual.mensaje,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                TextButton(onClick = vm::actualizarClima) {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = "Reintentar clima",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(" Reintentar")
                                }
                            }
                        }
                    }
                }

                is EstadoClima.Exito -> Unit
            }

            agrupados.forEach { (granja, lista) ->
                item(key = "granja-$granja") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = granja,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val climaGranja = (estadoClima as? EstadoClima.Exito)?.porGranja?.get(granja)
                        if (climaGranja != null) {
                            TarjetaClimaGranja(
                                clima = climaGranja,
                                onReintentar = vm::actualizarClima
                            )
                        }
                    }
                }
                items(lista, key = { it.puntoId }) { punto ->
                    TarjetaPunto(punto = punto, onClick = { onAbrirPunto(punto.puntoId) })
                }
            }

            if (puntos.isEmpty()) {
                item {
                    Text(
                        text = "No hay puntos de medición disponibles para tu perfil.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        if (usuario.rol.puedeGestionarPuntos) {
            ExtendedFloatingActionButton(
                onClick = { mostrarDialogoNuevo = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = "Nuevo punto") },
                text = { Text("Nuevo punto") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )
        }
    }

    if (mostrarDialogoNuevo) {
        DialogoNuevoPunto(
            granjas = granjas,
            onGuardar = { granjaId, codigo, galpon, ubicacion, tipo ->
                vm.crearPunto(
                    granjaId = granjaId,
                    codigo = codigo,
                    galpon = galpon,
                    ubicacion = ubicacion,
                    tipo = tipo,
                    onExito = { mostrarDialogoNuevo = false }
                )
            },
            onCerrar = { mostrarDialogoNuevo = false }
        )
    }
}

/** Tarjeta de clima en tiempo real por granja (Open-Meteo API externa, desacoplada de Room y Spring Boot). */
@Composable
private fun TarjetaClimaGranja(
    clima: ClimaGranja,
    onReintentar: () -> Unit
) {
    val fondo = if (clima.alertaEvaporacion) {
        EstadoCloro.ADVERTENCIA.paleta().fondo
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    }
    val colorTexto = if (clima.alertaEvaporacion) {
        EstadoCloro.ADVERTENCIA.paleta().texto
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = fondo)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Clima actual · ${clima.descripcionClima}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorTexto
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${Formato.decimal(clima.temperaturaC)} °C · Humedad ${clima.humedadRelativa}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorTexto
                    )
                    TextButton(onClick = onReintentar) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Actualizar clima",
                            modifier = Modifier.size(16.dp),
                            tint = colorTexto
                        )
                    }
                }
            }
            Text(
                text = clima.notaOperativa,
                style = MaterialTheme.typography.bodySmall,
                color = colorTexto
            )
        }
    }
}

@Composable
private fun DialogoNuevoPunto(
    granjas: List<Granja>,
    onGuardar: (granjaId: Long, codigo: String, galpon: String, ubicacion: String, tipo: TipoPunto) -> Unit,
    onCerrar: () -> Unit
) {
    var granjaSeleccionada by remember(granjas) { mutableStateOf(granjas.firstOrNull()) }
    var codigo by remember { mutableStateOf("") }
    var galpon by remember { mutableStateOf("") }
    var ubicacion by remember { mutableStateOf("") }
    var tipo by remember { mutableStateOf(TipoPunto.BEBEDERO) }

    val errorCodigo = remember(codigo) {
        if (codigo.isEmpty()) null else ValidadorFormularios.validarCodigoPunto(codigo)
    }
    val errorGalpon = remember(galpon) {
        if (galpon.isEmpty()) null else ValidadorFormularios.validarGalpon(galpon)
    }
    val errorUbicacion = remember(ubicacion) {
        if (ubicacion.isEmpty()) null else ValidadorFormularios.validarUbicacionPunto(ubicacion)
    }
    val formularioValido = remember(granjaSeleccionada, codigo, galpon, ubicacion) {
        granjaSeleccionada != null && ValidadorFormularios.validarPunto(codigo, galpon, ubicacion) == null
    }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Nuevo punto de medición") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorDesplegable(
                    etiqueta = "Selecciona la granja",
                    seleccionado = granjaSeleccionada,
                    opciones = granjas,
                    textoDe = { it.nombre },
                    onSeleccion = { granjaSeleccionada = it }
                )
                OutlinedTextField(
                    value = codigo,
                    onValueChange = { codigo = it.take(ValidadorFormularios.MAX_CARACTERES_CODIGO_PUNTO) },
                    label = { Text("Código del punto") },
                    placeholder = { Text("Ej. MEL-05") },
                    isError = errorCodigo != null,
                    supportingText = {
                        Text(
                            text = errorCodigo ?: "Identificador único (ej. MEL-05, POM-05)",
                            color = if (errorCodigo != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (errorCodigo != null) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = galpon,
                    onValueChange = { galpon = it.take(ValidadorFormularios.MAX_CARACTERES_GALPON) },
                    label = { Text("Galpón") },
                    placeholder = { Text("Ej. Galpón 5") },
                    isError = errorGalpon != null,
                    supportingText = errorGalpon?.let { msg ->
                        { Text(msg, color = MaterialTheme.colorScheme.error) }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ubicacion,
                    onValueChange = { ubicacion = it.take(ValidadorFormularios.MAX_CARACTERES_UBICACION) },
                    label = { Text("Ubicación física") },
                    placeholder = { Text("Ej. Extremo de línea de bebederos") },
                    isError = errorUbicacion != null,
                    supportingText = errorUbicacion?.let { msg ->
                        { Text(msg, color = MaterialTheme.colorScheme.error) }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SelectorDesplegable(
                    etiqueta = "Tipo de punto",
                    seleccionado = tipo,
                    opciones = TipoPunto.entries,
                    textoDe = { it.etiqueta },
                    onSeleccion = { tipo = it }
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = formularioValido,
                onClick = {
                    val g = granjaSeleccionada ?: return@TextButton
                    onGuardar(g.id, codigo, galpon, ubicacion, tipo)
                }
            ) {
                Text("Crear punto")
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) {
                Text("Cancelar")
            }
        }
    )
}
