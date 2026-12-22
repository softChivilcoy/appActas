package com.chivilcoyactas

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.widget.Filter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.text.InputType
import com.chivilcoyactas.databinding.FragmentUbicacionBinding
import com.chivilcoyactas.AppDatabase
import com.chivilcoyactas.Coordenada
import com.chivilcoyactas.net.GeoGeocodeResponse
import com.chivilcoyactas.net.GeocodeResultado
import com.chivilcoyactas.net.GeoValidarRequest
import com.chivilcoyactas.net.RetrofitClient
import com.chivilcoyactas.ui.acta.MapaCompletoDialogFragment
import com.chivilcoyactas.utils.GeoUtils
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.util.Locale

class UbicacionFragment : Fragment(R.layout.fragment_ubicacion) {

    private val actaViewModel: ActaViewModel by activityViewModels()
    private var _binding: FragmentUbicacionBinding? = null
    private val binding get() = _binding!!

    // Referencia limpia al MapView nativo de OpenStreetMap
    private var openStreetMap: org.osmdroid.views.MapView? = null
    private var markerActual: Marker? = null

    private var esCargaInicial = true
    private var forzarActualizacionPorMapa = false

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: com.google.android.gms.location.LocationCallback? = null

    private var latitudActual: Double = 0.0
    private var longitudActual: Double = 0.0

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            obtenerUbicacion()
        } else {
            binding.tvGpsStatus.text = "El GPS es obligatorio para emitir actas."
            binding.tvGpsStatus.setTextColor(Color.RED)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentUbicacionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        (activity as? MainActivity)?.actualizarProgreso(1)
        binding.root.requestFocus()

        // 1. Forzamos estado de carga si es un acta nueva para que el observer no lo oculte
        if (actaViewModel.latitud == 0.0 && actaViewModel.longitud == 0.0) {
            actaViewModel.setCargandoGeo(true)
        }
        
        binding.loadingOverlay.bringToFront()

        // Solución moderna para el UserAgent sin PreferenceManager viejos
        Configuration.getInstance().userAgentValue = requireContext().packageName
        super.onViewCreated(view, savedInstanceState)

        // 1. Ajuste automático del ScrollView según la altura REAL del teclado
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollUbicacion) { view, insets ->
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            // Le damos de padding inferior la altura del teclado + 32dp extra de respiro
            val extraPadding = if (imeHeight > 0) imeHeight + (32 * resources.displayMetrics.density).toInt() else 0

            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                extraPadding
            )
            insets
        }

        // Se Inicia SIEMPRE la instancia para evitar el crash si se accede luego
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        // Configuración botón volver (Siempre visible y vuelve a Hoja de Ruta)
        binding.btnVolverUbicacion.visibility = View.VISIBLE
        binding.btnVolverUbicacion.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                actaViewModel.liberarBloqueo()
                actaViewModel.resetearActa()
                // 🚀 Usamos popBackStack para volver a la instancia previa sin crear una nueva
                if (!findNavController().popBackStack(R.id.hojaRutaFragment, false)) {
                    findNavController().navigate(R.id.hojaRutaFragment)
                }
            }
        }

        // 1. Asignamos e inicializamos el Mapa PRIMERO que nada
        openStreetMap = binding.mapView

        // --- CONFIGURACIÓN INICIAL DEL MAPA ---
        openStreetMap?.let { mapa ->
            mapa.setTileSource(TileSourceFactory.MAPNIK)

            mapa.setMultiTouchControls(true)
            mapa.setLayerType(View.LAYER_TYPE_SOFTWARE, null)

            val mapController = mapa.controller
            mapController.setZoom(16.0)

            mapa.setDestroyMode(false)

            mapa.post { mapa.invalidate() }

            mapa.setOnTouchListener { _, event ->
                binding.scrollUbicacion.requestDisallowInterceptTouchEvent(true)
                false
            }
        }

        // 2. Cargar datos preexistentes si es una edición de borrador
        configurarSelectoresCascada()
        cargarDatosUbicacionDesdeViewModel()

        // Actualizamos el desglose visual si ya hay datos cacheados
        binding.tvLocalidadDetectada.text = actaViewModel.localidad
        binding.tvProvinciaDetectada.text = actaViewModel.provincia

        //configurarMapa()          // 1. Bloquea el mapa e inhabilita el arrastre táctil

        // 1. 🛠️ PASO PRIMARIO: Recuperamos lo que haya en el ViewModel de entrada
        latitudActual = actaViewModel.latitud
        longitudActual = actaViewModel.longitud

        // Aseguramos que la lista de calles oficial esté cargada para la validación offline
        actaViewModel.refrescarCallesOficiales()

        // 3. Evaluamos si es un borrador o un acta nueva
        // 🚀 Esperamos a que la vista esté completamente inflada para operar sobre el mapa
        binding.root.post {
            if (latitudActual != 0.0 && longitudActual != 0.0) {
                actualizarMarcadorMapa()
                evaluarEjidoUrbanoAutomatico(latitudActual, longitudActual)

                binding.tvGpsStatus.text = "📍 UBICACIÓN CONSERVADA DE LA INSPECCIÓN ✅"
                binding.tvGpsStatus.setTextColor(Color.parseColor("#33BB66"))
                
                // Ocultamos el loader si ya tenemos ubicación
                actaViewModel.setCargandoGeo(false)
            } else {
                val plazaChivilcoy = GeoPoint(-34.8981, -60.0183)
                openStreetMap?.controller?.setCenter(plazaChivilcoy)

                obtenerUbicacion()
            }
        }

        // --- ESCUCHA DE CLIC EN EL MAPA (INTEGRACIÓN GEO MANUAL) ---
        val mReceive = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                latitudActual = p.latitude
                longitudActual = p.longitude

                // Actualizamos el marcador visual en el punto tocado
                actualizarMarcadorMapa(centrar = false)

                // 🚀 MEJORA: Al tocar el mapa, quitamos el foco y permitimos la actualización forzada
                binding.acCalle.clearFocus()
                (activity as? MainActivity)?.hideKeyboard()
                forzarActualizacionPorMapa = true

                // Al mover el pin manualmente, los IDs de catálogo previos dejan de ser válidos
                actaViewModel.idCalleVerificada = null
                actaViewModel.calleVerificada = ""
                // NO asignar actaViewModel.latitud/longitud aquí, lo hace el ViewModel internamente
                // para que no falle la guarda de redundancia.
                actaViewModel.validarPuntoJurisdiccion(latitudActual, longitudActual)
                
                // Evaluamos si el punto cae dentro del ejido para autocompletar localidad si corresponde
                evaluarEjidoUrbanoAutomatico(latitudActual, longitudActual)
                
                // 🚀 MODO DEBUG GEO: Feedback visual de precisión
                viewLifecycleOwner.lifecycleScope.launch {
                    val dbLocal = AppDatabase.getDatabase(requireContext())
                    val ejidoEntity = dbLocal.catalogoDao().obtenerEjidoUrbano()
                    val coordenadas = ejidoEntity?.coordenadas ?: emptyList<Coordenada>()
                    val estaDentroLocal = GeoUtils.estaDentroDelEjido(p.latitude, p.longitude, coordenadas)
                    Log.d("GeoDebug", "Click en: ${p.latitude}, ${p.longitude} - ¿Dentro ejido local?: $estaDentroLocal")
                }
                
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                return false
            }
        }
        val mapEventsOverlay = MapEventsOverlay(mReceive)
        openStreetMap?.overlays?.add(0, mapEventsOverlay)

        // Observamos el resultado del reverso para actualizar los campos de texto
        actaViewModel.direccionReverso.observe(viewLifecycleOwner) { data ->
            if (data == null) return@observe
            Log.d("UbicacionFragment", "📍 Reverso recibido: ${data.calle} ${data.altura} (ok=${data.ok})")
            if (data.ok) {
                // Actualizamos el desglose visual
                binding.tvCalleDetectada.text = data.calle ?: ""
                binding.tvAlturaDetectada.text = data.altura ?: ""
                binding.tvLocalidadDetectada.text = data.localidad ?: "Chivilcoy"
                binding.tvProvinciaDetectada.text = data.provincia ?: "Buenos Aires"

                // 🚀 Lógica de llenado inteligente con Prioridad de Datos (Protección GPS)
                // Si ya tenemos una calle verificada (de catálogo o selección manual) y NO es carga inicial,
                // evitamos que el GPS sobreescriba los IDs de catálogo, A MENOS que sea un clic manual en el mapa.
                val tieneDatosVerificados = actaViewModel.calleVerificada.isNotEmpty() || actaViewModel.idCalleVerificada != null

                if ((esCargaInicial || forzarActualizacionPorMapa || !binding.acCalle.hasFocus()) && (!tieneDatosVerificados || forzarActualizacionPorMapa)) {
                    val calleDetectada = data.calle ?: ""
                    
                    if (calleDetectada.isNotEmpty()) {
                        val alturaDetectada = data.altura ?: ""
                        val calleConAltura = if (alturaDetectada.isNotEmpty()) "$calleDetectada $alturaDetectada" else calleDetectada
                        
                        binding.acCalle.setText(calleConAltura, false)
                        binding.etAlturaUbicacion.setText(alturaDetectada)
                        
                        binding.tilCalle.isEndIconVisible = true
                        binding.tvCalleDetectada.text = calleDetectada
                        binding.tvAlturaDetectada.text = alturaDetectada
                        
                        // 🚀 En CARGA INICIAL o MAPA, guardamos en el ViewModel para que persista
                        actaViewModel.calle = calleDetectada
                        actaViewModel.altura = alturaDetectada.toIntOrNull()
                        
                        Log.d("UbicacionFragment", "✅ Campos actualizados (${if(forzarActualizacionPorMapa) "MAPA" else "GPS"}): $calleConAltura")
                        
                        // Consumimos la bandera
                        forzarActualizacionPorMapa = false
                    } else {
                        binding.acCalle.setText("", false)
                        binding.tilCalle.isEndIconVisible = false
                        binding.etAlturaUbicacion.setText("")
                        binding.tvCalleDetectada.text = ""
                        binding.tvAlturaDetectada.text = ""
                    }
                } else {
                    Log.d("UbicacionFragment", "🛡️ Reverso ignorado: Ya existen datos verificados o el usuario está escribiendo.")
                }
            }
        }

        // --- 1. CONFIGURACIÓN DEL BUSCADOR DE CALLES (ESTILO GOOGLE MAPS) ---
        actaViewModel.sugerenciasGeo.observe(viewLifecycleOwner) { sugerencias ->
            if (sugerencias == null) return@observe

            val adapter = object : ArrayAdapter<com.chivilcoyactas.net.CalleSugerencia>(
                requireContext(),
                R.layout.item_sugerencia_geo,
                sugerencias
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView ?: LayoutInflater.from(context)
                        .inflate(R.layout.item_sugerencia_geo, parent, false)
                    
                    val item = getItem(position)
                    val tvCalle = view.findViewById<TextView>(R.id.tvCalleNombre)
                    val tvDetalle = view.findViewById<TextView>(R.id.tvCalleDetalle)

                    // Línea 1: La calle. Si el usuario ya puso altura en el AC, la mostramos para mejor UX.
                    val queryActual = binding.acCalle.text.toString()
                    val alturaEnQuery = Regex("\\d+$").find(queryActual)?.value ?: ""
                    tvCalle.text = if (alturaEnQuery.isNotEmpty()) "${item?.calle} $alturaEnQuery" else item?.calle

                    // Línea 2: Localidad, Provincia (Formato solicitado)
                    val loc = item?.localidadNombre?.replace("\u00AD", "")?.trim() ?: ""
                    val prov = item?.provinciaNombre?.replace("\u00AD", "")?.trim() ?: ""
                    val ubicacionDetalle = if (loc.isNotEmpty() && prov.isNotEmpty()) "$loc, $prov" else item?.texto?.substringAfter(", ") ?: ""
                    
                    tvDetalle.text = ubicacionDetalle.uppercase()

                    return view
                }

                override fun getFilter(): Filter {
                    return object : Filter() {
                        override fun performFiltering(constraint: CharSequence?): FilterResults {
                            val results = FilterResults()
                            results.values = sugerencias
                            results.count = sugerencias.size
                            return results
                        }
                        override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                            notifyDataSetChanged()
                        }
                        override fun convertResultToString(resultValue: Any?): CharSequence {
                            val item = resultValue as? com.chivilcoyactas.net.CalleSugerencia
                            val queryActual = binding.acCalle.text.toString()
                            val alturaEnQuery = Regex("\\d+$").find(queryActual)?.value ?: ""
                            return if (alturaEnQuery.isNotEmpty()) "${item?.calle} $alturaEnQuery" else item?.calle ?: ""
                        }
                    }
                }
            }
            
            binding.acCalle.setAdapter(adapter)
            
            // 🚀 MEJORA: Solo mostrar el dropdown si el usuario NO ha verificado la calle aún
            // Esto evita que el listado "persista" después de una selección exitosa.
            val queryLimpia = binding.acCalle.text.toString().replace(Regex("\\s+\\d+$"), "").trim()
            if (binding.acCalle.hasFocus() && queryLimpia != actaViewModel.calleVerificada) {
                binding.acCalle.showDropDown()
            }
        }

        // 📍 OBSERVADOR DEL CARGANDO GEO (Loader UI)
        actaViewModel.cargandoGeo.observe(viewLifecycleOwner) { cargando ->
            val isLoading = cargando == true
            
            // El loadingOverlay (Full Screen) solo se muestra en la carga inicial
            if (esCargaInicial) {
                binding.loadingOverlay.visibility = if (isLoading) View.VISIBLE else View.GONE
            } else {
                binding.loadingOverlay.visibility = View.GONE

                // cvLoadingGeo se muestra siempre que haya una operación geo en curso
                //binding.cvLoadingGeo.visibility = if (isLoading) View.VISIBLE else View.GONE
            }
            

            
            if (!isLoading) {
                esCargaInicial = false
            }

            // Si está cargando, podemos deshabilitar temporalmente el botón confirmar para evitar inconsistencias
            binding.btnSiguienteUbicacion.isEnabled = !isLoading
        }

        // Observamos el "Semáforo de Jurisdicción"
        actaViewModel.estaEnJurisdiccion.observe(viewLifecycleOwner) { enJurisdiccion ->
            if (enJurisdiccion == false) {
                binding.tvGpsStatus.text = "⚠️ FUERA DE CHIVILCOY"
                binding.tvGpsStatus.setTextColor(Color.RED)
            }
        }

        // 🚀 VINCULACIÓN DE VALIDACIÓN DE ALTURA CATASTRAL Y ERRORES GEO
        actaViewModel.errorUbicacion.observe(viewLifecycleOwner) { error ->
            if (error != null) {
                binding.tilCalle.error = error
                if (binding.acCalle.hasFocus()) ejecutarAutoScroll(binding.acCalle)
            } else if (actaViewModel.alturaValida.value != false) {
                binding.tilCalle.error = null
            }
        }

        actaViewModel.alturaValida.observe(viewLifecycleOwner) { valida ->
            when (valida) {
                false -> {
                    if (actaViewModel.errorUbicacion.value == null) {
                        binding.tilCalle.error = "Altura fuera de rango catastral"
                    }
                    binding.tvAlturaDetectada.setTextColor(Color.RED)
                    if (binding.acCalle.hasFocus()) ejecutarAutoScroll(binding.acCalle)
                }
                true -> {
                    if (actaViewModel.errorUbicacion.value == null) {
                        binding.tilCalle.error = null
                    }
                    binding.tvAlturaDetectada.setTextColor(Color.parseColor("#33BB66"))
                }
                else -> {
                    if (actaViewModel.errorUbicacion.value == null) {
                        binding.tilCalle.error = null
                    }
                    binding.tvAlturaDetectada.setTextColor(Color.BLACK)
                }
            }
        }

        // 🚀 SELECCIÓN DE SUGERENCIA PREDICTIVA CONSOLIDADA
        binding.acCalle.setOnItemClickListener { _, _, position, _ ->
            // Usamos el adaptador directamente para evitar el crash (NPE) si el parent llega nulo
            val sugerencia = try {
                binding.acCalle.adapter?.getItem(position) as? com.chivilcoyactas.net.CalleSugerencia
            } catch (e: Exception) {
                null
            }
            
            sugerencia?.let {
                // Evitamos que el TextWatcher dispare refrescarMapaRunnable mientras seteamos
                binding.acCalle.removeCallbacks(refrescarMapaRunnable)
                
                val queryActual = binding.acCalle.text.toString()
                val alturaEnQuery = Regex("\\d+$").find(queryActual)?.value ?: ""
                
                val locNombre = it.localidadNombre?.replace("\u00AD", "")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: it.texto?.substringAfter(", ")?.substringBefore(",")?.trim().orEmpty()
                val provNombre = it.provinciaNombre?.replace("\u00AD", "")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: it.texto?.substringAfterLast(",")?.trim().orEmpty()

                val ubicacionStr = listOfNotNull(locNombre, provNombre)
                    .joinToString(", ").ifEmpty { "" }

                // 🚀 CAMBIO: El texto del buscador ahora es solo "CALLE ALTURA"
                val textoFinal = if (alturaEnQuery.isNotEmpty()) "${it.calle} $alturaEnQuery" else "${it.calle} "
                
                // Marcamos la calle como verificada ANTES de setear el texto para evitar búsquedas redundantes
                actaViewModel.calleVerificada = it.calle
                actaViewModel.idCalleVerificada = it.calleId
                binding.tvCalleDetectada.text = it.calle

                // Persistencia de datos geo en el ViewModel para los labels (localidad, provincia, etc)
                actaViewModel.localidadUbicacion = locNombre.uppercase()
                actaViewModel.provinciaUbicacion = provNombre.uppercase()
                binding.tvLocalidadDetectada.text = locNombre.uppercase()
                binding.tvProvinciaDetectada.text = provNombre.uppercase()

                // Feedback Visual: Verde
                val verdeOk = android.graphics.Color.parseColor("#00a65a")
                binding.tilCalle.setStartIconTintList(android.content.res.ColorStateList.valueOf(verdeOk))
                binding.tilCalle.boxStrokeColor = verdeOk

                // Cambiamos el teclado a numérico (modo phone es más compatible con texto previo)
                val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                binding.acCalle.inputType = android.text.InputType.TYPE_CLASS_PHONE
                
                // Seteamos el texto consolidado (Calle + Altura)
                binding.acCalle.setText(textoFinal, false)
                
                // Movemos el cursor al final y forzamos el refresco del teclado
                binding.acCalle.post {
                    val len = binding.acCalle.text.length
                    binding.acCalle.setSelection(len)
                    imm.restartInput(binding.acCalle)
                    imm.showSoftInput(binding.acCalle, InputMethodManager.SHOW_IMPLICIT)
                }

                // Respaldo de seguridad para el cursor (Gboard delay)
                binding.acCalle.postDelayed({
                    if (binding.acCalle.hasFocus()) {
                        val currentLen = binding.acCalle.text.length
                        if (binding.acCalle.selectionStart != currentLen) {
                            binding.acCalle.setSelection(currentLen)
                        }
                    }
                }, 100)

                if (alturaEnQuery.isNotEmpty()) {
                    binding.etAlturaUbicacion.setText(alturaEnQuery)
                    binding.tvAlturaDetectada.text = alturaEnQuery
                } else {
                    binding.etAlturaUbicacion.setText("")
                    binding.tvAlturaDetectada.text = ""
                }

                binding.acCalle.dismissDropDown()

                // Persistencia en ViewModel para geocodificación
                actaViewModel.alturaVerificada = alturaEnQuery
                
                // Disparamos la geocodificación tras un breve delay para asegurar que el UI se actualizó
                binding.acCalle.postDelayed(refrescarMapaRunnable, 300)
            }
        }

        // Búsqueda al escribir (Predictivo)
        binding.acCalle.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val fullQuery = s?.toString() ?: ""
                val query = fullQuery.replace(Regex("\\s+\\d+$"), "").trim()
                
                // 🚀 MEJORA: Si ya tenemos la calle y el usuario está escribiendo la altura,
                // cerramos el dropdown para que pueda ver el mapa sin interferencias.
                if (actaViewModel.calleVerificada.isNotEmpty() && query.equals(actaViewModel.calleVerificada, ignoreCase = true) && fullQuery.contains(Regex("\\s+\\d+"))) {
                    binding.acCalle.dismissDropDown()
                }

                val scope = "local"
                
                // Solo buscamos si el texto de la calle ha cambiado y no es la que ya verificamos
                if (query.length >= 3 && !query.equals(actaViewModel.calleVerificada, ignoreCase = true)) {
                    actaViewModel.buscarCallesGeo(query, scope)
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {
                val texto = s?.toString() ?: ""
                binding.tilCalle.isEndIconVisible = texto.isNotEmpty()
                
                val textType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                val phoneType = InputType.TYPE_CLASS_PHONE

                if (texto.isEmpty()) {
                    actaViewModel.calleVerificada = ""
                    actaViewModel.idCalleVerificada = null
                    if ((binding.acCalle.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
                        binding.acCalle.inputType = textType
                    }
                    return
                }

                val calleV = actaViewModel.calleVerificada
                
                // 🚀 NORMALIZACIÓN TOTAL: Maneja variantes de guiones y quita prefijos viales/números
                fun normalizar(t: String, trimEnd: Boolean = true) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                    .replace(Regex("[\\-\u2013\u2014]"), "-") // Normaliza todos los tipos de guiones
                    .replaceFirst(Regex("^(?:(?:CALLE|AVENIDA|AV|PASAJE|PSJ|DIAGONAL|DIAG|C)\\.?\\s*)?(?:\\d+\\s*-\\s*)?", RegexOption.IGNORE_CASE), "")
                    .lowercase().let { if (trimEnd) it.trim() else it.trimStart() }

                // 1. Detección y Sincronización de Altura
                val tNorm = normalizar(texto, trimEnd = false) // Preservamos espacio al final
                val cNorm = if (calleV.isNotEmpty()) normalizar(calleV, trimEnd = true) else ""

                val alturaDetectada = if (calleV.isNotEmpty() && tNorm.startsWith(cNorm)) {
                    val resto = tNorm.substring(cNorm.length)
                    Regex("^\\s+(\\d{1,5})").find(resto)?.groups?.get(1)?.value ?: ""
                } else {
                    Regex("\\s+(\\d{1,5})(?:,)?").find(texto)?.groups?.get(1)?.value ?: ""
                }

                if (binding.etAlturaUbicacion.text.toString() != alturaDetectada) {
                    binding.etAlturaUbicacion.setText(alturaDetectada)
                }

                // 2. Sincronización de Localidad/Provincia (si hay coma)
                if (texto.contains(",")) {
                    val partes = texto.split(",").map { it.trim() }
                    if (partes.size >= 2 && partes[1].isNotEmpty()) {
                        binding.tvLocalidadDetectada.text = partes[1].uppercase()
                    }
                    if (partes.size >= 3 && partes[2].isNotEmpty()) {
                        binding.tvProvinciaDetectada.text = partes[2].uppercase()
                    }
                }

                // 2. Lógica de Teclado y Feedback Visual
                val verdeOk = android.graphics.Color.parseColor("#00a65a")
                val colorNormal = com.google.android.material.color.MaterialColors.getColor(binding.tilCalle, com.google.android.material.R.attr.colorOnSurfaceVariant)
                val colorBordeNormal = com.google.android.material.color.MaterialColors.getColor(binding.tilCalle, com.google.android.material.R.attr.colorOutline)
                val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

                if (calleV.isNotEmpty()) {
                    if (!tNorm.trim().startsWith(cNorm)) {
                        // El usuario modificó el nombre de la calle confirmada -> Reset
                        actaViewModel.calleVerificada = ""
                        actaViewModel.idCalleVerificada = null
                        binding.tilCalle.setStartIconTintList(android.content.res.ColorStateList.valueOf(colorNormal))
                        binding.tilCalle.boxStrokeColor = colorBordeNormal

                        if ((binding.acCalle.inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
                            binding.acCalle.inputType = textType
                            binding.acCalle.setSelection(texto.length)
                            imm.restartInput(binding.acCalle)
                        }
                    } else {
                        // Aplicar feedback visual si sigue verificada
                        binding.tilCalle.setStartIconTintList(android.content.res.ColorStateList.valueOf(verdeOk))
                        binding.tilCalle.boxStrokeColor = verdeOk

                        // ¿Estamos en zona de altura? (Detectamos el espacio al final de tNorm)
                        val resto = tNorm.substring(cNorm.length)
                        val esZonaAltura = resto.startsWith(" ") || resto.trim().contains(Regex("^\\d+"))
                        val currentClass = binding.acCalle.inputType and InputType.TYPE_MASK_CLASS
                        
                        if (esZonaAltura) {
                            if (currentClass != InputType.TYPE_CLASS_PHONE) {
                                binding.acCalle.inputType = phoneType
                                binding.acCalle.setSelection(texto.length)
                                imm.restartInput(binding.acCalle)
                            }
                        } else {
                            if (currentClass != InputType.TYPE_CLASS_TEXT) {
                                binding.acCalle.inputType = textType
                                binding.acCalle.setSelection(texto.length)
                                imm.restartInput(binding.acCalle)
                            }
                        }
                    }
                } else {
                    // Sin verificar: Colores normales
                    binding.tilCalle.setStartIconTintList(android.content.res.ColorStateList.valueOf(colorNormal))
                    binding.tilCalle.boxStrokeColor = colorBordeNormal
                }
            }
        })

        // Al cambiar la altura, si tenemos coordenadas pero el usuario la cambia manualmente,
        // podríamos intentar actualizar la posición en el mapa o simplemente guardarla.
        binding.etAlturaUbicacion.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val nuevaAltura = s?.toString() ?: ""
                binding.tvAlturaDetectada.text = nuevaAltura
                
                // 🚀 MEJORA: Solo refrescar si el usuario tiene el foco (evita bucles con reverso)
                val calleActual = binding.acCalle.text.toString().trim()
                if (binding.acCalle.hasFocus() && calleActual.length > 3) {
                    binding.acCalle.removeCallbacks(refrescarMapaRunnable)
                    binding.acCalle.postDelayed(refrescarMapaRunnable, 1000)
                }
            }
        })



        // --- 2. LÓGICA DE OPERATIVO (SOLO TRÁNSITO) ---
        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO) {
            binding.layoutOperativoContainer.visibility = View.VISIBLE
        } else {
            binding.layoutOperativoContainer.visibility = View.GONE
        }


        binding.swOperativo.setOnCheckedChangeListener { _, isChecked ->
            actaViewModel.esOperativo = isChecked
            if (!isChecked) {
                binding.acCalle.setText("")
                binding.tvEstadOperativo.text = "No"
                binding.tvEstadOperativo.setTextColor(Color.parseColor("#777777"))
            } else {
                binding.tvEstadOperativo.text = "Sí"
                binding.tvEstadOperativo.setTextColor(Color.parseColor("#33BB66"))
            }
        }

        // --- 3. LÓGICA DEL SWITCH: DETALLES ADICIONALES ---
        // 1. Manejo del Switch con layout pass garantizado
        binding.swDetalleUbicacion.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                binding.tvEstadoDetalle.text = "Sí"
                binding.tvEstadoDetalle.setTextColor(Color.parseColor("#33BB66"))

                binding.layoutCamposDetalleUbicacion.visibility = View.VISIBLE

                binding.layoutCamposDetalleUbicacion.doOnLayout {
                    // Hacemos scroll directo al contenedor de los detalles
                    binding.scrollUbicacion.post {
                        binding.scrollUbicacion.smoothScrollTo(0, binding.layoutCamposDetalleUbicacion.top)
                    }
                }
            } else {
                binding.tvEstadoDetalle.text = "No"
                binding.tvEstadoDetalle.setTextColor(Color.parseColor("#777777"))
                binding.layoutCamposDetalleUbicacion.visibility = View.GONE
                binding.etDeptoUbicacion.setText("")
                binding.etReferenciaUbicacion.setText("")
            }
        }

        binding.etDeptoUbicacion.setOnFocusChangeListener { view, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(view)
            }
        }

        binding.etReferenciaUbicacion.setOnFocusChangeListener { view, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(view)
            }
        }

        // --- 4. CARGA INICIAL DESDE VIEWMODEL ---
        val calleActualStr = binding.acCalle.text.toString()
        if (calleActualStr.isEmpty() && !actaViewModel.calleVerificada.isNullOrEmpty()) {
            val textoCompleto = if (actaViewModel.altura != null) {
                "${actaViewModel.calleVerificada} ${actaViewModel.altura}"
            } else {
                actaViewModel.calleVerificada
            }
            binding.acCalle.setText(textoCompleto, false)
            binding.tvCalleDetectada.text = actaViewModel.calleVerificada
            binding.tvAlturaDetectada.text = actaViewModel.altura?.toString() ?: ""
        }

        binding.etAlturaUbicacion.setOnFocusChangeListener { view, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(view)
            }
        }
        //configurarAutoScrollEnCamposInfractor()


        // --- 4. RECUPERAR DATOS SI EL INSPECTOR VOLVIÓ ATRÁS ---
        recuperarDatosUbicacion()

        // --- 5. CONFIGURACIÓN DE AUTO-SCROLLS ---
       /* configurarAutoScroll(binding.etAlturaUbicacion)
        configurarAutoScroll(binding.etDeptoUbicacion)
        configurarAutoScroll(binding.etReferenciaUbicacion)*/

        // --- 6. GESTIÓN DEL TECLADO Y FOCOS ---
        binding.acCalle.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                val texto = binding.acCalle.text.toString()
                
                // 🚀 RESET DE TECLADO AL ENTRAR:
                // Si está vacío o no es una selección confirmada, forzamos letras.
                binding.acCalle.post {
                    val textType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    val phoneType = InputType.TYPE_CLASS_PHONE
                    val currentClass = binding.acCalle.inputType and InputType.TYPE_MASK_CLASS

                    if (texto.isEmpty() || actaViewModel.calleVerificada.isEmpty()) {
                        if (currentClass != InputType.TYPE_CLASS_TEXT) {
                            binding.acCalle.inputType = textType
                        }
                    } else if (actaViewModel.calleVerificada.isNotEmpty() && texto.startsWith(actaViewModel.calleVerificada, ignoreCase = true)) {
                        // Si ya tiene una calle verificada y vuelve el foco, aseguramos teclado numérico
                        if (currentClass != InputType.TYPE_CLASS_PHONE && currentClass != InputType.TYPE_CLASS_NUMBER) {
                            binding.acCalle.inputType = phoneType
                        }
                    }
                    binding.acCalle.setSelection(binding.acCalle.text.length)
                }
            }
        }

        binding.acCalle.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_NEXT) {
                (activity as? MainActivity)?.hideKeyboard()
                binding.acCalle.clearFocus()
                true
            } else false
        }

        //------------------------------------------------
        // Ocultar teclado al tocar fuera de los campos
        binding.scrollUbicacion.setOnTouchListener { _, _ ->
            (activity as? MainActivity)?.hideKeyboard()
            false
        }

        binding.containerUbicacion.setOnClickListener {
            (activity as? MainActivity)?.hideKeyboard()
        }

        // 🚀 CONFIGURACIÓN DEL ICONO DE LIMPIEZA (X) INDEPENDIENTE DEL FOCO
        // Cambiamos a modo CUSTOM para tener control total de la visibilidad
        binding.tilCalle.endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CUSTOM
        binding.tilCalle.setEndIconDrawable(android.R.drawable.ic_menu_close_clear_cancel)
        binding.tilCalle.setEndIconTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#777777")))
        binding.tilCalle.isEndIconVisible = binding.acCalle.text?.isNotEmpty() == true

        binding.tilCalle.setEndIconOnClickListener {
            binding.acCalle.setText("", false)
            actaViewModel.calleVerificada = ""
            actaViewModel.idCalleVerificada = null
            
            // Forzar teclado de texto usando flags del XML
            val textType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            binding.acCalle.inputType = textType
            
            binding.tvCalleDetectada.text = ""
            binding.tvAlturaDetectada.text = ""
            binding.etAlturaUbicacion.setText("")
            
            binding.acCalle.requestFocus()
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.acCalle, InputMethodManager.SHOW_IMPLICIT)
            
            // Ocultar icono tras limpiar
            binding.tilCalle.isEndIconVisible = false
        }




        // 1. Asignar icono directamente desde sistema/recurso
        binding.tilReferenciaUbicacion.endIconDrawable = androidx.core.content.ContextCompat.getDrawable(
            requireContext(),
            android.R.drawable.ic_menu_close_clear_cancel
        )

        // 2. Tintar el icono para garantizar visibilidad
        binding.tilReferenciaUbicacion.setEndIconTintList(
            android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#777777"))
        )

        // 3. Forzar visibilidad
        binding.tilReferenciaUbicacion.isEndIconVisible = true

        binding.tilReferenciaUbicacion.setEndIconOnClickListener {
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(binding.etReferenciaUbicacion.windowToken, 0)
            binding.etReferenciaUbicacion.clearFocus()
        }

        //-------------------------------------
        // ABRE MAPA
        binding.btnExpandirMapa.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val db = AppDatabase.getDatabase(requireContext())
                val ejidoEntity = db.catalogoDao().obtenerEjidoUrbano()
                val coordenadas = ejidoEntity?.coordenadas?.map { GeoPoint(it.lat, it.lng) } ?: emptyList()

                val dialog = MapaCompletoDialogFragment(
                    latitud = latitudActual,
                    longitud = longitudActual,
                    puntosEjido = coordenadas
                ) { lat, lng ->
                    // Al tocar en el mapa grande, actualizamos los datos locales y disparamos reverso
                    latitudActual = lat
                    longitudActual = lng
                    actaViewModel.latitud = lat
                    actaViewModel.longitud = lng
                    
                    actualizarMarcadorMapa(centrar = true)
                    actaViewModel.validarPuntoJurisdiccion(lat, lng)
                    evaluarEjidoUrbanoAutomatico(lat, lng)
                }
                dialog.show(parentFragmentManager, "MapaCompletoDialog")
            }
        }

        // --- 7. BOTÓN SIGUIENTE (CON VALIDACIÓN Y GUARDADO) ---
        binding.btnSiguienteUbicacion.setOnClickListener {
            if (validarCamposUbicacion()) {
                guardarDatosUbicacion()
                
                // Persistencia automática de borrador al avanzar
                lifecycleScope.launch {
                    actaViewModel.guardarActaLocal("BORRADOR_AUTO")
                }

                if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
                    findNavController().navigate(R.id.action_ubicacion_to_procedimiento)
                } else {
                    findNavController().navigate(R.id.action_ubicacion_to_faltas)
                }
            }
        }

        val callback = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Siempre liberamos bloqueo, reseteamos y volvemos a la hoja de ruta
                viewLifecycleOwner.lifecycleScope.launch {
                    actaViewModel.liberarBloqueo()
                    actaViewModel.resetearActa()
                    if (!findNavController().popBackStack(R.id.hojaRutaFragment, false)) {
                        findNavController().navigate(R.id.hojaRutaFragment)
                    }
                }
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)

        // --- BOTÓN PARA REINTENTAR CONEXIÓN DE GPS ---
        binding.btnRefrescarGps.setOnClickListener {
            // Al tocarlo, obligamos a la app a chequear el sensor de nuevo
            obtenerUbicacion()
        }

        // 📍 OBSERVADOR DEL RESULTADO DE GEOCODIFICACIÓN (Forward)
        actaViewModel.resultadoGeocode.observe(viewLifecycleOwner) { body ->
            val res = body?.resultados?.firstOrNull() ?: return@observe
            
            latitudActual = res.lat
            longitudActual = res.lon
            actualizarMarcadorMapa(centrar = true)
            evaluarEjidoUrbanoAutomatico(res.lat, res.lon)
            
            // Actualizamos labels visuales
            binding.tvCalleDetectada.text = actaViewModel.calleVerificada
            binding.tvAlturaDetectada.text = res.altura?.toString() ?: ""
        }

        dibujarEjidoEnMapa()

        // EditTexts
        binding.etAlturaUbicacion.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.etAlturaUbicacion.selectAll()
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }
        binding.etDeptoUbicacion.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.etDeptoUbicacion.selectAll()
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }
        binding.etReferenciaUbicacion.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.etReferenciaUbicacion.selectAll()
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }
    }

    // --- FUNCIONES AUXILIARES DE FLUJO ---

    private fun ejecutarAutoScroll(view: View) {
        view.postDelayed({
            if (_binding == null || !isAdded) return@postDelayed

            // Intentar encontrar el TextInputLayout para incluir el label en el scroll
            val parentInput = (view.parent?.parent as? TextInputLayout) ?: (view.parent as? TextInputLayout) ?: view
            val rect = Rect()
            parentInput.getDrawingRect(rect)

            try {
                binding.scrollUbicacion.offsetDescendantRectToMyCoords(parentInput, rect)
                // Scrolleamos para que el campo quede en la parte superior con un margen generoso (90dp)
                val margin = (90 * resources.displayMetrics.density).toInt()
                val scrollY = (rect.top - margin).coerceAtLeast(0)
                binding.scrollUbicacion.smoothScrollTo(0, scrollY)
            } catch (e: Exception) {
                // Fallback si falla la conversión de coordenadas
            }
        }, 450)
    }

   /* private val refrescarMapaRunnable = Runnable {
        if (!isAdded) return@Runnable
        val inputLiteral = binding.acCalle.text.toString().trim()
        
        if (inputLiteral.isNotEmpty()) {
            // 1. Limpieza inicial: quitamos ruidos de ciudad/provincia
            val calleInput = inputLiteral.split(",")[0]
                .replace(Regex("(?i)chivilcoy|buenos aires|argentina"), "")
                .trim()
            
            // 2. Extraer altura si el usuario la escribió al final (Ej: "Soler 250")
            // Buscamos números al final de la cadena
            val matchAltura = Regex("^(.*?)\\s+(\\d+)$").find(calleInput)
            val calleLimpia = matchAltura?.groups?.get(1)?.value?.trim() ?: calleInput
            val alturaManual = matchAltura?.groups?.get(2)?.value?.trim() ?: ""

            // Sincronizamos con el campo oculto y el label para el ViewModel
            if (alturaManual.isNotEmpty()) {
                binding.etAlturaUbicacion.setText(alturaManual)
            }
            val altura = binding.etAlturaUbicacion.text.toString().trim()

            // 2. Análisis de componentes
            // Mantenemos el guión si viene de un formato "C XX - NOMBRE" para que el Normalizador PHP lo identifique.
            val matchDash = Regex("^([A-Z]\\s*(\\d+))\\s*-\\s*(.*)", RegexOption.IGNORE_CASE).find(calleLimpia)
            val nroCalle = matchDash?.groups?.get(2)?.value
            val calleBase = matchDash?.groups?.get(3)?.value?.trim() 
                ?: calleLimpia.replace(Regex("^(CALLE|AVENIDA|AV\\.|PASAJE|PSJ\\.|DIAGONAL|DIAG\\.)\\s*", RegexOption.IGNORE_CASE), "").trim()

            // 3. Limpieza para el servicio PHP (El Normalizador PHP maneja los guiones)
            val calleProcesada = calleLimpia.replace(Regex("\\s+"), " ").trim()

            val prov = "BUENOS AIRES"
            val depto = "CHIVILCOY"

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val consultas = mutableListOf<String>()
                    
                    // Prioridad 1: Entrada literal (Calle + Altura si existe)
                    consultas.add(calleInput)
                    
                    // Prioridad 2: Calle procesada + altura (del campo o extraída)
                    if (altura.isNotEmpty() && !calleInput.contains(altura)) {
                        consultas.add("$calleProcesada $altura".trim())
                    }
                    
                    // Prioridad 3: Si es numerada, probar "CALLE XX [ALTURA]"
                    if (nroCalle != null) {
                        consultas.add("CALLE $nroCalle $altura".trim())
                    }
                    
                    // Prioridad 4: Solo nombre base + altura
                    if (calleBase != calleLimpia) {
                        consultas.add("$calleBase $altura".trim())
                    }
                    
                    // Prioridad 5: Forzar "CALLE" + nombre base
                    consultas.add("CALLE $calleBase $altura".trim())
                    
                    // Prioridad 6: Rescate - Solo calle base
                    consultas.add(calleBase)

                    var exito = false
                    for (query in consultas.distinct()) {
                        Log.d("GeoDebug", "Intentando geocodificar query: '$query'")
                        val response = RetrofitClient.geoApiService.geocode(
                            direccion = query,
                            provincia = prov,
                            departamento = depto,
                            scope = "local"
                        )

                        if (response.isSuccessful && response.body()?.ok == true && !response.body()?.resultados.isNullOrEmpty()) {
                            val resultado = response.body()?.resultados?.firstOrNull()
                            resultado?.let {
                                latitudActual = it.lat
                                longitudActual = it.lon
                                actualizarMarcadorMapa(centrar = true)
                                evaluarEjidoUrbanoAutomatico(it.lat, it.lon)

                                actaViewModel.latitud = it.lat
                                actaViewModel.longitud = it.lon

                                if (!it.calle.isNullOrBlank()) {
                                    val nombreFinal = it.calle
                                    actaViewModel.calleVerificada = nombreFinal
                                    binding.tvCalleDetectada.text = nombreFinal
                                    binding.tvAlturaDetectada.text = (it.altura ?: altura).toString()
                                }
                                Log.i("GeoDebug", "Éxito con '$query' -> ${it.lat}, ${it.lon}")
                                exito = true
                            }
                            break
                        }
                    }

                    if (!exito) {
                        Log.w("GeoDebug", "No hubo resultados para ninguna variante de: $calleLimpia")
                    }
                } catch (e: Exception) {
                    Log.e("GeoDebug", "Error en geocodificación: ${e.message}")
                }
            }
        }
    }*/

    private val refrescarMapaRunnable = Runnable {
        if (!isAdded) return@Runnable
        val inputLiteral = binding.acCalle.text.toString().trim()
        if (inputLiteral.isEmpty()) return@Runnable
        
        // 🚀 MEJORA: Si no hay foco, no disparamos geocode (el cambio vino de reverso o carga inicial)
        if (!binding.acCalle.hasFocus() && !esCargaInicial) return@Runnable

        // 1. Limpieza y extracción de altura
        val calleInput = inputLiteral.split(",")[0].trim()
        val matchAltura = Regex("^(.*?)\\s+(\\d{1,5})$").find(calleInput)
        val calleLimpia = matchAltura?.groups?.get(1)?.value?.trim() ?: calleInput
        val alturaExtraida = matchAltura?.groups?.get(2)?.value?.trim().orEmpty()

        val alturaActual = binding.etAlturaUbicacion.text.toString().trim()
        if (alturaExtraida.isNotEmpty() && alturaActual != alturaExtraida) {
            binding.etAlturaUbicacion.setText(alturaExtraida)
        }
        val altura = if (alturaExtraida.isNotEmpty()) alturaExtraida else alturaActual

        // 2. Delegamos la búsqueda exhaustiva al ViewModel
        actaViewModel.geocodificarDireccion(calleLimpia, altura)
    }

    private fun configurarSelectoresCascada() {
        // --- PARTIDO ---
        actaViewModel.partidosStrings.observe(viewLifecycleOwner) { partidos ->
            val adapter = crearAdapterLimitado(partidos)
            binding.acPartido.setAdapter(adapter)
            binding.acPartido.dropDownHeight = (200 * resources.displayMetrics.density).toInt()
        }

        binding.acPartido.setOnClickListener {
            binding.acPartido.showDropDown()
        }

        binding.acPartido.setOnItemClickListener { _, _, position, _ ->
            val partidoSeleccionado = actaViewModel.todosLosPartidos.value?.get(position)
            partidoSeleccionado?.let {
                if (actaViewModel.idPartido != it.id) {
                    actaViewModel.idPartido = it.id
                    actaViewModel.partido = it.nombre
                    
                    // Reset Localidad solo si el partido cambió y tiene el foco (interacción manual)
                    if (binding.acPartido.hasFocus()) {
                        binding.acLocalidad.setText("SELECCIONAR...", false)
                        actaViewModel.idLocalidad = null
                        actaViewModel.localidad = ""
                    }
                    
                    actaViewModel.cargarLocalidades(it.id)
                }
            }
        }

        // --- LOCALIDAD ---
        actaViewModel.localidadesStrings.observe(viewLifecycleOwner) { localidades ->
            val adapter = crearAdapterLimitado(localidades)
            binding.acLocalidad.setAdapter(adapter)
            binding.acLocalidad.dropDownHeight = (200 * resources.displayMetrics.density).toInt()
        }

        binding.acLocalidad.setOnClickListener {
            binding.acLocalidad.showDropDown()
        }

        binding.acLocalidad.setOnItemClickListener { _, _, position, _ ->
            val locSeleccionada = actaViewModel.todasLasLocalidades.value?.get(position)
            locSeleccionada?.let {
                actaViewModel.idLocalidad = it.id
                actaViewModel.localidad = it.nombre
            }
        }
    }

    private fun validarCamposUbicacion(): Boolean {
        val calleInput = binding.acCalle.text.toString().trim()
        var altura = binding.etAlturaUbicacion.text.toString().trim()

        // Rescate: Si el usuario tipeó la altura en el mismo campo de calle
        if (altura.isEmpty()) {
            val match = Regex("\\s+(\\d+)(?:,)?").find(calleInput)
            altura = match?.groups?.get(1)?.value ?: ""
            if (altura.isNotEmpty()) {
                binding.etAlturaUbicacion.setText(altura)
                binding.tvAlturaDetectada.text = altura
            }
        }

        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO) {
            val ejidoSeleccionado = binding.rgEjidoUrbano.checkedRadioButtonId
            if (ejidoSeleccionado == -1) {
                Toast.makeText(context, "Por favor, especifique si está DENTRO o FUERA del ejido urbano", Toast.LENGTH_SHORT).show()
                return false
            }
        }

        if (calleInput.isEmpty()) {
            Toast.makeText(context, "Falta ingresar la calle", Toast.LENGTH_SHORT).show()
            binding.acCalle.requestFocus()
            return false
        }
        if (altura.isEmpty()) {
            Toast.makeText(context, "Falta ingresar la altura / Nro", Toast.LENGTH_SHORT).show()
            binding.acCalle.requestFocus()
            return false
        }

        val textoIngresado = binding.acCalle.text.toString().trim()

        if (textoIngresado.isNotEmpty()) {
            val partido = actaViewModel.partido.uppercase()
            val localidad = actaViewModel.localidad.uppercase()

            // 🛡️ VALIDACIÓN ESTRICTA SOLO PARA CHIVILCOY
            if (partido == "CHIVILCOY" && (localidad == "CHIVILCOY" || localidad.isEmpty())) {
                val callesCache = actaViewModel.callesStrings.value ?: emptyList()
                val sugerenciasActuales = actaViewModel.sugerenciasGeo.value?.map { it.calle.uppercase() } ?: emptyList()
                
                // Limpiamos el texto ingresado de la altura para comparar solo calle
                val soloCalleIngresada = textoIngresado.replace(Regex("\\s+\\d+$"), "").trim()
                
                val existeEnCache = callesCache.any { it.equals(soloCalleIngresada, ignoreCase = true) }
                val existeEnSugerencias = sugerenciasActuales.any { it.equals(soloCalleIngresada, ignoreCase = true) }
                
                // 🚀 MEJORA: Si la calle viene del reverso (GPS/MAPA) y coincide con el texto, es válida
                val esDireccionReverso = actaViewModel.calle.equals(soloCalleIngresada, ignoreCase = true)

                // Si no coincide exactamente con nada verificado ni de la lista, lanzamos el error
                if (actaViewModel.calleVerificada.isEmpty() && !existeEnCache && !existeEnSugerencias && !esDireccionReverso) {
                    binding.acCalle.error = "Seleccioná una calle válida de la lista"
                    Toast.makeText(requireContext(), "Calle no oficial. Seleccioná una de la lista.", Toast.LENGTH_SHORT).show()
                    return false
                }
            }
        }
        return true
    }

    private fun guardarDatosUbicacion() {
        val inputLiteral = binding.acCalle.text.toString().trim()
        
        // Si hay una calle verificada, la usamos como base. Si no, limpiamos el literal de la altura al final
        val calleLimpia = if (actaViewModel.calleVerificada.isNotEmpty()) {
            actaViewModel.calleVerificada
        } else {
            inputLiteral.replace(Regex("\\s+\\d+$"), "").trim()
        }

        actaViewModel.calle = calleLimpia
        actaViewModel.altura = binding.etAlturaUbicacion.text.toString().trim().toIntOrNull()
        actaViewModel.latitud = latitudActual
        actaViewModel.longitud = longitudActual
        actaViewModel.ubTieneDetalleAdicional = binding.swDetalleUbicacion.isChecked
        actaViewModel.ubDepto = binding.etDeptoUbicacion.text.toString().trim()
        actaViewModel.ubReferencia = binding.etReferenciaUbicacion.text.toString().trim()
        actaViewModel.ejidoUrbano = when (binding.rgEjidoUrbano.checkedRadioButtonId) {
            R.id.rbEjidoDentro -> 0
            R.id.rbEjidoFuera -> 1
            else -> -1
        }
    }

    private fun recuperarDatosUbicacion() {
        binding.acPartido.setText(actaViewModel.partido, false)
        binding.acLocalidad.setText(actaViewModel.localidad, false)
        
        val alturaVal = when (val alt = actaViewModel.altura) {
            null, 0 -> ""
            else -> alt.toString()
        }

        // Si tenemos calleVerificada, usamos el formato "Calle Altura" consolidado
        val textoCalle = if (actaViewModel.calleVerificada.isNotEmpty()) {
            actaViewModel.calleVerificada
        } else {
            actaViewModel.calle
        }

        val calleConAltura = if (textoCalle.isNotEmpty() && alturaVal.isNotBlank()) {
            "$textoCalle $alturaVal"
        } else {
            textoCalle
        }

        binding.acCalle.setText(calleConAltura, false)
        binding.tilCalle.isEndIconVisible = textoCalle.isNotEmpty()
        
        // Actualizamos desglose visual
        binding.tvCalleDetectada.text = textoCalle
        binding.tvLocalidadDetectada.text = actaViewModel.localidad
        binding.tvProvinciaDetectada.text = actaViewModel.provincia

        binding.etAlturaUbicacion.setText(alturaVal)
        binding.tvAlturaDetectada.text = alturaVal

        // 🚀 RESTAURACIÓN DE ESTADO VERIFICADO (Verde) AL VOLVER
        // Si hay ID de calle o calleVerificada no vacía, marcamos como verificado
        if (actaViewModel.idCalleVerificada != null || actaViewModel.calleVerificada.isNotEmpty()) {
            val verdeOk = android.graphics.Color.parseColor("#00a65a")
            binding.tilCalle.setStartIconTintList(android.content.res.ColorStateList.valueOf(verdeOk))
            binding.tilCalle.boxStrokeColor = verdeOk
            binding.acCalle.inputType = android.text.InputType.TYPE_CLASS_PHONE
        } else {
            // Reset por defecto si no está verificado
            binding.tilCalle.setStartIconTintList(null)
            // binding.tilCalle.boxStrokeColor = android.graphics.Color.LTGRAY // Opcional: reset color original
            binding.acCalle.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }

        val esOperativo = actaViewModel.esOperativo
        binding.swOperativo.isChecked = esOperativo
        if (esOperativo) {
            binding.tvEstadOperativo.text = "Sí"
            binding.tvEstadOperativo.setTextColor(Color.parseColor("#33BB66"))
        } else {
            binding.tvEstadOperativo.text = "No"
            binding.tvEstadOperativo.setTextColor(Color.parseColor("#777777"))
        }

        val tieneDetalle = actaViewModel.ubTieneDetalleAdicional ?: false
        binding.swDetalleUbicacion.isChecked = tieneDetalle
        binding.layoutCamposDetalleUbicacion.visibility = if (tieneDetalle) View.VISIBLE else View.GONE

        if (tieneDetalle) {
            binding.tvEstadoDetalle.text = "Sí"
            binding.tvEstadoDetalle.setTextColor(Color.parseColor("#33BB66"))
        } else {
            binding.tvEstadoDetalle.text = "No"
            binding.tvEstadoDetalle.setTextColor(Color.parseColor("#777777"))
        }

        binding.etDeptoUbicacion.setText(actaViewModel.ubDepto)
        binding.etReferenciaUbicacion.setText(actaViewModel.ubReferencia)

        when (actaViewModel.ejidoUrbano) {
            0 -> binding.rgEjidoUrbano.check(R.id.rbEjidoDentro)
            1 -> binding.rgEjidoUrbano.check(R.id.rbEjidoFuera)
            else -> binding.rgEjidoUrbano.clearCheck()
        }
    }

    private fun configurarAutoScroll(view: View) {
        view.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.scrollUbicacion.postDelayed({
                    binding.scrollUbicacion.smoothScrollTo(0, v.top - 50)
                }, 300)
            }
        }
    }

    // --- LÓGICA DEL MAPA Y GPS (Limpiado y Adaptado a OpenStreetMap) ---
    private var marcadorUbicacionGps: org.osmdroid.views.overlay.Marker? = null

    private fun actualizarMarcadorMapa(centrar: Boolean = true) {
        val mapa = openStreetMap ?: return

        if (latitudActual != 0.0 && longitudActual != 0.0) {
            val puntoGps = GeoPoint(latitudActual, longitudActual)

            // 1. Si ya existe el marcador, lo eliminamos antes de re-crearlo
            marcadorUbicacionGps?.let { mapa.overlays.remove(it) }

            // 2. Creamos el pin nativo fijado en las coordenadas seleccionadas
            marcadorUbicacionGps = org.osmdroid.views.overlay.Marker(mapa).apply {
                position = puntoGps
                setAnchor(
                    org.osmdroid.views.overlay.Marker.ANCHOR_CENTER,
                    org.osmdroid.views.overlay.Marker.ANCHOR_BOTTOM
                )
                // Consumimos el evento de clic y devolvemos 'true' para evitar que abra la ventana flotante
                setOnMarkerClickListener { _, _ -> true }
            }

            mapa.overlays.add(marcadorUbicacionGps)

            // 3. Centramos el mapa solo si se solicita (ej: al cargar o detectar GPS inicial)
            if (centrar) {
                mapa.controller.setZoom(16.5)
                mapa.controller.setCenter(puntoGps)
            }

            mapa.post { mapa.invalidate() }
        }
    }

    override fun onResume() {
        super.onResume()
        openStreetMap?.onResume()

        // 🚀 Solo si es un acta NUEVA y no estamos en medio de una carga
        if (latitudActual == 0.0 && longitudActual == 0.0 && actaViewModel.cargandoGeo.value == false) {
            if (::fusedLocationClient.isInitialized) {
                obtenerUbicacion()
            }
        }
    }

    override fun onPause() {
        // 🚀 Apagamos el GPS de forma segura usando la referencia guardada
        if (::fusedLocationClient.isInitialized && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback!!)
            locationCallback = null
        }

        openStreetMap?.onPause()
        super.onPause()
    }

    private fun obtenerUbicacion() {
        // 1. Chequeo de permisos
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }

        // 2. Chequeo de interruptor físico
        if (!isGpsEncendido()) {
            binding.tvGpsStatus.text = "⚠️ EL GPS DEL DISPOSITIVO ESTÁ APAGADO"
            binding.tvGpsStatus.setTextColor(Color.parseColor("#FF3333"))
            return
        }

        // 3. Feedback visual de búsqueda
        if (latitudActual == 0.0) {
            binding.tvGpsStatus.text = "🔄 BUSCANDO SEÑAL DE GPS..."
            binding.tvGpsStatus.setTextColor(Color.parseColor("#FF9800"))
        }

        // 4. Intento con la última ubicación conocida
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null && (System.currentTimeMillis() - location.time) < 30000) {
                // Ubicación fresca encontrada de inmediato
                aplicarUbicacionDetectada(location.latitude, location.longitude, "📍 UBICACIÓN VERIFICADA ✅")
            } else {
                // No hay ubicación fresca: iniciamos búsqueda activa en tiempo real
                val locationRequest = com.google.android.gms.location.LocationRequest.Builder(
                    com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY, 2000
                ).setMinUpdateIntervalMillis(1000).build()

                locationCallback = object : com.google.android.gms.location.LocationCallback() {
                    override fun onLocationResult(locationResult: com.google.android.gms.location.LocationResult) {
                        if (_binding == null) return
                        val lastLoc = locationResult.lastLocation ?: return

                        // Ubicación encontrada tras la búsqueda activa
                        aplicarUbicacionDetectada(lastLoc.latitude, lastLoc.longitude, "📍 UBICACIÓN EN TIEMPO REAL ✅")

                        // Apagamos el buscador para cuidar la batería
                        fusedLocationClient.removeLocationUpdates(this)
                        locationCallback = null
                    }
                }

                fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback!!, android.os.Looper.getMainLooper())
            }
        }
    }

    /**
     * Función auxiliar interna para no repetir las mismas 5 líneas de asignación
     */
    private fun aplicarUbicacionDetectada(lat: Double, lng: Double, mensajeEstado: String) {
        if (_binding == null) return
        
        // Evitamos procesar la misma ubicación si ya está cargada en la UI local
        if (latitudActual == lat && longitudActual == lng) return

        latitudActual = lat
        longitudActual = lng

        // Validamos jurisdicción con el servidor PHP (Entrada única para reverso y validación)
        // El ViewModel se encargará de actualizar sus propias variables latitud/longitud.
        actaViewModel.validarPuntoJurisdiccion(lat, lng)

        binding.tvGpsStatus.text = mensajeEstado
        binding.tvGpsStatus.setTextColor(Color.parseColor("#33BB66"))

        actualizarMarcadorMapa(centrar = true)
        evaluarEjidoUrbanoAutomatico(lat, lng)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // 🚀 Limpieza total para evitar fugas y crashes en callbacks tardíos
        if (::fusedLocationClient.isInitialized && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback!!)
            locationCallback = null
        }
        openStreetMap = null
        _binding = null
    }

    private fun crearAdapterLimitado(lista: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(
            requireContext(),
            R.layout.item_dropdown,
            lista.toMutableList()
        ) {
            private val listaOriginal = ArrayList(lista)

            override fun getFilter(): Filter {
                return object : Filter() {
                    override fun performFiltering(constraint: CharSequence?): FilterResults {
                        val results = FilterResults()
                        val query = constraint?.toString()?.trim()?.lowercase() ?: ""

                        val listaFiltrada = if (query.isEmpty()) {
                            listaOriginal
                        } else {
                            listaOriginal.filter {
                                it.lowercase().contains(query)
                            }
                        }

                        results.values = listaFiltrada
                        results.count = listaFiltrada.size
                        return results
                    }

                    @Suppress("UNCHECKED_CAST")
                    override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                        clear()
                        if (results != null && results.count > 0) {
                            addAll(results.values as List<String>)
                            notifyDataSetChanged()
                        } else {
                            notifyDataSetInvalidated()
                        }
                    }
                }
            }
        }
    }

    private fun isGpsEncendido(): Boolean {
        val locationManager = requireContext().getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        // Verifica si el GPS satelital o la ubicación por red/redes móviles están activos
        return locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
    }

    private fun dibujarEjidoEnMapa() {
        viewLifecycleOwner.lifecycleScope.launch {
            if (_binding == null) return@launch
            val db = AppDatabase.getDatabase(requireContext())
            val ejidoEntity = db.catalogoDao().obtenerEjidoUrbano()
            val coordenadas = ejidoEntity?.coordenadas ?: return@launch

            if (coordenadas.size >= 3) {
                openStreetMap?.let { mapa ->
                    if (_binding == null) return@let
                    val puntosGeo = coordenadas.map { GeoPoint(it.lat, it.lng) }

                    val poligonoEjido = org.osmdroid.views.overlay.Polygon(mapa).apply {
                        points = puntosGeo
                        fillPaint.color = android.graphics.Color.argb(50, 46, 125, 50)
                        outlinePaint.color = android.graphics.Color.parseColor("#2E7D32")
                        outlinePaint.strokeWidth = 4f
                        setOnClickListener { _, _, _ -> false }
                    }

                    mapa.overlays.removeAll { it is org.osmdroid.views.overlay.Polygon }
                    mapa.overlays.add(0, poligonoEjido)
                    mapa.invalidate()
                }
            }
        }
    }

    private fun evaluarEjidoUrbanoAutomatico(lat: Double, lng: Double) {
        if (lat == 0.0 && lng == 0.0) return

        viewLifecycleOwner.lifecycleScope.launch {
            if (_binding == null) return@launch
            // Obtenemos el ejido almacenado en la DB local
            val dbLocal = AppDatabase.getDatabase(requireContext())
            val ejidoEntity = dbLocal.catalogoDao().obtenerEjidoUrbano()
            val coordenadas = ejidoEntity?.coordenadas ?: emptyList<Coordenada>()

            if (coordenadas.isNotEmpty() && _binding != null) {
                val estaDentro = GeoUtils.estaDentroDelEjido(lat, lng, coordenadas)

                if (estaDentro) {
                    binding.rgEjidoUrbano.check(R.id.rbEjidoDentro)
                    actaViewModel.ejidoUrbano = 0
                } else {
                    binding.rgEjidoUrbano.check(R.id.rbEjidoFuera)
                    actaViewModel.ejidoUrbano = 1
                }
            }
        }
    }

    private fun configurarMapa() {
        // 🚀 Inhabilitamos gestos táctiles (zoom y arrastre)
        binding.mapView.setMultiTouchControls(false)
        binding.mapView.setOnTouchListener { _, _ -> true } // Consume los toques para que no se mueva

        // Fijamos el nivel de zoom predeterminado (ej: 16f)
        binding.mapView.controller.setZoom(16.0)
    }


    private fun cargarDatosUbicacionDesdeViewModel() {
        // 🛡️ Si es una acta nueva y no hay datos de calle, cargamos los defaults de Chivilcoy
        if (actaViewModel.esNuevaActa && actaViewModel.calle.isEmpty()) {
            binding.acPartido.setText(actaViewModel.partido, false)
            binding.acLocalidad.setText(actaViewModel.localidad, false)
            return
        }

        try {
            // 0. Partido y Localidad
            binding.acPartido.setText(actaViewModel.partido ?: "", false)
            binding.acLocalidad.setText(actaViewModel.localidad ?: "", false)

            // Actualizamos desglose visual
            binding.tvLocalidadDetectada.text = actaViewModel.localidad
            binding.tvProvinciaDetectada.text = actaViewModel.provincia

            // 1. Calle segura (Evita crash si calle viene nula)
            val calleSegura = actaViewModel.calle ?: ""
            if (calleSegura.isNotEmpty()) {
                val alturaVal = when (val alt = actaViewModel.altura) {
                    null, 0 -> ""
                    else -> alt.toString()
                }
                val calleConAltura = if (alturaVal.isNotBlank()) "$calleSegura $alturaVal" else calleSegura
                val fullDir = "$calleConAltura" //, ${actaViewModel.localidad}, ${actaViewModel.provincia}".uppercase()

                binding.acCalle.setText(fullDir, false) // 'false' evita que se abra el desplegable de sugerencias
                binding.tilCalle.isEndIconVisible = true
                binding.tvCalleDetectada.text = calleSegura
            }

            // 2. Altura segura (Conversión limpia a String)
            val alturaTexto = when (val alt = actaViewModel.altura) {
                null, 0 -> ""
                else -> alt.toString()
            }
            binding.etAlturaUbicacion.setText(alturaTexto)

            // 3. Ejido Urbano (Validación segura de los radio buttons)
            when (actaViewModel.ejidoUrbano) {
                0 -> binding.rgEjidoUrbano.check(R.id.rbEjidoDentro)
                1 -> binding.rgEjidoUrbano.check(R.id.rbEjidoFuera)
                else -> binding.rgEjidoUrbano.clearCheck()
            }

            // 4. Detalles adicionales
            val deptoSeguro = actaViewModel.ubDepto ?: ""
            val refSegura = actaViewModel.ubReferencia ?: ""

            binding.etDeptoUbicacion.setText(deptoSeguro)
            binding.etReferenciaUbicacion.setText(refSegura)

            // 5. Switch de detalles
            val tieneDetalles = actaViewModel.ubTieneDetalleAdicional ||
                    deptoSeguro.isNotEmpty() ||
                    refSegura.isNotEmpty()

            binding.swDetalleUbicacion.isChecked = tieneDetalles

        } catch (e: Exception) {
            android.util.Log.e("UBICACION_FRAGMENT", "Error al cargar datos desde ViewModel: ${e.message}")
        }
    }
}