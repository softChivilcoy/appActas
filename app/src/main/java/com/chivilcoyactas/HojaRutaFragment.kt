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
import com.chivilcoyactas.databinding.FragmentHojaRutaBinding
import com.chivilcoyactas.net.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

        adapter = HojaRutaAdapter(
            items = emptyList(),
            onItemClick = { item -> descargarActaYContinuar(item) }
        )
        binding.rvHojaRuta.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHojaRuta.adapter = adapter

        binding.btnActualizar.setOnClickListener {
            actualizarLista()
        }

        binding.btnVolver.setOnClickListener {
            findNavController().popBackStack()
        }

        binding.btnNuevaActa.setOnClickListener {
            actaViewModel.resetearActa()
            findNavController().navigate(R.id.action_hojaRuta_to_step1_ubicacion)
        }

        actualizarLista()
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
                    // Volvemos al método original que "usabas siempre"
                    if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
                        RetrofitClient.apiService.obtenerActasPendientes(idInspector, idReparticion, "INSPECCION")
                    }else{
                        RetrofitClient.apiService.obtenerActasPendientes(idInspector, idReparticion, "TRANSITO")
                    }

                }
                if (response.isSuccessful) {
                    val borradores = response.body() ?: emptyList()

                    // IMPORTANTE: Guardamos los borradores en la base de datos local
                    actaViewModel.procesarYGuardarBorradores(borradores)

                    // Mapeamos los borradores al modelo de la UI (ItemHojaRuta)
                    val items = borradores.map { borrador ->
                        ItemHojaRuta(
                            id = borrador.idServer.toLong(),
                            nroActa = borrador.nroActa,
                            calle = borrador.nombreCalle,
                            altura = borrador.alturaCalle,
                            motivo = borrador.detalleFalta,
                            infractorNombre = borrador.vinculados.firstOrNull()?.nombre,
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
                Toast.makeText(context, "Error de conexión", Toast.LENGTH_SHORT).show()
            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun descargarActaYContinuar(item: ItemHojaRuta) {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            // Sincronizar (que básicamente es verificar si existe localmente)
            val success = actaViewModel.sincronizarActaRemota(item.id)

            if (success) {
                val db = AppDatabase.getDatabase(requireContext())
                val actaCompleta = withContext(Dispatchers.IO) {
                    // 1. Buscamos el idLocal usando el idServer (item.id)
                    val idLocal = db.actaDao().buscarIdLocalPorServer(item.id)
                    // 2. Si lo encontramos, obtenemos el objeto completo
                    if (idLocal != null) db.actaDao().obtenerActaPorId(idLocal) else null
                }

                binding.progressBar.visibility = View.GONE

                if (actaCompleta != null) {
                    val acta = actaCompleta.acta

                    // Poblar ViewModel con los datos básicos del acta
                    actaViewModel.currentActaId = acta.idLocal
                    actaViewModel.esNuevaActa = false // 🚀 CLAVE: No es un acta nueva, es una edición/borrador

                    // Lógica robusta para determinar el tipo de formulario
                    actaViewModel.tipoFormulario = if (actaCompleta.vehiculo != null || actaCompleta.medidasPreventivas?.esSecuestroDerivado == true) {
                        TipoFormulario.TRANSITO
                    } else {
                        TipoFormulario.INSPECCION
                    }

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
                    actaViewModel.procTipoInmueble = acta.procTipoInmueble ?: "" // 🚀 Recuperar categorías desde ActaEntity
                    actaViewModel.niegaDatos = -1
                    actaViewModel.motivoDatos = ""
                    actaViewModel.modoSecuestroDerivado = false

                    // INFRACTORES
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
                            inf.vinculoLugar?.let { rol ->
                                val esRolPrincipal = if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO) {
                                    rol.equals("Conductor", ignoreCase = true)
                                } else {
                                    rol.equals("Infractor", ignoreCase = true) || actaViewModel.ApellidoNombreInfractor.isEmpty()
                                }

                                if (esRolPrincipal) {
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

                        } else {
                            // Mapeo de motivoDatos para Inspección si fuera necesario
                            if (inf.motivoNiega != null && actaViewModel.motivoDatos.isEmpty()) {
                                actaViewModel.motivoDatos = inf.motivoNiega
                            }
                        }
                    }
                    actaViewModel.vinculoLugar = rolesSeleccionados.joinToString(", ")

                    // Restaurar Procedimiento / Comercio / Catastro
                    if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
                        actaCompleta.procedimiento?.let { proc ->
                            actaViewModel.procMotivo = proc.tipoInspeccion
                            actaViewModel.procAccion = proc.seProcedeA
                            actaViewModel.procRefActa = proc.nroReferenciaActa ?: ""
                        }
                        actaCompleta.comercio?.let { com ->
                            actaViewModel.procCheckComercio = true
                            actaViewModel.comNombreFantasia = com.nombreComercio
                            actaViewModel.comHabNumero = com.nroHabilitacionMunicipal ?: ""
                            actaViewModel.comRubro = com.rubroComercio
                        }
                        actaCompleta.catastro?.let { cat ->
                            actaViewModel.procCheckInmueble = true
                            actaViewModel.catCirc = cat.ctCirc ?: ""
                            actaViewModel.catSeccion = cat.ctSecc ?: ""
                            actaViewModel.catChacraNro = cat.ctChaqNro ?: ""
                            actaViewModel.catQuintaNro = cat.ctQuinNro ?: ""
                            actaViewModel.catManzanaNro = cat.ctMzNro ?: ""
                            actaViewModel.catParcelaNro = cat.ctParcNro ?: ""
                            actaViewModel.catSubparcelaNro = cat.ctSubParc ?: ""
                            actaViewModel.catUF = cat.ctUf ?: ""
                            actaViewModel.catPartidaMunicipal = cat.partidaMunicipal ?: ""
                        }






                    } else {
                        // Modo TRANSITO

                        // Restaurar Vehículo
                        actaCompleta.vehiculo?.let { v ->
                            actaViewModel.dominio = v.dominio
                            actaViewModel.marca = v.marca
                            actaViewModel.idMarcaSeleccionada = v.idMarca
                            actaViewModel.modelo = v.modelo
                            actaViewModel.idModeloSeleccionado = v.idModelo
                            actaViewModel.tipoVehiculo = v.tipoVehiculo
                            actaViewModel.idTipoVehiculoSeleccionado = v.idTipoVehiculo
                        }

                        // Restaurar Alcoholemia
                        actaCompleta.alcoholemia?.let { a ->
                            actaViewModel.hacerTestAlcoholemia = true
                            actaViewModel.ftResultado = a.resultadoAlcoholemia
                            actaViewModel.seNegoControl = a.seNegoControl
                            actaViewModel.alcoMarca = a.marcaAlcoholimetro
                            actaViewModel.alcoModelo = a.modeloAlcoholimetro
                            actaViewModel.alcoSerie = a.nroSerieAlcoholimetro
                            actaViewModel.alcoholimetroId = a.alcoholimetroId
                        }

                        // Restaurar Medidas Preventivas
                        actaCompleta.medidasPreventivas?.let { m ->
                            actaViewModel.retencionVehiculo = m.retencionVehiculo
                            actaViewModel.retencionLicencia = m.retencionLicencia
                            actaViewModel.idDepositoSeleccionado = m.idDeposito
                            actaViewModel.nombreDepositoSeleccionado = m.nombreDeposito
                            actaViewModel.modoSecuestroDerivado = m.esSecuestroDerivado
                        }
                    }

                    // Restaurar Faltas
                    actaViewModel.listaFaltasSeleccionadas.clear()
                    actaCompleta.faltas.forEach { f ->
                        actaViewModel.listaFaltasSeleccionadas.add(
                            Infraccion(id = f.codigoFalta.toIntOrNull() ?: 0, codigo = f.codigoFalta, nombre = f.descripcion)
                        )
                    }
                    // Recuperar observaciones de la cabecera (detalleFalta)
                    actaViewModel.ftObservaciones = acta.detalleFalta ?: ""

                    // Restaurar Fotos
                    val fotosRecuperadas = mutableListOf<FotoItem>()
                    actaCompleta.multimedia.forEach { m ->
                        if (!m.rutaArchivo.isNullOrEmpty()) {
                            val file = java.io.File(m.rutaArchivo)
                            if (file.exists()) {
                                BitmapFactory.decodeFile(file.absolutePath)?.let {
                                    fotosRecuperadas.add(FotoItem(it, m.rutaArchivo, m.urlRemota))
                                }
                            } else {
                                fotosRecuperadas.add(FotoItem(Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888), null, m.urlRemota))
                            }
                        } else if (!m.urlRemota.isNullOrEmpty()) {
                            fotosRecuperadas.add(FotoItem(Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888), null, m.urlRemota))
                        }
                    }
                    actaViewModel.setListaFotosCompletas(fotosRecuperadas)

                    // Testigos
                    actaCompleta.testigos.forEachIndexed { index, t ->
                        when (index) {
                            0 -> {
                                actaViewModel.Testigo1Nombre = t.nombreOriginal
                                actaViewModel.Testigo1Dni = t.dniOriginal
                                actaViewModel.Testigo1Calle = t.calleOriginal ?: ""
                                actaViewModel.Testigo1CalleNro = t.alturaCalle ?: ""
                                actaViewModel.Testigo1Provincia = t.provinciaOriginal
                                actaViewModel.Testigo1Localidad = t.localidadOriginal
                                actaViewModel.Testigo1Cp = t.cpOriginal
                                actaViewModel.Testigo1FirmaPath = t.firmaPath ?: ""
                                actaViewModel.Testigo1FirmaUrlRemota = t.firmaUrlRemota
                            }
                            1 -> {
                                actaViewModel.Testigo2Nombre = t.nombreOriginal
                                actaViewModel.Testigo2Dni = t.dniOriginal
                                actaViewModel.Testigo2Calle = t.calleOriginal ?: ""
                                actaViewModel.Testigo2CalleNro = t.alturaCalle ?: ""
                                actaViewModel.Testigo2Provincia = t.provinciaOriginal
                                actaViewModel.Testigo2Localidad = t.localidadOriginal
                                actaViewModel.Testigo2Cp = t.cpOriginal
                                actaViewModel.Testigo2FirmaPath = t.firmaPath ?: ""
                                actaViewModel.Testigo2FirmaUrlRemota = t.firmaUrlRemota
                            }
                        }
                    }

                    // Iniciar descarga asíncrona de archivos
                    actaViewModel.descargarArchivosSiFaltan(item.id)

                    // Navegación final
                    if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO && actaViewModel.modoSecuestroDerivado) {
                        findNavController().navigate(R.id.action_hojaRuta_to_secuestro)
                    } else {
                        findNavController().navigate(R.id.action_hojaRuta_to_step1_ubicacion)
                    }
                } else {
                    Toast.makeText(context, "No se encontró el acta localmente", Toast.LENGTH_SHORT).show()
                }
            } else {
                binding.progressBar.visibility = View.GONE
                Toast.makeText(context, "Error al sincronizar acta remota", Toast.LENGTH_SHORT).show()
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

    private fun actualizarIconoConexion(conectado: Boolean) {
        lifecycleScope.launch(Dispatchers.Main) {
            _binding?.let { b ->
                // Usamos findViewById para evitar errores de referencia no resuelta en el binding
                val ivOffline = b.root.findViewById<View>(R.id.ivOfflineStatus)
                ivOffline?.visibility = if (conectado) View.GONE else View.VISIBLE
                b.btnActualizar.isEnabled = conectado
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
