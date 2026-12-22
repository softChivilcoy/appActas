package com.chivilcoyactas

import android.graphics.Rect
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.os.Bundle
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.lifecycle.lifecycleScope
import com.chivilcoyactas.databinding.FragmentInfractorBinding
import com.chivilcoyactas.databinding.ItemDatosVinculoBinding
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import android.util.Log
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Filter
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import kotlinx.coroutines.launch
import androidx.core.view.isVisible
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.textfield.TextInputLayout
import com.chivilcoyactas.net.CalleSugerencia
import android.content.Context
import android.text.InputType
import android.view.inputmethod.InputMethodManager

class InfractorFragment : Fragment() {

    private val actaViewModel: ActaViewModel by activityViewModels()

    private var _binding: FragmentInfractorBinding? = null
    private val binding get() = _binding!!

    private val barcodeLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents == null) {
            Toast.makeText(requireContext(), "Escaneo cancelado", Toast.LENGTH_LONG).show()
        } else {
            activeScanningBinding?.let { binding ->
                parsearDatosDNI(result.contents, binding)
            }
        }
    }

    private var activeScanningBinding: ItemDatosVinculoBinding? = null

    // 🚀 NUEVOS TRACKERS PARA BÚSQUEDA DE CALLE DINÁMICA
    private var currentCalleEditText: com.google.android.material.textfield.MaterialAutoCompleteTextView? = null
    private var currentCalleBinding: ItemDatosVinculoBinding? = null

    // 🚀 CACHÉ DE CATÁLOGOS PARA EVITAR DEMORAS EN UI
    private var listaCallesCached: List<String>? = null
    private var listaPaisesCached: List<String>? = null
    private var listaProvinciasCached: List<String>? = null

    // Guarda la calle confirmada del último ítem seleccionado del desplegable
    private var calleVerificadaInterna: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInfractorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Forzar scroll al inicio al entrar/volver
        binding.scrollInfractor.post { binding.scrollInfractor.scrollTo(0, 0) }

        (activity as? MainActivity)?.actualizarProgreso(3)

        // Reset inicial de foco para hardware 3nStar
        binding.rootInfractor.requestFocus()

        // 1. Ajuste automático del ScrollView según la altura REAL del teclado
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollInfractor) { v, insets ->
            val keyboardHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val density = resources.displayMetrics.density
            val bottomPadding = if (keyboardHeight > 0) keyboardHeight + (32 * density).toInt() else (20 * density).toInt()
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottomPadding)
            insets
        }

        // Ajustar el ancho de los 3 chips para que sean iguales dividiendo el espacio disponible
        binding.chipGroupEstado.post {
            val spacing = (8 * resources.displayMetrics.density).toInt()
            val totalSpacing = spacing * 2 // 2 espacios entre 3 chips
            val anchoDisponible = binding.chipGroupEstado.width - binding.chipGroupEstado.paddingLeft - binding.chipGroupEstado.paddingRight - totalSpacing
            val anchoPorChip = anchoDisponible / 3

            binding.chipAportaDatos.width = anchoPorChip
            binding.chipSeNiega.width = anchoPorChip
            binding.chipNoEsta.width = anchoPorChip
        }

        // 🚀 PRECARGA DE CATÁLOGOS OPTIMIZADA DESDE VIEWMODEL
        actaViewModel.callesStrings.observe(viewLifecycleOwner) { lista ->
            listaCallesCached = lista
        }

        actaViewModel.paisesStrings.observe(viewLifecycleOwner) { lista ->
            listaPaisesCached = lista
        }

        actaViewModel.provinciasStrings.observe(viewLifecycleOwner) { lista ->
            listaProvinciasCached = lista
        }

        actaViewModel.partidosStrings.observe(viewLifecycleOwner) { lista ->
            // Cache de partidos si es necesario
        }

        actaViewModel.localidadesStrings.observe(viewLifecycleOwner) { lista ->
            // Cache de localidades si es necesario
        }

        actaViewModel.todosLosRolesInvolucrado.observe(viewLifecycleOwner) { roles ->
            renderizarVinculosChips(roles)
        }

        // 🚀 OBSERVADOR PARA BÚSQUEDA DE CALLES GEO (PHP)
        actaViewModel.sugerenciasGeo.observe(viewLifecycleOwner) { sugerencias ->
            val activeEt = currentCalleEditText ?: return@observe
            val activeBinding = currentCalleBinding ?: return@observe

            val textoActual = activeEt.text?.toString().orEmpty()
            val calleActualSinUbicacion = textoActual
                .substringBefore(",")
                .replace(Regex("\\s+\\d+$"), "")
                .trim()

            // Recuperar la calle verificada específica de este EditText
            val geoVerificado = activeEt.tag as? ActaViewModel.DomicilioVerificadoGeo
            val verificadaEt = geoVerificado?.calle ?: ""

            if (verificadaEt.isNotEmpty() &&
                calleActualSinUbicacion.equals(verificadaEt, ignoreCase = true)
            ) {
                activeEt.dismissDropDown()
                return@observe
            }

            val filtradas = sugerencias?.filter { !it.calle.isNullOrBlank() } ?: emptyList()
            if (filtradas.isEmpty()) {
                activeEt.dismissDropDown()
                return@observe
            }

            val adapter = object : ArrayAdapter<com.chivilcoyactas.net.CalleSugerencia>(
                requireContext(),
                R.layout.item_sugerencia_geo,
                filtradas
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView ?: LayoutInflater.from(context)
                        .inflate(R.layout.item_sugerencia_geo, parent, false)
                    
                    val item = getItem(position)
                    val tvCalle = view.findViewById<android.widget.TextView>(R.id.tvCalleNombre)
                    val tvDetalle = view.findViewById<android.widget.TextView>(R.id.tvCalleDetalle)

                    if (item != null) {
                        // Línea 1: La calle. Si el usuario ya puso altura en el AC, la mostramos.
                        val queryActual = activeEt.text.toString()
                        val alturaEnQuery = Regex("\\d+$").find(queryActual)?.value ?: ""
                        tvCalle.text = if (alturaEnQuery.isNotEmpty()) "${item.calle} $alturaEnQuery" else item.calle

                        // Línea 2: Solo Localidad, Provincia (desglosado desde el texto completo)
                       // val textoSucio = item.texto ?: ""
                        //tvDetalle.text = if (textoSucio.contains(", ")) textoSucio.substringAfter(", ") else item.zona ?: ""

                        val ubicacionDirecta = listOfNotNull(
                            item.localidadNombre?.takeIf { it.isNotBlank() },
                            item.provinciaNombre?.takeIf { it.isNotBlank() }
                        ).joinToString(", ")

                        tvDetalle.text = if (ubicacionDirecta.isNotEmpty()) {
                            ubicacionDirecta
                        } else {
                            item.texto?.substringAfter(", ")?.trim().orEmpty()
                        }
                    }

                    return view
                }

                override fun getFilter(): Filter {
                    return object : Filter() {
                        override fun performFiltering(constraint: CharSequence?): FilterResults {
                            val results = FilterResults()
                            results.values = filtradas
                            results.count = filtradas.size
                            return results
                        }
                        override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                            notifyDataSetChanged()
                        }
                        override fun convertResultToString(resultValue: Any?): CharSequence {
                            val item = resultValue as? com.chivilcoyactas.net.CalleSugerencia
                            val queryActual = activeEt.text.toString()
                            val alturaEnQuery = Regex("\\d+$").find(queryActual)?.value ?: ""
                            return if (alturaEnQuery.isNotEmpty()) "${item?.calle} $alturaEnQuery" else item?.calle ?: ""
                        }
                    }
                }
            }

            activeEt.setAdapter(adapter)
            activeEt.setDropDownAnchor(activeBinding.tilUbicacion.id)
            activeEt.dropDownHeight = ViewGroup.LayoutParams.WRAP_CONTENT
            activeEt.dropDownVerticalOffset = (10 * resources.displayMetrics.density).toInt()

            if (activeEt.hasFocus() && !activeEt.isPerformingCompletion) {
                activeEt.showDropDown()
            }
        }

        binding.layoutVinculo.isVisible = true
        // renderizarVinculosChips() // Se llama ahora vía observer de LiveData

        // 2. Respuesta del Infractor
        binding.chipGroupEstado.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener

            val esInspeccion = actaViewModel.tipoFormulario == TipoFormulario.INSPECCION

            //if (checkedId == binding.apSiDatos.id) {
            if (checkedId == R.id.chipAportaDatos) {
                binding.layoutVinculo.isVisible = true
                binding.containerFormulariosDinamicos.isVisible = true
                binding.tilObservaciones.isVisible = false
            } else if (checkedId == R.id.chipSeNiega || checkedId == R.id.chipNoEsta) {
                binding.layoutVinculo.isVisible = false
                binding.containerFormulariosDinamicos.isVisible = false
                binding.tilObservaciones.isVisible = true

                // Hacer foco en el EditText interno de tilObservaciones
                binding.etObservaciones.requestFocus()
                (activity as? MainActivity)?.mostrarTeclado(binding.etObservaciones)
            }
        }

        binding.etObservaciones.setOnFocusChangeListener { view, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(view)
                view.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                view.setBackgroundResource(0)
            }
        }
        

        binding.btnVolver.setOnClickListener {
            if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
                findNavController().navigate(R.id.action_infractor_to_procedimiento_VUELTA)
            } else {
                findNavController().navigate(R.id.action_infractor_to_faltas_VUELTA)
            }
        }

        binding.btnSiguiente.setOnClickListener {
            //val opcionSeleccionada = binding.chipGroupEstado.checkedChipId
            val opcionSeleccionada = binding.chipGroupEstado.checkedChipId

            //if (opcionSeleccionada == -1) {
            if (opcionSeleccionada == View.NO_ID) { // Equivalente a == -1
                Toast.makeText(context, "Por favor, seleccione una condición del infractor", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            //if (opcionSeleccionada == binding.apSiDatos.id) {
            if (opcionSeleccionada == R.id.chipAportaDatos) {
                if (binding.containerFormulariosDinamicos.childCount == 0) {
                    Toast.makeText(context, "Debe seleccionar al menos un vínculo", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                // Validar cada formulario dinámico
                for (i in 0 until binding.containerFormulariosDinamicos.childCount) {
                    val view = binding.containerFormulariosDinamicos.getChildAt(i)
                    val item = ItemDatosVinculoBinding.bind(view)
                    if (item.etNombre.text.isNullOrBlank()) {
                        item.etNombre.error = "Campo Obligatorio"
                        item.etNombre.requestFocus()
                        return@setOnClickListener
                    }
                    if (item.etUbicacion.text.isNullOrBlank()) {
                        item.etUbicacion.error = "Debe ingresar una dirección"
                        item.etUbicacion.requestFocus()
                        return@setOnClickListener
                    }
                    // Se elimina la validación obligatoria de etDni
                }
            }

            //if (opcionSeleccionada == binding.apNoDatos.id || opcionSeleccionada == binding.apNoIdentifica.id) {
            if (opcionSeleccionada == R.id.chipSeNiega || opcionSeleccionada == R.id.chipNoEsta) {
                if (binding.etObservaciones.text.isNullOrBlank()) {
                    binding.etObservaciones.error = "Debe justificar el motivo de la falta de datos"
                    return@setOnClickListener
                }
            }

            guardarDatosEnCaja()

            // Persistencia automática de borrador al avanzar
            lifecycleScope.launch {
                actaViewModel.guardarActaLocal("BORRADOR_AUTO")
            }

            if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
                (activity as? MainActivity)?.actualizarProgreso(4)
                findNavController().navigate(R.id.action_infractor_to_faltas_inspeccion)
            } else {
                findNavController().navigate(R.id.action_infractor_to_vehiculo)
            }
        }

        binding.scrollInfractor.setOnTouchListener { _, _ ->
            (activity as? MainActivity)?.hideKeyboard()
            binding.rootInfractor.requestFocus()
            false
        }

        cargarDatosDeCaja()
    }

    private fun cargarDatosDeCaja() {
        when (actaViewModel.niegaDatos) {
            0 -> {
                binding.chipGroupEstado.check(R.id.chipAportaDatos)
                binding.layoutVinculo.isVisible = true
                binding.containerFormulariosDinamicos.isVisible = true
                binding.tilObservaciones.isVisible = false
            }
            1 -> {
                binding.chipGroupEstado.check(R.id.chipSeNiega)
                binding.layoutVinculo.isVisible = false
                binding.containerFormulariosDinamicos.isVisible = false
                binding.tilObservaciones.isVisible = true
            }
            2 -> {
                binding.chipGroupEstado.check(R.id.chipNoEsta)
                binding.layoutVinculo.isVisible = false
                binding.containerFormulariosDinamicos.isVisible = false
                binding.tilObservaciones.isVisible = true
            }
            else -> {
                binding.chipGroupEstado.clearCheck()
                binding.layoutVinculo.isVisible = false
                binding.containerFormulariosDinamicos.isVisible = false
                binding.tilObservaciones.isVisible = false
            }
        }

        binding.etObservaciones.setText(actaViewModel.motivoDatos)

        // 🚀 MIGRACIÓN PARA MODO TRÁNSITO
        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO &&
            actaViewModel.datosPersonasVinculadas.isEmpty() &&
            actaViewModel.ApellidoNombreInfractor.isNotBlank()
        ) {
            val persona = PersonaVinculada(
                nombre = actaViewModel.ApellidoNombreInfractor,
                dni = actaViewModel.dniInfractor,
                tieneLicencia = actaViewModel.tieneLicencia,
                nroLicencia = actaViewModel.nroLicencia,
                calle = actaViewModel.calleInfractor,
                altura = actaViewModel.alturaInfractor,
                provincia = actaViewModel.provinciaInfractor,
                partido = actaViewModel.partidoInfractor,
                localidad = actaViewModel.localidadInfractor,
                cp = actaViewModel.cpInfractor,
                idPais = actaViewModel.idPaisInfractor,
                idProvincia = actaViewModel.idProvinciaInfractor,
                idPartido = actaViewModel.idPartidoInfractor,
                idLocalidad = actaViewModel.idLocalidadInfractor,
                tipoVinculo = "INFRACTOR"
            )

            actaViewModel.datosPersonasVinculadas["INFRACTOR"] = persona
            if (!actaViewModel.vinculoLugar.contains("INFRACTOR", ignoreCase = true)) {
                actaViewModel.vinculoLugar = if (actaViewModel.vinculoLugar.isEmpty()) "INFRACTOR" else "${actaViewModel.vinculoLugar}, INFRACTOR"
            }
        }
    }

    private fun renderizarVinculosChips(roles: List<TipoRolInvolucradoEntity>) {
        val seleccionadosPreviamente = actaViewModel.vinculoLugar.split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        binding.containerVinculos.removeAllViews()
        // No borramos los formularios aquí si ya existen para evitar parpadeos, 
        // pero la lógica de abajo se encarga de sincronizar.

        val density = resources.displayMetrics.density
        val marginHorizontal = (4 * density).toInt()
        val marginVertical = (4 * density).toInt()

        roles.forEach { rolEntity ->
            val opcion = rolEntity.codigo
            
            val button = com.google.android.material.button.MaterialButton(
                requireContext(),
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = opcion
                isCheckable = true
                isAllCaps = false
                textSize = 12f
                cornerRadius = (12 * density).toInt()
                
                // Apariencia compacta
                minHeight = 0
                minWidth = 0
                val verticalInset = (4 * density).toInt()
                insetTop = verticalInset
                insetBottom = verticalInset
                setPaddingRelative((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())

                isSingleLine = false
                maxLines = 2
                gravity = android.view.Gravity.CENTER
                
                isChecked = seleccionadosPreviamente.contains(opcion.lowercase())
            }

            // Si ya venía marcado (al volver de otra pantalla), asegurar que el formulario exista
            if (button.isChecked) {
                if (binding.containerFormulariosDinamicos.findViewWithTag<View>(opcion) == null) {
                    agregarFormularioPersona(rolEntity, scrollAndFocus = false)
                }
            }

            button.addOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    if (binding.containerFormulariosDinamicos.findViewWithTag<View>(opcion) == null) {
                        agregarFormularioPersona(rolEntity, scrollAndFocus = true)
                    }
                } else {
                    eliminarFormularioPersona(rolEntity)
                }
            }

            // Configuración de LayoutParams para el GridLayout (2 columnas)
            val params = androidx.gridlayout.widget.GridLayout.LayoutParams(
                androidx.gridlayout.widget.GridLayout.spec(androidx.gridlayout.widget.GridLayout.UNDEFINED, androidx.gridlayout.widget.GridLayout.FILL),
                androidx.gridlayout.widget.GridLayout.spec(androidx.gridlayout.widget.GridLayout.UNDEFINED, androidx.gridlayout.widget.GridLayout.FILL, 1f)
            )
            params.width = 0
            params.height = androidx.gridlayout.widget.GridLayout.LayoutParams.WRAP_CONTENT
            params.setMargins(marginHorizontal, marginVertical, marginHorizontal, marginVertical)
            button.layoutParams = params

            binding.containerVinculos.addView(button)
        }
    }

    private fun agregarFormularioPersona(rol: TipoRolInvolucradoEntity, scrollAndFocus: Boolean = false) {
        val rolNombre = rol.codigo
        val itemBinding = ItemDatosVinculoBinding.inflate(layoutInflater, binding.containerFormulariosDinamicos, false)
        val view = itemBinding.root
        view.tag = rolNombre

        itemBinding.tvTituloFormulario.text = "DATOS DEL ${rolNombre.uppercase()}"

        val datos = actaViewModel.datosPersonasVinculadas.entries.find { 
            it.key.lowercase() == rolNombre.lowercase() 
        }?.value ?: PersonaVinculada()
        
        setupLogicaFormularioDinamico(itemBinding, datos, rol)

        binding.containerFormulariosDinamicos.addView(view)

        if (scrollAndFocus) {
            view.post {
                ejecutarAutoScroll(itemBinding.tvTituloFormulario)

                itemBinding.etNombre.requestFocus()
                (activity as? MainActivity)?.mostrarTeclado(itemBinding.etNombre)
            }
        }
    }

    private fun eliminarFormularioPersona(rol: TipoRolInvolucradoEntity) {
        val view = binding.containerFormulariosDinamicos.findViewWithTag<View>(rol.codigo)
        if (view != null) {
            binding.containerFormulariosDinamicos.removeView(view)
        }
        // Eliminar del mapa usando búsqueda insensible a mayúsculas
        val keyToRemove = actaViewModel.datosPersonasVinculadas.keys.find { it.lowercase() == rol.codigo.lowercase() }
        if (keyToRemove != null) {
            actaViewModel.datosPersonasVinculadas.remove(keyToRemove)
        }
    }

    private fun setupLogicaFormularioDinamico(item: ItemDatosVinculoBinding, datos: PersonaVinculada, rol: TipoRolInvolucradoEntity) {
        item.etNombre.setText(datos.nombre)
        item.etDni.setText(datos.dni)
        
        // Carga inicial de etiquetas de domicilio
        item.etCalle.text = datos.calle
        item.etAltura.text = datos.altura
        item.etLocalidad.text = datos.localidad
        item.etProvincia.text = datos.provincia

        val calleConAltura = if (datos.altura.isNotBlank()) "${datos.calle} ${datos.altura}" else datos.calle
        val domicilioCompleto = if (datos.calle.isNotEmpty()) {
            "$calleConAltura, ${datos.localidad}, ${datos.provincia}".uppercase()
        } else ""
        
        item.etUbicacion.setText(domicilioCompleto, false)
        item.etAlturaInput.setText(datos.altura)

        // 🚀 RESTAURACIÓN DE ESTADO VERIFICADO (Verde) AL VOLVER
        val geoCacheado = actaViewModel.domiciliosVerificadosGeo[rol.codigo]
        if (geoCacheado != null && datos.calle.isNotBlank()) {
            item.etUbicacion.tag = geoCacheado
            val verdeOk = android.graphics.Color.parseColor("#00a65a")
            item.tilUbicacion.setStartIconTintList(android.content.res.ColorStateList.valueOf(verdeOk))
            item.tilUbicacion.boxStrokeColor = verdeOk
            
            // Si hay altura, asegurar teclado numérico
            if (datos.altura.isNotBlank()) {
                item.etUbicacion.inputType = android.text.InputType.TYPE_CLASS_PHONE
            }
        }
        
        val provInicial = datos.provincia.ifEmpty { "BUENOS AIRES" }
        val locInicial = datos.localidad.ifEmpty { "CHIVILCOY" }
        
        item.autoCompleteProvincia.setText(provInicial, false)
        item.autoCompleteProvincia.tag = datos.idProvincia ?: (if (provInicial == "BUENOS AIRES") 2 else null)
        item.autoCompletePais.setText(datos.pais.ifEmpty { "ARGENTINA" }, false)
        item.autoCompletePais.tag = datos.idPais ?: 32
        
        item.autoCompletePartido.setText(datos.partido.ifEmpty { "CHIVILCOY" }, false)
        item.autoCompletePartido.tag = datos.idPartido ?: (if (datos.partido == "CHIVILCOY" || (datos.partido.isEmpty() && locInicial == "CHIVILCOY")) 1 else null)
        
        item.autoCompleteLocalidad.setText(locInicial, false)
        item.autoCompleteLocalidad.tag = datos.idLocalidad ?: (if (locInicial == "CHIVILCOY") 1 else null)
        item.etCP.setText(datos.cp.ifEmpty { "6620" })

        val autoFilterUpper = InputFilter.AllCaps()

        // 1. Configuración de autocompletado de UBICACION (PHP Geo Predictivo - Nacional)
        // item.etUbicacion.filters = arrayOf(autoFilterUpper) // Se quita para permitir formato original
        item.etUbicacion.threshold = 3
        
        item.etUbicacion.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (item.etUbicacion.hasFocus()) {
                    val fullQuery = s?.toString() ?: ""
                    val parteAntesComa = fullQuery.substringBefore(",")
                    val query = parteAntesComa.replace(Regex("\\s+\\d+$"), "").trim()

                    val geoActual = item.etUbicacion.tag as? ActaViewModel.DomicilioVerificadoGeo
                    val calleV = geoActual?.calle ?: ""

                    // Solo buscamos si no es la que ya verificamos
                    // 🚀 Eliminamos el tag = null de aquí para que afterTextChanged sea el único juez
                    if (query.length >= 3 && !query.equals(calleV, ignoreCase = true)) {
                        currentCalleEditText = item.etUbicacion
                        currentCalleBinding = item
                        actaViewModel.buscarCallesGeo(query, "nacional")
                    }
                    
                    // Si ya tenemos la calle y el usuario está escribiendo la altura, cerramos el dropdown
                    //if (calleV.isNotEmpty() && query.equals(calleV, ignoreCase = true) && fullQuery.contains(Regex("\\s+\\d+"))) {
                    // Dentro de onTextChanged (reemplazá el if de cierre actual)
                    val enZonaAltura = fullQuery.indexOf(',').let { idx ->
                        val cursor = item.etUbicacion.selectionStart
                        idx == -1 || cursor <= idx
                    }
                    if (calleV.isNotEmpty() && query.equals(calleV, ignoreCase = true) && enZonaAltura) {
                        item.etUbicacion.post { item.etUbicacion.dismissDropDown() }
                    }
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {
                val texto = s?.toString() ?: ""
                val textType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                val phoneType = android.text.InputType.TYPE_CLASS_PHONE

                if (texto.isEmpty()) {
                    if ((item.etUbicacion.inputType and android.text.InputType.TYPE_MASK_CLASS) != android.text.InputType.TYPE_CLASS_TEXT) {
                        item.etUbicacion.inputType = textType
                    }
                    item.etCalle.text = ""
                    item.etAltura.text = ""
                    item.etAlturaInput.setText("")
                    return
                }

                // NORMALIZACIÓN PARA CAMBIO DE TECLADO (Igual que en UbicacionFragment)
                fun normalizar(t: String, trimEnd: Boolean = true) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\s+"), " ")
                    .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                    .replace(Regex("[\\-\u2013\u2014]"), "-")
                    .replaceFirst(Regex("^(?:(?:CALLE|AVENIDA|AV|PASAJE|PSJ|DIAGONAL|DIAG|C)\\.?\\s*)?(?:\\d+\\s*-\\s*)?", RegexOption.IGNORE_CASE), "")
                    .lowercase().let { if (trimEnd) it.trim() else it.trimStart() }

                val tNorm = normalizar(texto, trimEnd = false)
                // Usamos el tag del ET para saber si esta instancia ya está verificada
                val geoVerificado = item.etUbicacion.tag as? ActaViewModel.DomicilioVerificadoGeo
                val verificada = geoVerificado?.calle ?: ""
                val cNorm = if (verificada.isNotEmpty()) normalizar(verificada, trimEnd = true) else ""

                // 1. Detección y Sincronización de Altura en Labels
                val alturaDetectada = if (verificada.isNotEmpty() && tNorm.startsWith(cNorm)) {
                    val resto = tNorm.substring(cNorm.length)
                    Regex("^\\s+(\\d{1,5})").find(resto)?.groups?.get(1)?.value ?: ""
                } else {
                    Regex("\\s+(\\d{1,5})(?:,)?").find(texto)?.groups?.get(1)?.value ?: ""
                }

                if (item.etAlturaInput.text.toString() != alturaDetectada) {
                    item.etAlturaInput.setText(alturaDetectada)
                }
                item.etAltura.text = alturaDetectada

                // 2. Sincronización de Localidad/Provincia (si hay coma)
                if (texto.contains(",")) {
                    val partes = texto.split(",").map { it.trim() }
                    if (partes.size >= 2 && partes[1].isNotEmpty()) {
                        item.etLocalidad.text = partes[1].uppercase()
                    }
                    if (partes.size >= 3 && partes[2].isNotEmpty()) {
                        item.etProvincia.text = partes[2].uppercase()
                    }
                }

                val cursorActual = item.etUbicacion.selectionStart.coerceIn(0, texto.length)
                val indiceComa = texto.indexOf(',')
                val cursorAntesDeComa = (indiceComa == -1 || cursorActual <= indiceComa)

                // 🚀 AISLAR PARTE DE CALLE PARA VALIDACIÓN EXACTA
                val parteCalleActual = (if (indiceComa >= 0) texto.substring(0, indiceComa) else texto)
                    .replace(Regex("\\s+\\d{1,5}\\s*$"), "")
                    .trim()

                // 3. Lógica de Cambio de Teclado y Feedback Visual
                val verdeOk = android.graphics.Color.parseColor("#00a65a")
                val colorNormal = com.google.android.material.color.MaterialColors.getColor(item.tilUbicacion, com.google.android.material.R.attr.colorOnSurfaceVariant)
                val colorBordeNormal = com.google.android.material.color.MaterialColors.getColor(item.tilUbicacion, com.google.android.material.R.attr.colorOutline)
                val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

                if (verificada.isNotEmpty()) {
                    // 🚀 VALIDACIÓN EXACTA DE CALLE (con normalización que quita prefijos)
                    val sigueMismaCalle = normalizar(parteCalleActual) == normalizar(verificada)

                    if (!sigueMismaCalle) {
                        item.etUbicacion.tag = null // Reset verificación
                        val rolOriginal = item.root.tag?.toString().orEmpty()
                        if (rolOriginal.isNotBlank()) {
                            actaViewModel.domiciliosVerificadosGeo.remove(rolOriginal)
                        }
                        item.tilUbicacion.setStartIconTintList(android.content.res.ColorStateList.valueOf(colorNormal))
                        item.tilUbicacion.boxStrokeColor = colorBordeNormal

                        if ((item.etUbicacion.inputType and android.text.InputType.TYPE_MASK_CLASS) != android.text.InputType.TYPE_CLASS_TEXT) {
                            item.etUbicacion.inputType = textType
                            item.etUbicacion.setSelection(cursorActual)
                            imm.restartInput(item.etUbicacion)
                        }
                    } else {
                        // Sigue verificada: Aplicar Verde
                        item.tilUbicacion.setStartIconTintList(android.content.res.ColorStateList.valueOf(verdeOk))
                        item.tilUbicacion.boxStrokeColor = verdeOk

                        val currentClass = item.etUbicacion.inputType and android.text.InputType.TYPE_MASK_CLASS
                        val resto = tNorm.substring(cNorm.length)
                        // Es zona de altura si después de la calle hay un espacio y estamos antes de la primera coma
                        val esZonaAltura = (resto.startsWith(" ") || resto.trim().contains(Regex("^\\d+"))) && cursorAntesDeComa
                        
                        val deberiaSerNumerico = esZonaAltura && cursorActual > cNorm.length

                        val targetType = if (deberiaSerNumerico) phoneType else textType
                        val targetClass = if (deberiaSerNumerico) android.text.InputType.TYPE_CLASS_PHONE else android.text.InputType.TYPE_CLASS_TEXT

                        if (currentClass != targetClass) {
                            item.etUbicacion.inputType = targetType
                            item.etUbicacion.setSelection(cursorActual)
                            imm.restartInput(item.etUbicacion)
                        }
                        if (item.etUbicacion.isPopupShowing) {
                            item.etUbicacion.post { item.etUbicacion.dismissDropDown() }
                        }
                    }
                } else {
                    // Sin verificar: Volver a colores normales
                    item.tilUbicacion.setStartIconTintList(android.content.res.ColorStateList.valueOf(colorNormal))
                    item.tilUbicacion.boxStrokeColor = colorBordeNormal
                }

            }
        })

        // 🚀 Configuración del dropdown para que abra hacia abajo y se ancle al borde del TextInputLayout
        item.etUbicacion.setDropDownAnchor(item.tilUbicacion.id)
        item.etUbicacion.dropDownHeight = ViewGroup.LayoutParams.WRAP_CONTENT
        item.etUbicacion.dropDownVerticalOffset = (10 * resources.displayMetrics.density).toInt()
        item.etUbicacion.keyListener = android.text.method.TextKeyListener.getInstance()


        item.etUbicacion.setOnItemClickListener { parent, _, position, _ ->
            val sugerencia = parent.getItemAtPosition(position) as? com.chivilcoyactas.net.CalleSugerencia
                ?: return@setOnItemClickListener

            val calleOficial = sugerencia.calle?.trim().orEmpty()
            val queryActual = item.etUbicacion.text.toString().trim()

            // 1. Extraer Localidad y Provincia para los Labels
            val locNombre = sugerencia.localidadNombre?.replace("\u00AD", "")?.trim()?.takeIf { it.isNotEmpty() }
                ?: sugerencia.texto?.substringAfter(", ")?.substringBefore(",")?.trim().orEmpty()
            val provNombre = sugerencia.provinciaNombre?.replace("\u00AD", "")?.trim()?.takeIf { it.isNotEmpty() }
                ?: sugerencia.texto?.substringAfterLast(",")?.trim().orEmpty()

            val ubicacionStr = listOfNotNull(locNombre, provNombre)
                .joinToString(", ").ifEmpty { "" }

            // 2. Manejo de Altura
            val alturaEnQuery = Regex("^(?!.*\\b(?:C|CALLE)\\s+\\d+$).*?\\s+(\\d{1,5})$", RegexOption.IGNORE_CASE)
                .find(queryActual)?.groups?.get(1)?.value.orEmpty()

            val parteCalleYAltura = if (alturaEnQuery.isNotEmpty()) "$calleOficial $alturaEnQuery" else "$calleOficial "
            val textoFinal = if (ubicacionStr.isNotEmpty()) "$parteCalleYAltura, $ubicacionStr" else parteCalleYAltura

            // 3. Persistencia y UI
            val verdeOk = android.graphics.Color.parseColor("#00a65a")
            item.tilUbicacion.setStartIconTintList(android.content.res.ColorStateList.valueOf(verdeOk))
            item.tilUbicacion.boxStrokeColor = verdeOk

            item.etCalle.text = calleOficial.uppercase()
            item.etLocalidad.text = locNombre.uppercase()
            item.etProvincia.text = provNombre.uppercase()

            val et = item.etUbicacion
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

            item.etUbicacion.setText(textoFinal, false)

            val cursorPos = parteCalleYAltura.length.coerceIn(0, textoFinal.length)
            et.inputType = InputType.TYPE_CLASS_PHONE
            et.setSelection(cursorPos)
            et.dismissDropDown()

            et.post {
                et.setSelection(cursorPos.coerceIn(0, et.text.length))
                imm.restartInput(et)
                imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            }

            // 4. Respaldo si Gboard/MIUI ignora restartInput mientras está desplegado:
            et.postDelayed({
                if (et.hasFocus()) {
                    val pos = cursorPos.coerceIn(0, et.text.length)
                    if (et.selectionStart != pos) {
                        et.setSelection(pos)
                    }
                    imm.restartInput(et)
                }
            }, 120L)

            if (alturaEnQuery.isNotEmpty()) {
                item.etAlturaInput.setText(alturaEnQuery)
                item.etAltura.text = alturaEnQuery
            } else {
                item.etAlturaInput.setText("")
                item.etAltura.text = ""
            }

            val rolOriginal = item.root.tag?.toString().orEmpty()

            val geoVerificado = ActaViewModel.DomicilioVerificadoGeo(
                calle = limpiarGeo(sugerencia.calle),
                altura = alturaEnQuery.ifEmpty { item.etAlturaInput.text.toString().trim() },
                localidad = limpiarGeo(sugerencia.localidadNombre),
                provincia = limpiarGeo(sugerencia.provinciaNombre),
                calleId = sugerencia.calleId,
                textoFormateado = textoFinal
            )

            item.etUbicacion.tag = geoVerificado
            if (rolOriginal.isNotBlank()) {
                actaViewModel.domiciliosVerificadosGeo[rolOriginal] = geoVerificado
            }

            actualizarDesgloseDireccion(sugerencia, item)

            item.etUbicacion.error = null
            item.etUbicacion.dismissDropDown()
        }
       

        item.etAlturaInput.doAfterTextChanged {
            val altura = it.toString()
            item.etAltura.text = altura
        }

        // Lógica de Licencia
        val requiereLicencia = rol.requiereLicencia
        
        item.cardLicencia.isVisible = requiereLicencia
        if (!requiereLicencia) {
            item.tilLicencia.isVisible = false
            item.chipGroupLicencia.check(R.id.chipLicenciaNo)
            item.etLicencia.text?.clear()
        } else {
            // Si requiere licencia, mostramos la sección y cargamos los datos
            if (datos.tieneLicencia) {
                item.chipGroupLicencia.check(R.id.chipLicenciaSi)
                item.tilLicencia.isVisible = true
                item.etLicencia.setText(datos.nroLicencia)
            } else {
                item.chipGroupLicencia.check(R.id.chipLicenciaNo)
                item.tilLicencia.isVisible = false
            }
        }

        item.chipGroupLicencia.setOnCheckedStateChangeListener { _, checkedIds ->
            val isSi = checkedIds.contains(R.id.chipLicenciaSi)
            item.tilLicencia.isVisible = isSi
            if (!isSi) {
                item.etLicencia.text?.clear()
            }
        }

        // Se ocultan las interacciones de ubicación extra según pedido
        item.cardUbicacion.isVisible = false
        item.containerUbicacionExtra.isVisible = false

        item.btnEscanearDNI.setOnClickListener {
            activeScanningBinding = item
            val options = ScanOptions()
            options.setDesiredBarcodeFormats(ScanOptions.ALL_CODE_TYPES)
            options.setPrompt("ALEJE EL DNI (5-10 cm) HASTA QUE HAGA FOCO")
            options.setBeepEnabled(true)
            options.setOrientationLocked(false)
            options.setBarcodeImageEnabled(false)
            options.setTorchEnabled(false)
            barcodeLauncher.launch(options)
        }

        val actualizarResumen = {
            val pa = item.autoCompletePais.text.toString().uppercase()
            val pr = item.autoCompleteProvincia.text.toString().uppercase()
            val p = item.autoCompletePartido.text.toString().uppercase()
            val l = item.autoCompleteLocalidad.text.toString().uppercase()
            val c = item.etCP.text.toString()
            item.tvUbicacionResumen.text = "$l, $p, $pr, $pa (CP $c)"
        }

        actualizarResumen()
        configurarValidacionCalle(item)

        // Helper para cargar y configurar partidos
        fun cargarPartidos(provId: Int) {
            lifecycleScope.launch {
                val partidos = AppDatabase.getDatabase(requireContext()).catalogoDao().obtenerPartidosPorProvincia(provId)
                val nombresPartidos = partidos.map { it.nombre.uppercase() }
                val adapterPartido = crearAdapterLimitado(nombresPartidos)
                item.autoCompletePartido.setAdapter(adapterPartido)
            }
        }

        // Helper para cargar y configurar localidades
        fun cargarLocalidades(partId: Int) {
            lifecycleScope.launch {
                val localidades = AppDatabase.getDatabase(requireContext()).catalogoDao().obtenerLocalidadesPorPartido(partId)
                val nombresLocalidades = localidades.map { it.nombre.uppercase() }
                
                val adapterLocalidad = crearAdapterLimitado(nombresLocalidades)
                item.autoCompleteLocalidad.setAdapter(adapterLocalidad)
                item.autoCompleteLocalidad.threshold = 1
            }
        }

        fun cargarProvincias(paisId: Int) {
            lifecycleScope.launch {
                val provincias = AppDatabase.getDatabase(requireContext()).catalogoDao().obtenerProvinciasPorPais(paisId)
                val nombresProvincias = provincias.map { it.nombre.uppercase() }
                val adapterProvincia = crearAdapterLimitado(nombresProvincias)
                item.autoCompleteProvincia.setAdapter(adapterProvincia)
            }
        }

        // 2. Configuración de PAISES (Usando Caché)
        actaViewModel.paisesStrings.observe(viewLifecycleOwner) { nombresPaises ->
            val adapterPais = crearAdapterLimitado(nombresPaises)
            item.autoCompletePais.setAdapter(adapterPais)
            item.autoCompletePais.dropDownHeight = (200 * resources.displayMetrics.density).toInt()
        }

        item.autoCompletePais.setOnItemClickListener { parent, _, position, _ ->
            val paisSeleccionado = parent.getItemAtPosition(position).toString().uppercase()
            val objetoPais = actaViewModel.todosLosPaises.value?.find { it.nombre.equals(paisSeleccionado, ignoreCase = true) }
            item.autoCompletePais.tag = objetoPais?.id
            
            item.autoCompleteProvincia.setText("", false)
            item.autoCompleteProvincia.tag = null
            item.autoCompletePartido.setText("", false)
            item.autoCompletePartido.tag = null
            item.autoCompleteLocalidad.setText("", false)
            item.autoCompleteLocalidad.tag = null
            
            objetoPais?.id?.let { cargarProvincias(it) }
            actualizarResumen()
            item.autoCompleteProvincia.requestFocus()
            (item.autoCompleteProvincia as? AutoCompleteTextView)?.showDropDown()
        }

        // 🚀 Resetear niveles inferiores al cambiar texto manualmente del País
        item.autoCompletePais.doAfterTextChanged {
            if (item.autoCompletePais.hasFocus()) {
                item.autoCompletePais.tag = null
                item.autoCompleteProvincia.setText("", false)
                item.autoCompleteProvincia.tag = null
                item.autoCompletePartido.setText("", false)
                item.autoCompletePartido.tag = null
                item.autoCompleteLocalidad.setText("", false)
                item.autoCompleteLocalidad.tag = null
            }
            actualizarResumen()
        }

        // 3. Configuración de PROVINCIAS (Usando Caché)
        actaViewModel.provinciasStrings.observe(viewLifecycleOwner) { nombresProvincias ->
            val adapterProvincia = crearAdapterLimitado(nombresProvincias)
            item.autoCompleteProvincia.setAdapter(adapterProvincia)
            
            val dropHeight = (200 * resources.displayMetrics.density).toInt()
            item.autoCompleteProvincia.dropDownHeight = dropHeight
            item.autoCompleteLocalidad.dropDownHeight = dropHeight
            item.autoCompletePartido.dropDownHeight = dropHeight
        }

        // 🚀 CARGA INICIAL DE CATÁLOGOS BASADA EN IDs (para Borradores) o DEFAULTS
        val idProvParaPartidos = (item.autoCompleteProvincia.tag as? Int) ?: 1
        cargarPartidos(idProvParaPartidos)
        
        val idPartParaLocalidades = (item.autoCompletePartido.tag as? Int) ?: 1
        cargarLocalidades(idPartParaLocalidades)

        item.autoCompleteProvincia.doAfterTextChanged {
            if (item.autoCompleteProvincia.hasFocus()) {
                item.autoCompleteProvincia.tag = null
                item.autoCompletePartido.setText("", false)
                item.autoCompletePartido.tag = null
                item.autoCompleteLocalidad.setText("", false)
                item.autoCompleteLocalidad.tag = null
                configurarValidacionCalle(item)
            }
            actualizarResumen()
        }

        // Configuración de botón Volver Arriba
        item.btnVolverArriba.isVisible = true
        item.btnVolverArriba.setOnClickListener {
            val rect = Rect()
            binding.layoutVinculo.getDrawingRect(rect)
            binding.scrollInfractor.offsetDescendantRectToMyCoords(binding.layoutVinculo, rect)
            binding.scrollInfractor.smoothScrollTo(0, rect.top)

            // Opcional: darle foco a los chips de vínculos
            binding.containerVinculos.requestFocus()
        }

        item.autoCompleteProvincia.setOnItemClickListener { parent, _, position, _ ->
            val provSeleccionada = parent.getItemAtPosition(position).toString().uppercase()
            val objetoProvincia = actaViewModel.todasLasProvincias.value?.find { it.nombre.equals(provSeleccionada, ignoreCase = true) }
            val provId = objetoProvincia?.id ?: 0
            item.autoCompleteProvincia.tag = provId
            
            item.autoCompletePartido.setText("", false)
            item.autoCompletePartido.tag = null
            item.autoCompleteLocalidad.setText("", false)
            item.autoCompleteLocalidad.tag = null
            
            cargarPartidos(provId)
            actualizarResumen()
            item.autoCompletePartido.requestFocus()
            (item.autoCompletePartido as? AutoCompleteTextView)?.showDropDown()
        }

        // 3. Configuración de PARTIDOS
        item.autoCompletePartido.doAfterTextChanged {
            if (item.autoCompletePartido.hasFocus()) {
                item.autoCompletePartido.tag = null
                item.autoCompleteLocalidad.setText("", false)
                item.autoCompleteLocalidad.tag = null
                configurarValidacionCalle(item)
            }
            actualizarResumen()
        }

        item.autoCompletePartido.setOnItemClickListener { parent, _, position, _ ->
            val partSeleccionado = parent.getItemAtPosition(position).toString().uppercase()
            lifecycleScope.launch {
                val provId = (item.autoCompleteProvincia.tag as? Int) ?: 0
                val partidos = AppDatabase.getDatabase(requireContext()).catalogoDao().obtenerPartidosPorProvincia(provId)
                val objetoPartido = partidos.find { it.nombre.equals(partSeleccionado, ignoreCase = true) }
                val partId = objetoPartido?.id ?: 0
                item.autoCompletePartido.tag = partId
                
                item.autoCompleteLocalidad.setText("", false)
                item.autoCompleteLocalidad.tag = null
                cargarLocalidades(partId)
                configurarValidacionCalle(item)
                actualizarResumen()
                item.autoCompleteLocalidad.requestFocus()
                (item.autoCompleteLocalidad as? AutoCompleteTextView)?.showDropDown()
            }
        }

        // 3. Configuración de LOCALIDADES (Combo dinámico - Editable)
        item.autoCompleteLocalidad.keyListener = android.text.method.TextKeyListener.getInstance()
        item.autoCompleteLocalidad.filters = arrayOf(autoFilterUpper)
        item.autoCompleteLocalidad.threshold = 1

        item.autoCompleteLocalidad.doAfterTextChanged {
            // Si el usuario cambia el texto manualmente, el ID del catálogo ya no es válido
            if (item.autoCompleteLocalidad.hasFocus()) {
                item.autoCompleteLocalidad.tag = null
                configurarValidacionCalle(item)
            }
            actualizarResumen()
        }

        item.autoCompleteLocalidad.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_NEXT || actionId == EditorInfo.IME_ACTION_DONE) {
                item.etCP.requestFocus()
                true
            } else false
        }

        item.autoCompleteLocalidad.setOnItemClickListener { parent, _, position, _ ->
            val locSeleccionada = parent.getItemAtPosition(position).toString().uppercase()
            
            lifecycleScope.launch {
                val partidoId = (item.autoCompletePartido.tag as? Int) ?: 0
                val dao = AppDatabase.getDatabase(requireContext()).catalogoDao()
                val localidades = dao.obtenerLocalidadesPorPartido(partidoId)
                val objetoLocalidad = localidades.find { it.nombre.equals(locSeleccionada, ignoreCase = true) }
                
                if (objetoLocalidad != null) {
                    item.autoCompleteLocalidad.tag = objetoLocalidad.id
                    
                    // 🚀 BUSQUEDA DINÁMICA DE CP
                    val cps = dao.obtenerCpostalPorLocalidad(objetoLocalidad.id)
                    if (cps.isNotEmpty()) {
                        item.etCP.setText(cps.first().codigo)
                    } else if (locSeleccionada.equals("CHIVILCOY", ignoreCase = true)) {
                        item.etCP.setText("6620")
                    }
                } else if (locSeleccionada.equals("CHIVILCOY", ignoreCase = true)) {
                    item.etCP.setText("6620")
                }
                
                configurarValidacionCalle(item)
                actualizarResumen()
                // Al seleccionar localidad, pasar foco a CP
                item.etCP.requestFocus()
            }
        }

        item.etCP.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                (activity as? MainActivity)?.hideKeyboard()
                item.etCP.clearFocus()
                true
            } else false
        }

        item.etCP.doAfterTextChanged { actualizarResumen() }

        // Configurar auto-scroll para este formulario
        configurarAutoScrollEnCampos(item) { texto ->
            calleVerificadaInterna = actualizarDesgloseDireccion(texto, item)
        }
    }

    private fun configurarAutoScrollEnCampos(item: ItemDatosVinculoBinding, onUbicacionLostFocus: ((String) -> Unit)? = null) {
        val inputs = listOf(
            item.etNombre to item.tvTituloFormulario,
            item.etDni to null,
            item.etLicencia to null,
            item.etUbicacion to null,
            item.etAlturaInput to null,
            item.autoCompletePais to null,
            item.autoCompleteProvincia to null,
            item.autoCompletePartido to null,
            item.autoCompleteLocalidad to null,
            item.etCP to null
        )

        inputs.forEach { (editText, target) ->
            // Restaurar click para mostrar dropdown si es AutoComplete
            if (editText is AutoCompleteTextView) {
                editText.setOnClickListener {
                    if (!editText.isPopupShowing) {
                        if (editText == item.etUbicacion) {
                            if (editText.text.length >= 3) editText.showDropDown()
                        } else {
                            editText.showDropDown()
                        }
                    }
                }
            }

            editText.setOnFocusChangeListener { view, hasFocus ->
                if (hasFocus) {
                    if (view == item.etUbicacion) {
                        currentCalleEditText = item.etUbicacion
                        currentCalleBinding = item
                    }
                    
                    // Solo mostrar dropdown automático si no es el buscador de ubicación
                    // O si el buscador ya tiene texto suficiente
                    if (view is AutoCompleteTextView && view != item.etUbicacion) {
                        view.showDropDown()
                    } else if (view == item.etUbicacion && item.etUbicacion.text.length >= 3) {
                        item.etUbicacion.showDropDown()
                    }

                    if (editText.text.isNotEmpty()) {
                        editText.post {
                            editText.selectAll()
                        }
                    }
                    ejecutarAutoScroll(target ?: view)
                    view.setBackgroundResource(R.drawable.bg_edittext_focused)
                } else {
                    view.setBackgroundResource(0)
                    // Normalización a MAYÚSCULAS para AutoCompleteTextView (Calles, Localidades, etc.)
                    // Excepto para el buscador de ubicación que mantiene formato original
                    if (view is AutoCompleteTextView) {
                        val texto = view.text.toString().trim()
                        if (view != item.etUbicacion) {
                            val textoUpper = texto.uppercase()
                            if (texto.isNotEmpty() && view.text.toString() != textoUpper) {
                                view.setText(textoUpper, false)
                            }
                        } else {
                            onUbicacionLostFocus?.invoke(texto) ?: actualizarDesgloseDireccion(texto, item)
                        }
                    }
                }
            }
        }
    }

    private fun ejecutarAutoScroll(view: View) {
        binding.scrollInfractor.postDelayed({
            if (_binding == null || !isAdded) return@postDelayed

            val rect = Rect()
            view.getDrawingRect(rect)
            binding.scrollInfractor.offsetDescendantRectToMyCoords(view, rect)

            val density = resources.displayMetrics.density
            val offsetTop = (90 * density).toInt()

            val targetY = rect.top - offsetTop
            binding.scrollInfractor.smoothScrollTo(0, targetY.coerceAtLeast(0))
        }, 500)
    }

    private fun guardarDatosEnCaja() {
        val niegaVal = when (binding.chipGroupEstado.checkedChipId) {
            R.id.chipAportaDatos -> 0
            R.id.chipSeNiega -> 1
            R.id.chipNoEsta -> 2
            else -> -1
        }
        actaViewModel.niegaDatos = niegaVal
        actaViewModel.motivoDatos = binding.etObservaciones.text.toString()

        if (niegaVal == 0) {
            val seleccionados = mutableListOf<String>()
            val nuevosDatosMap = mutableMapOf<String, PersonaVinculada>()

            for (i in 0 until binding.containerFormulariosDinamicos.childCount) {
                val view = binding.containerFormulariosDinamicos.getChildAt(i)
                val rolOriginal = view.tag.toString()
                val item = ItemDatosVinculoBinding.bind(view)
                
                seleccionados.add(rolOriginal)

                // Asegurar que el desglose esté actualizado antes de guardar
                //actualizarDesgloseDireccion(item.etUbicacion.text.toString(), item)

                val textoActual = item.etUbicacion.text.toString().trim()
                val geoGuardado = actaViewModel.domiciliosVerificadosGeo[rolOriginal]
                    ?: (item.etUbicacion.tag as? ActaViewModel.DomicilioVerificadoGeo)

                val coincideConSeleccion = geoGuardado != null &&
                        (textoActual == geoGuardado.textoFormateado.trim() ||
                                limpiarGeo(textoActual).startsWith(geoGuardado.calle, ignoreCase = true))

                if (geoGuardado != null && coincideConSeleccion && geoGuardado.localidad.isNotBlank()) {
                    val alturaFinal = item.etAlturaInput.text.toString().trim()
                        .ifEmpty { geoGuardado.altura }
                        .ifEmpty { item.etAltura.text.toString().trim() }

                    item.etCalle.text = geoGuardado.calle.uppercase()
                    item.etAltura.text = alturaFinal
                    item.etLocalidad.text = geoGuardado.localidad.uppercase()
                    item.autoCompleteLocalidad.setText(geoGuardado.localidad.uppercase(), false)
                    item.autoCompletePartido.setText(geoGuardado.localidad.uppercase(), false)

                    if (geoGuardado.provincia.isNotBlank()) {
                        item.etProvincia.text = geoGuardado.provincia.uppercase()
                        item.autoCompleteProvincia.setText(geoGuardado.provincia.uppercase(), false)
                    }
                } else if (textoActual.isNotBlank()) {
                    // Fallback solo para direcciones cargadas manualmente sin click en sugerencia
                    actualizarDesgloseDireccion(textoActual, item)
                }

                val persona = PersonaVinculada(
                    nombre = item.etNombre.text.toString(),
                    dni = item.etDni.text.toString(),
                    tieneLicencia = item.chipGroupLicencia.checkedChipId == R.id.chipLicenciaSi,
                    nroLicencia = item.etLicencia.text.toString(),
                    calle = item.etCalle.text.toString(),
                    altura = item.etAltura.text.toString(),
                    pais = item.autoCompletePais.text.toString(),
                    provincia = item.etProvincia.text.toString(),
                    partido = item.autoCompletePartido.text.toString(),
                    localidad = item.etLocalidad.text.toString(),
                    cp = item.etCP.text.toString(),
                    idCalle = (geoGuardado?.calleId?.toIntOrNull()),
                    idPais = (item.autoCompletePais.tag as? Int),
                    idProvincia = (item.autoCompleteProvincia.tag as? Int),
                    idPartido = (item.autoCompletePartido.tag as? Int),
                    idLocalidad = (item.autoCompleteLocalidad.tag as? Int),
                    tipoVinculo = rolOriginal
                )
                nuevosDatosMap[rolOriginal] = persona
            }
            actaViewModel.vinculoLugar = seleccionados.joinToString(", ")
            actaViewModel.datosPersonasVinculadas = nuevosDatosMap

            // Sincronizar con campos principales para compatibilidad (usando el primer formulario inflado)
            if (nuevosDatosMap.isNotEmpty()) {
                val primeraPersona = nuevosDatosMap.values.first()
                actaViewModel.ApellidoNombreInfractor = primeraPersona.nombre
                actaViewModel.dniInfractor = primeraPersona.dni
                actaViewModel.tieneLicencia = primeraPersona.tieneLicencia
                actaViewModel.nroLicencia = primeraPersona.nroLicencia
                actaViewModel.calleInfractor = primeraPersona.calle
                actaViewModel.idCalleInfractor = primeraPersona.idCalle
                actaViewModel.alturaInfractor = primeraPersona.altura
                actaViewModel.provinciaInfractor = primeraPersona.provincia
                actaViewModel.idProvinciaInfractor = primeraPersona.idProvincia
                actaViewModel.partidoInfractor = primeraPersona.partido
                actaViewModel.idPartidoInfractor = primeraPersona.idPartido
                actaViewModel.paisInfractor = primeraPersona.pais
                actaViewModel.idPaisInfractor = primeraPersona.idPais
                actaViewModel.localidadInfractor = primeraPersona.localidad
                actaViewModel.idLocalidadInfractor = primeraPersona.idLocalidad
                actaViewModel.cpInfractor = primeraPersona.cp
            }
        } else {
            // Si se niega o no está, limpiamos los datos para no persistir basura
            actaViewModel.vinculoLugar = ""
            actaViewModel.datosPersonasVinculadas.clear()
            actaViewModel.ApellidoNombreInfractor = ""
            actaViewModel.dniInfractor = ""
            actaViewModel.tieneLicencia = false
            actaViewModel.nroLicencia = ""
            actaViewModel.calleInfractor = ""
            actaViewModel.idCalleInfractor = null
            actaViewModel.alturaInfractor = ""
            actaViewModel.idProvinciaInfractor = null
            actaViewModel.idPartidoInfractor = null
            actaViewModel.idLocalidadInfractor = null
            actaViewModel.idPaisInfractor = null
        }
    }

    private fun parsearDatosDNI(datos: String, item: ItemDatosVinculoBinding) {
        try {
            val rawData = datos.trim()
            Log.d("SCANNER_RAW", "Trama leída ($rawData)")

            if (rawData.contains("@")) {
                val campos = rawData.split("@")
                Log.d("SCANNER_RAW", "Cantidad de campos: ${campos.size}")

                if (campos.size >= 5) {
                    val apellido = campos[1].trim().uppercase()
                    val nombre = campos[2].trim().uppercase()
                    val dni = campos[4].trim()

                    item.etNombre.setText("$apellido $nombre")
                    item.etDni.setText(dni)

                    // Si el chip de licencia está en "Sí" y la sección es visible, autocompletamos
                    if (item.chipLicenciaSi.isChecked && item.cardLicencia.isVisible) {
                        item.etLicencia.setText(dni)
                    }

                    // Limpiar calle y nro al escanear un nuevo DNI para evitar datos cruzados
                    item.etUbicacion.text?.clear()
                    item.etAlturaInput.text?.clear()
                    item.etCalle.text = ""
                    item.etAltura.text = ""
                    item.etLocalidad.text = ""
                    item.etProvincia.text = ""
                    calleVerificadaInterna.isEmpty()
                    
                    // Foco en la ubicación para continuar la carga
                    item.etUbicacion.requestFocus()

                    Toast.makeText(requireContext(), "DNI Escaneado: $dni", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), "Formato de DNI no reconocido", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Log.e("SCANNER", "Error al parsear DNI: ${e.message}")
            Toast.makeText(requireContext(), "Error al leer datos del DNI", Toast.LENGTH_SHORT).show()
        }
    }

    private fun configurarValidacionCalle(item: ItemDatosVinculoBinding) {
        // Validación deshabilitada para permitir búsqueda nacional dinámica
    }


    /**
     * Procesa una dirección completa (Calle, Localidad, Provincia) y desglosa
     * la información en los campos internos y etiquetas visuales.
     */

    private fun limpiarGeo(raw: String?): String =
        raw.orEmpty()
            .replace("\u00AD", "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun actualizarDesgloseDireccion(
        sugerencia: com.chivilcoyactas.net.CalleSugerencia,
        item: ItemDatosVinculoBinding
    ): String {
        val textoBase = sugerencia.texto?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                sugerencia.calle?.takeIf { it.isNotBlank() },
                sugerencia.localidadNombre?.takeIf { it.isNotBlank() },
                sugerencia.provinciaNombre?.takeIf { it.isNotBlank() }
            ).joinToString(", ")

        val calleFinal = actualizarDesgloseDireccion(textoBase, item)

        val locLimpia = limpiarGeo(sugerencia.localidadNombre)
        val provLimpia = limpiarGeo(sugerencia.provinciaNombre)
        if (locLimpia.isNotEmpty()) {
            val locUpper = locLimpia.uppercase()
            item.etLocalidad.text = locUpper
            item.autoCompleteLocalidad.setText(locUpper, false)
            item.autoCompletePartido.setText(locUpper, false)
        }
        if (provLimpia.isNotEmpty()) {
            val provUpper = provLimpia.uppercase()
            item.etProvincia.text = provUpper
            item.autoCompleteProvincia.setText(provUpper, false)
        }
        return calleFinal
    }

    private fun actualizarDesgloseDireccion(
        texto: String,
        item: ItemDatosVinculoBinding
    ): String {
        val limpio = limpiarGeo(texto)
        if (limpio.isBlank()) {
            item.etCalle.text = ""
            item.etLocalidad.text = ""
            item.etProvincia.text = ""
            item.autoCompleteLocalidad.setText("", false)
            item.autoCompleteProvincia.setText("", false)
            item.autoCompletePartido.setText("", false)
            item.autoCompleteLocalidad.tag = null
            item.autoCompletePartido.tag = null
            item.autoCompleteProvincia.tag = null
            return ""
        }

        val partes = limpio.split(",").map { it.trim() }
        val primerSegmento = partes.firstOrNull().orEmpty()
        val matchAltura = Regex("^(.*?)\\s+(\\d{1,5})$").find(primerSegmento)
        val calleFinal = (matchAltura?.groups?.get(1)?.value ?: primerSegmento).trim()
        val alturaFinal = matchAltura?.groups?.get(2)?.value.orEmpty()

        val localidad = if (partes.size >= 2) partes[1] else "CHIVILCOY"
        val provincia = if (partes.size >= 3) partes.subList(2, partes.size).joinToString(", ") else "BUENOS AIRES"

        val locUpper = localidad.uppercase()
        val provUpper = provincia.uppercase()

        item.etCalle.text = calleFinal.uppercase()
        item.etAltura.text = if (alturaFinal.isNotEmpty()) alturaFinal else item.etAlturaInput.text.toString()
        item.etLocalidad.text = locUpper
        item.etProvincia.text = provUpper
        item.autoCompleteLocalidad.setText(locUpper, false)
        item.autoCompleteProvincia.setText(provUpper, false)
        item.autoCompletePartido.setText(locUpper, false)

        if (locUpper.contains("CHIVILCOY")) {
            item.etCP.setText("6620")
            item.autoCompleteLocalidad.tag = 1
            item.autoCompletePartido.tag = 1
            item.autoCompleteProvincia.tag = 2
            item.autoCompletePais.tag = 1
        } else {
            if (item.etCP.text.toString() == "6620") item.etCP.setText("")
        }

        val expandirManual = {
            item.containerUbicacionExtra.visibility = android.view.View.VISIBLE
            item.tilAlturaInput.visibility = android.view.View.VISIBLE
        }
        item.etLocalidad.setOnClickListener { expandirManual() }
        item.etProvincia.setOnClickListener { expandirManual() }
        item.etCalle.setOnClickListener { expandirManual() }

        return calleFinal
    }
   /* private fun actualizarDesgloseDireccion(texto: String, item: ItemDatosVinculoBinding): String {
        if (texto.isBlank()) {
            item.etCalle.text = ""
            item.etLocalidad.text = ""
            item.etProvincia.text = ""
            item.autoCompleteLocalidad.setText("", false)
            item.autoCompleteProvincia.setText("", false)
            item.autoCompletePartido.setText("", false)
            item.autoCompleteLocalidad.tag = null
            item.autoCompletePartido.tag = null
            item.autoCompleteProvincia.tag = null
            return ""
        }

        // 1. Extraer altura si existe (puede estar antes de la primera coma)
        // Ej: "Rivadavia 450, Mercedes, Buenos Aires"
        val partes = texto.split(",").map { it.trim() }
        val primerSegmento = partes[0]
        
        // Regex que busca número al final del primer segmento
        val matchAltura = Regex("^(.*?)\\s+(\\d{1,5})$").find(primerSegmento)
        
        val calleFinal = (matchAltura?.groups?.get(1)?.value ?: primerSegmento).trim()
        val alturaFinal = matchAltura?.groups?.get(2)?.value ?: ""
        
        val localidad: String
        val provincia: String

        if (partes.size >= 3) {
            localidad = partes[1]
            provincia = partes.subList(2, partes.size).joinToString(", ")
        } else if (partes.size == 2) {
            localidad = partes[1]
            provincia = "BUENOS AIRES"
        } else {
            localidad = "CHIVILCOY"
            provincia = "BUENOS AIRES"
        }

        item.etCalle.text = calleFinal.uppercase()
        // Si no hay altura en el texto de entrada, mantenemos la que esté en el input manual (si existe)
        item.etAltura.text = if (alturaFinal.isNotEmpty()) alturaFinal else item.etAlturaInput.text.toString()
        item.etLocalidad.text = localidad.uppercase()
        item.etProvincia.text = provincia.uppercase()

        // Sincronizar campos ocultos para persistencia
        item.autoCompleteLocalidad.setText(localidad.uppercase(), false)
        item.autoCompleteProvincia.setText(provincia.uppercase(), false)
        item.autoCompletePartido.setText(localidad.uppercase(), false)

        // 2. Inteligencia de IDs de Catálogo
        val locUpper = localidad.uppercase()
        val provUpper = provincia.uppercase()

        if (locUpper.contains("CHIVILCOY")) {
            item.etCP.setText("6620")
            item.autoCompleteLocalidad.tag = 1
            item.autoCompletePartido.tag = 1
            item.autoCompleteProvincia.tag = 2
            item.autoCompletePais.tag = 1
        } else {
            // Si es nacional, intentamos buscar en los adaptadores si ya tienen datos (opcional)
            // Por ahora, reseteamos tags para que el inspector elija si es necesario
            if (item.etCP.text.toString() == "6620") item.etCP.setText("")
        }

        // Habilitar la expansión manual al tocar los labels
        val expandirManual = {
            item.containerUbicacionExtra.visibility = android.view.View.VISIBLE
            item.tilAlturaInput.visibility = android.view.View.VISIBLE
        }
        item.etLocalidad.setOnClickListener { expandirManual() }
        item.etProvincia.setOnClickListener { expandirManual() }
        item.etCalle.setOnClickListener { expandirManual() }

        return calleFinal
    }*/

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
}
