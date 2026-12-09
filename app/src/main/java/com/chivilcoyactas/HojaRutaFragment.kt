package com.chivilcoyactas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.core.widget.doOnTextChanged
import com.chivilcoyactas.databinding.FragmentHojaRutaBinding
import com.chivilcoyactas.net.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HojaRutaFragment : Fragment() {

    private var _binding: FragmentHojaRutaBinding? = null
    private val binding get() = _binding!!

    private val actaViewModel: ActaViewModel by activityViewModels()
    private lateinit var adapter: HojaRutaAdapter

    private var connectivityManager: ConnectivityManager? = null
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            actualizarIconoConexion(true)
        }
        override fun onLost(network: android.net.Network) {
            actualizarIconoConexion(false)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHojaRutaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (activity as? MainActivity)?.actualizarProgreso(0)

        // 🚀 Ajustar título según el tipo de formulario
        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO) {
            binding.tvTituloHoja.text = "Secuestros Pendientes"
        } else {
            binding.tvTituloHoja.text = "HOJA DE RUTA"
        }

        adapter = HojaRutaAdapter(
            items = emptyList(),
            onItemClick = { item -> descargarActaYContinuar(item) }
        )
        binding.rvHojaRuta.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHojaRuta.adapter = adapter

        // 🚀 Configurar el Filtro de Búsqueda
        binding.etBuscar.doOnTextChanged { text, _, _, _ ->
            adapter.filtrar(text.toString())
        }

        binding.btnActualizar.setOnClickListener { 
            binding.etBuscar.text?.clear()
            actualizarLista()
        }

        binding.btnVolver.setOnClickListener { 
            findNavController().navigate(R.id.seleccionReparticionFragment)
        }

        binding.fabNuevaActa.setOnClickListener {
            actaViewModel.resetearActa()
            findNavController().navigate(R.id.action_hojaRuta_to_step1_ubicacion)
        }

        lifecycleScope.launch {
            actualizarLista()
        }
    }

    private fun actualizarLista() {
        val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
        val idInspector = prefs.getInt("INSPECTOR_ID", -1)
        val idReparticion = prefs.getInt("REPARTICION_ID", -1)

        if (idInspector == -1) {
            Toast.makeText(context, "Sesión no válida", Toast.LENGTH_SHORT).show()
            return
        }

        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    val tipo = if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) "INSPECCION" else "TRANSITO"
                    RetrofitClient.apiService.obtenerActasPendientes(idInspector, idReparticion, tipo)
                }
                if (response.isSuccessful) {
                    val borradores = response.body() ?: emptyList()
                    actaViewModel.procesarYGuardarBorradores(borradores)

                    val items = borradores.map { borrador ->
                        ItemHojaRuta(
                            id = borrador.idServer.toLong(),
                            nroActa = borrador.nroActa,
                            calle = borrador.nombreCalle,
                            altura = borrador.alturaCalle,
                            motivo = borrador.detalleFalta,
                            infractorNombre = borrador.vinculados.firstOrNull()?.nombre,
                            dominio = borrador.vehiculo?.firstOrNull()?.dominio,
                            fecha = borrador.fecha,
                            estadoTexto = borrador.estado ?: "BORRADOR",
                            origen = TipoOrigenItem.REMOTO_BORRADOR,
                            borrador = borrador
                        )
                    }
                    adapter.updateData(items)
                    binding.tvEmptyState.isVisible = items.isEmpty()
                } else {
                    Toast.makeText(context, "Error al obtener pendientes", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("HojaRuta", "Error: ${e.message}")
                if (isAdded) {
                    Toast.makeText(context, "Error de conexión", Toast.LENGTH_SHORT).show()
                }
            } finally {
                _binding?.progressBar?.visibility = View.GONE
            }
        }
    }

    private fun descargarActaYContinuar(item: ItemHojaRuta) {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
                val idInspector = prefs.getInt("INSPECTOR_ID", -1)

                val lockResponse = withContext(Dispatchers.IO) {
                    RetrofitClient.apiService.bloquearActa(item.id, idInspector)
                }

                if (!lockResponse.isSuccessful || lockResponse.body()?.success == false) {
                    binding.progressBar.visibility = View.GONE
                    val msj = lockResponse.body()?.message ?: "El acta está siendo editada por otro inspector."
                    Toast.makeText(context, msj, Toast.LENGTH_LONG).show()
                    return@launch
                }

                val success = actaViewModel.sincronizarActaRemota(item.id)
                if (success) {
                    val db = AppDatabase.getDatabase(requireContext())
                    val actaCompleta = withContext(Dispatchers.IO) {
                        val idLocal = db.actaDao().buscarIdLocalPorServer(item.id)
                        if (idLocal != null) db.actaDao().obtenerActaPorId(idLocal) else null
                    }

                    if (actaCompleta != null) {
                        val acta = actaCompleta.acta
                        actaViewModel.idActaLocal = acta.idLocal
                        actaViewModel.currentActaId = acta.idLocal
                        actaViewModel.esNuevaActa = false

                        actaViewModel.tipoFormulario = if (actaCompleta.vehiculo != null || actaCompleta.medidasPreventivas?.esSecuestroDerivado == true) {
                            TipoFormulario.TRANSITO
                        } else {
                            TipoFormulario.INSPECCION
                        }

                        // Población de datos básicos
                        actaViewModel.serie = acta.serie
                        actaViewModel.puntoEmisionId = acta.puntoEmisionId
                        actaViewModel.anio = acta.anio
                        actaViewModel.secuenciaActual = acta.secuencia
                        actaViewModel.fecha = acta.fecha
                        actaViewModel.hora = acta.hora
                        actaViewModel.calle = acta.nombreCalle
                        actaViewModel.altura = acta.alturaCalle
                        actaViewModel.latitud = acta.latitud
                        actaViewModel.longitud = acta.longitud
                        actaViewModel.firmaInspectorPath = acta.firmaInspectorPath
                        actaViewModel.firmaInspectorUrlRemota = acta.firmaInspectorUrlRemota
                        actaViewModel.idServer = acta.idServer
                        actaViewModel.nroActa = acta.nroActa
                        actaViewModel.observaciones = acta.observaciones ?: ""
                        actaViewModel.procTipoInmueble = acta.procTipoInmueble ?: ""

                        // Reset campos infractor
                        actaViewModel.ApellidoNombreInfractor = ""
                        actaViewModel.dniInfractor = ""
                        actaViewModel.datosPersonasVinculadas.clear()

                        // Infractores y Vinculados
                        val rolesSeleccionados = mutableListOf<String>()
                        actaCompleta.infractores.forEach { inf ->
                            actaViewModel.niegaDatos = inf.niegaDatos
                            if (inf.niegaDatos == 0) {
                                val p = PersonaVinculada(
                                    nombre = inf.nombreCompleto,
                                    dni = inf.dni,
                                    tieneLicencia = inf.tieneLicencia == 1,
                                    nroLicencia = inf.nroLicencia ?: "",
                                    calle = inf.calle,
                                    altura = inf.altura,
                                    provincia = inf.provincia,
                                    localidad = inf.localidad,
                                    cp = inf.cp,
                                    pais = inf.pais ?: "ARGENTINA",
                                    tipoVinculo = inf.vinculoLugar,
                                    firmaPath = inf.firmaPath,
                                    firmaUrlRemota = inf.firmaUrlRemota
                                )
                                val rol = inf.vinculoLugar ?: "Infractor"
                                if (actaViewModel.ApellidoNombreInfractor.isEmpty() || rol.contains("Conductor", true) || rol.contains("Infractor", true)) {
                                    actaViewModel.ApellidoNombreInfractor = inf.nombreCompleto
                                    actaViewModel.dniInfractor = inf.dni
                                    actaViewModel.calleInfractor = inf.calle
                                    actaViewModel.alturaInfractor = inf.altura
                                    actaViewModel.provinciaInfractor = inf.provincia
                                    actaViewModel.localidadInfractor = inf.localidad
                                    actaViewModel.cpInfractor = inf.cp
                                    actaViewModel.nroLicencia = inf.nroLicencia ?: ""
                                    actaViewModel.firmaInfractorPath = inf.firmaPath
                                    actaViewModel.firmaInfractorUrlRemota = inf.firmaUrlRemota
                                }
                                actaViewModel.datosPersonasVinculadas[rol] = p
                                rolesSeleccionados.add(rol)
                            }
                        }
                        actaViewModel.vinculoLugar = rolesSeleccionados.joinToString(", ")

                        // Lógica por tipo de formulario
                        if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
                            actaCompleta.procedimiento?.let {
                                actaViewModel.procMotivo = it.tipoInspeccion
                                actaViewModel.procAccion = it.seProcedeA
                                actaViewModel.procRefActa = it.nroReferenciaActa ?: ""
                            }

                            // 🚀 IMPORTANTE: Sincronizar categorías para que ProcedimientoFragment las vea
                            actaViewModel.categoriasSeleccionadas.clear()
                            val inmuebleStr = acta.procTipoInmueble ?: ""
                            if (inmuebleStr.isNotEmpty()) {
                                val lista = inmuebleStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                actaViewModel.categoriasSeleccionadas.addAll(lista)
                            }

                            actaCompleta.comercio?.let {
                                actaViewModel.procCheckComercio = true
                                actaViewModel.comNombreFantasia = it.nombreComercio
                                actaViewModel.comHabNumero = it.nroHabilitacionMunicipal ?: ""
                                actaViewModel.comRubro = it.rubroComercio ?: ""
                            }
                            actaCompleta.catastro?.let {
                                actaViewModel.procCheckInmueble = true
                                actaViewModel.catCirc = it.ctCirc ?: ""
                                actaViewModel.catSeccion = it.ctSecc ?: ""
                                actaViewModel.catChacraNro = it.ctChaqNro ?: ""
                                actaViewModel.catChacraLet = it.ctChaqLet ?: ""
                                actaViewModel.catQuintaNro = it.ctQuinNro ?: ""
                                actaViewModel.catQuintaLet = it.ctQuinLet ?: ""
                                actaViewModel.catFraccionNro = it.ctFracNro ?: ""
                                actaViewModel.catFraccionLet = it.ctFracLetra ?: ""
                                actaViewModel.catManzanaNro = it.ctMzNro ?: ""
                                actaViewModel.catManzanaLet = it.ctMzLet ?: ""
                                actaViewModel.catParcelaNro = it.ctParcNro ?: ""
                                actaViewModel.catParcelaLet = it.ctParcLet ?: ""
                                actaViewModel.catSubparcelaNro = it.ctSubParc ?: ""
                                actaViewModel.catUF = it.ctUf ?: ""
                                actaViewModel.catPartidaMunicipal = it.partidaMunicipal ?: ""
                            }
                        } else {
                            actaCompleta.vehiculo?.let {
                                actaViewModel.dominio = it.dominio
                                actaViewModel.marca = it.marca
                                actaViewModel.idMarcaSeleccionada = it.idMarca
                                actaViewModel.modelo = it.modelo
                                actaViewModel.idModeloSeleccionado = it.idModelo
                                actaViewModel.tipoVehiculo = it.tipoVehiculo ?: ""
                                actaViewModel.idTipoVehiculoSeleccionado = it.idTipoVehiculo
                            }
                            actaCompleta.alcoholemia?.let {
                                actaViewModel.hacerTestAlcoholemia = true
                                actaViewModel.ftResultado = it.resultadoAlcoholemia
                                actaViewModel.alcoMarca = it.marcaAlcoholimetro
                                actaViewModel.alcoModelo = it.modeloAlcoholimetro
                                actaViewModel.alcoSerie = it.nroSerieAlcoholimetro
                                actaViewModel.alcoAprobacion = it.codAprobacionAlcoholimetro
                                actaViewModel.seNegoControl = it.seNegoControl
                            }

                            // Medidas Preventivas y Secuestro
                            actaCompleta.medidasPreventivas?.let { m ->
                                actaViewModel.retencionVehiculo = m.retencionVehiculo
                                actaViewModel.retencionLicencia = m.retencionLicencia
                                actaViewModel.idDepositoSeleccionado = m.idDeposito
                                actaViewModel.nombreDepositoSeleccionado = m.nombreDeposito
                                actaViewModel.modoSecuestroDerivado = m.esSecuestroDerivado
                                actaViewModel.observacionesPericia = m.observacionesPericia
                            }
                        }

                        // Faltas
                        actaViewModel.listaFaltasSeleccionadas.clear()
                        actaCompleta.faltas.forEach { f ->
                            actaViewModel.listaFaltasSeleccionadas.add(Infraccion(0, f.codigoFalta, f.descripcion ?: ""))
                        }
                        actaViewModel.ftObservaciones = acta.detalleFalta ?: ""


                        
                        actaViewModel.inventarioDinamico.clear()
                        actaCompleta.secuestros.forEach { s ->
                            actaViewModel.inventarioDinamico[s.codigoClave] = s.valor ?: ""
                        }

                        // Testigos
                        actaCompleta.testigos.forEachIndexed { index, t ->
                            if (index == 0) {
                                actaViewModel.Testigo1Nombre = t.nombreOriginal
                                actaViewModel.Testigo1Dni = t.dniOriginal
                                actaViewModel.Testigo1Calle = t.calleOriginal ?: ""
                                actaViewModel.Testigo1CalleNro = t.alturaCalle ?: ""
                                actaViewModel.Testigo1Localidad = t.localidadOriginal ?: ""
                                actaViewModel.Testigo1Provincia = t.provinciaOriginal ?: ""
                                actaViewModel.Testigo1Pais = t.paisOriginal ?: "ARGENTINA"
                                actaViewModel.Testigo1FirmaPath = t.firmaPath
                                actaViewModel.Testigo1FirmaUrlRemota = t.firmaUrlRemota
                            } else if (index == 1) {
                                actaViewModel.Testigo2Nombre = t.nombreOriginal
                                actaViewModel.Testigo2Dni = t.dniOriginal
                                actaViewModel.Testigo2Calle = t.calleOriginal ?: ""
                                actaViewModel.Testigo2CalleNro = t.alturaCalle ?: ""
                                actaViewModel.Testigo2Localidad = t.localidadOriginal ?: ""
                                actaViewModel.Testigo2Provincia = t.provinciaOriginal ?: ""
                                actaViewModel.Testigo2Pais = t.paisOriginal ?: "ARGENTINA"
                                actaViewModel.Testigo2FirmaPath = t.firmaPath
                                actaViewModel.Testigo2FirmaUrlRemota = t.firmaUrlRemota
                            }
                        }

                        actaViewModel.descargarArchivosSiFaltan(acta.idLocal)

                        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO) {
                            // 🚀 Las actas de tránsito remotas siempre inician en el inventario de secuestro
                            findNavController().navigate(R.id.action_hojaRuta_to_secuestro)
                        } else {
                            // 🚀 Las inspecciones remotas inician en ubicación
                            findNavController().navigate(R.id.action_hojaRuta_to_step1_ubicacion)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("HojaRuta", "Error en descarga: ${e.message}")
                Toast.makeText(context, "Error al procesar el acta", Toast.LENGTH_SHORT).show()
            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun actualizarIconoConexion(conectado: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
            _binding?.let { b ->
                b.ivOfflineStatus.visibility = if (conectado) View.GONE else View.VISIBLE
                b.btnActualizar.isEnabled = conectado
            }
        }
    }

    override fun onStart() {
        super.onStart()
        connectivityManager = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        connectivityManager?.registerNetworkCallback(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), networkCallback)
        actualizarIconoConexion(connectivityManager?.getNetworkCapabilities(connectivityManager?.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
    }

    override fun onStop() {
        super.onStop()
        try { connectivityManager?.unregisterNetworkCallback(networkCallback) } catch (e: Exception) {}
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}