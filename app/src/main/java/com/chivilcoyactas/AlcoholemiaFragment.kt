package com.chivilcoyactas

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CheckBox
import android.widget.Filter
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chivilcoyactas.databinding.FragmentAlcoholemiaBinding
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AlcoholemiaFragment : Fragment() {

    private val actaViewModel: ActaViewModel by activityViewModels()
    private var _binding: FragmentAlcoholemiaBinding? = null
    private val binding get() = _binding!!

    private var listaEquipos: List<AlcoholimetrosEntity> = emptyList()
    private var listaDepositos: List<DepositoEntity> = emptyList()
    private var listaInspectores: List<InspectorEntity> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAlcoholemiaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Forzar scroll al inicio al entrar o volver
        binding.scrollAlcoholemia.post {
            binding.scrollAlcoholemia.scrollTo(0, 0)
        }

        // Reset inicial de foco para hardware 3nStar
        binding.rootAlcoholemia.requestFocus()

        // Aplicar padding dinámico según el teclado
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollAlcoholemia) { v, insets ->
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val density = resources.displayMetrics.density
            val extraPadding = (32 * density).toInt()
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, imeHeight + extraPadding)
            insets
        }

        (activity as? MainActivity)?.actualizarProgreso(5)

        // 1. Ocultar o Mostrar el Test de Alcoholemia según el Tipo de Formulario
        evaluarVisibilidadAlcoholemia()

        // 2. Renderizar dinámicamente los Bienes de la Repartición seleccionada
        generarCheckboxesBienes()

        // 3. Cargar catálogo de equipos y configurar el Spinner
        if (actaViewModel.tipoFormulario != TipoFormulario.INSPECCION) {
            configurarDropdownEquipos()
            configurarDropdownDepositos()
            configurarDropdownInspectores()
        }

        // 4. Cargar estado guardado en ViewModel
        recuperarDatos()

        // 5. Configurar Listeners de UI
        setupListeners()
        setupListenersAdicionales()

        // 6. Configuración de Teclado y Scroll
        configurarTecladoYFocus()
    }

    private fun setupListenersAdicionales() {
        binding.etPeritoVerificador.doOnTextChanged { text, _, _, _ ->
            actaViewModel.peritoVerificador = text.toString()
        }
        binding.etPeritoLegajo.doOnTextChanged { text, _, _, _ ->
            actaViewModel.peritoLegajo = text.toString()
        }
        binding.etPeritoNombreCompleto.doOnTextChanged { text, _, _, _ ->
            actaViewModel.peritoNombreManual = text.toString()
        }
        binding.etObservacionesPericia.doOnTextChanged { text, _, _, _ ->
            actaViewModel.observacionesPericia = text.toString()
        }
    }

    private fun actualizarVisibilidadCamposExtra() {
        val algunVehiculoSeleccionado = actaViewModel.bienesSeleccionadosIds.any { id ->
            val bien = actaViewModel.listaTiposBienesDisponibles.find { it.id == id }
            bien != null && (bien.nombre.contains("Vehiculo", ignoreCase = true) ||
                    bien.nombre.contains("Vehículo", ignoreCase = true) ||
                    bien.nombre.contains("Auto", ignoreCase = true) ||
                    bien.nombre.contains("Moto", ignoreCase = true))
        }

        binding.cardDetalleRetencion.visibility = if (algunVehiculoSeleccionado) View.VISIBLE else View.GONE
    }

    private fun configurarDropdownDepositos() {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(requireContext().applicationContext)
            val depositosDb = db.catalogoDao().obtenerDepositos()

            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext
                listaDepositos = depositosDb

                if (listaDepositos.isNotEmpty()) {
                    val itemsDropdown = listaDepositos.map { it.nombre }
                    val adapter = crearAdapterLimitado(itemsDropdown)
                    binding.spinnerDeposito.setAdapter(adapter)

                    binding.spinnerDeposito.dropDownHeight = (200 * resources.displayMetrics.density).toInt()

                    binding.spinnerDeposito.setOnItemClickListener { _, _, position, _ ->
                        val selectedName = adapter.getItem(position) ?: ""
                        val dep = listaDepositos.find { it.nombre == selectedName }
                        actaViewModel.idDepositoSeleccionado = dep?.id
                        actaViewModel.nombreDepositoSeleccionado = selectedName

                        binding.etPeritoVerificador.requestFocus()
                    }

                    // También actualizar si escribe manualmente (aunque sea de la lista)
                    binding.spinnerDeposito.doOnTextChanged { text, _, _, _ ->
                        val nombre = text.toString()
                        actaViewModel.nombreDepositoSeleccionado = nombre
                        val dep = listaDepositos.find { it.nombre.equals(nombre, ignoreCase = true) }
                        actaViewModel.idDepositoSeleccionado = dep?.id
                    }
                }
            }
        }
    }

    private fun configurarDropdownInspectores() {
        actaViewModel.obtenerInspectoresPorReparticion(requireContext()) { inspectores ->
            if (_binding == null) return@obtenerInspectoresPorReparticion
            
            if (inspectores.isEmpty()) {
                // FALLBACK: Si no hay inspectores para esa repartición, traemos TODOS los de la base local
                lifecycleScope.launch(Dispatchers.IO) {
                    val db = AppDatabase.getDatabase(requireContext().applicationContext)
                    val todos = db.catalogoDao().obtenerTodosLosInspectores()
                    withContext(Dispatchers.Main) {
                        if (_binding != null) {
                            actualizarListaInspectoresUI(todos)
                        }
                    }
                }
            } else {
                actualizarListaInspectoresUI(inspectores)
            }
        }
    }

    private fun actualizarListaInspectoresUI(inspectores: List<InspectorEntity>) {
        listaInspectores = inspectores

        val itemsDropdown = mutableListOf<String>()
        // Usamos distinct por nombre para no mostrar duplicados si el inspector está en varias reparticiones
        itemsDropdown.addAll(listaInspectores.map { it.nombreCompleto }.distinct())
        itemsDropdown.add("➕ Agregar Perito Manual")

        val adapter = crearAdapterLimitado(itemsDropdown)
        binding.etPeritoVerificador.setAdapter(adapter)
        binding.etPeritoVerificador.dropDownHeight = (200 * resources.displayMetrics.density).toInt()

        // 🚀 AUTO-COMPLETAR INFO SI YA HAY UN PERITO SELECCIONADO (Ej: El inspector logueado por defecto)
        val nombreActual = binding.etPeritoVerificador.text.toString()
        if (nombreActual.isNotEmpty() && nombreActual != "➕ Agregar Perito Manual") {
            val inspector = listaInspectores.find { it.nombreCompleto.equals(nombreActual, ignoreCase = true) }
            if (inspector != null) {
                actaViewModel.idPeritoVerificador = inspector.id
                binding.etPeritoLegajo.setText(inspector.legajo)
                binding.etPeritoNombreCompleto.setText(inspector.nombreCompleto)
                binding.etPeritoLegajo.isEnabled = false
                binding.etPeritoNombreCompleto.isEnabled = false
            }
        }

        binding.etPeritoVerificador.setOnItemClickListener { _, _, position, _ ->
            val selectedName = adapter.getItem(position) ?: ""
            
            if (selectedName == "➕ Agregar Perito Manual") {
                binding.etPeritoVerificador.setText("", false)
                actaViewModel.peritoVerificador = ""
                actaViewModel.idPeritoVerificador = null
                
                // 🚀 Limpiar campos y ViewModel para carga manual
                binding.etPeritoLegajo.text?.clear()
                binding.etPeritoNombreCompleto.text?.clear()
                actaViewModel.peritoLegajo = ""
                actaViewModel.peritoNombreManual = ""
                
                binding.etPeritoLegajo.isEnabled = true
                binding.etPeritoNombreCompleto.isEnabled = true
                binding.etPeritoLegajo.requestFocus()
                (activity as? MainActivity)?.mostrarTeclado(binding.etPeritoLegajo)
            } else {
                val inspector = listaInspectores.find { it.nombreCompleto == selectedName }
                actaViewModel.peritoVerificador = selectedName
                actaViewModel.idPeritoVerificador = inspector?.id
                
                binding.etPeritoLegajo.setText(inspector?.legajo ?: "")
                binding.etPeritoNombreCompleto.setText(inspector?.nombreCompleto ?: "")
                binding.etPeritoLegajo.isEnabled = false
                binding.etPeritoNombreCompleto.isEnabled = false
                
                (activity as? MainActivity)?.hideKeyboard()
                binding.etPeritoVerificador.clearFocus()
            }
        }

        binding.etPeritoVerificador.doOnTextChanged { text, _, _, _ ->
            val nombre = text.toString()
            if (nombre != "➕ Agregar Perito Manual" && nombre.isNotEmpty()) {
                actaViewModel.peritoVerificador = nombre
                val inspector = listaInspectores.find { it.nombreCompleto.equals(nombre, ignoreCase = true) }
                actaViewModel.idPeritoVerificador = inspector?.id
                
                if (inspector != null) {
                    binding.etPeritoLegajo.setText(inspector.legajo)
                    binding.etPeritoNombreCompleto.setText(inspector.nombreCompleto)
                    binding.etPeritoLegajo.isEnabled = false
                    binding.etPeritoNombreCompleto.isEnabled = false
                }
            }
        }
    }

    private fun evaluarVisibilidadAlcoholemia() {
        val esInspeccion = actaViewModel.tipoFormulario == TipoFormulario.INSPECCION

        if (esInspeccion) {
            binding.checkHacerTest.visibility = View.GONE
            binding.cardTest.visibility = View.GONE
            actaViewModel.hacerTestAlcoholemia = false
        } else {
            binding.checkHacerTest.visibility = View.VISIBLE
        }
    }

    private fun generarCheckboxesBienes() {
        val container = binding.containerBienesPreventivos
        container.removeAllViews()

        val bienes = actaViewModel.listaTiposBienesDisponibles

        if (bienes.isEmpty()) return

        bienes.forEach { bien ->
            val itemLayout = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 16)
                }
            }

            val esVehiculo = bien.nombre.contains("Vehiculo", ignoreCase = true) ||
                    bien.nombre.contains("Vehículo", ignoreCase = true) ||
                    bien.nombre.contains("Auto", ignoreCase = true) ||
                    bien.nombre.contains("Moto", ignoreCase = true)

            // 1. CheckBox
            val checkBox = MaterialCheckBox(requireContext()).apply {
                id = View.generateViewId()
                text = "Retención / Secuestro de ${bien.nombre}"
                textSize = 15f
                tag = bien.id

                isChecked = actaViewModel.bienesSeleccionadosIds.contains(bien.id)

                // Scroll suave al hacer foco
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) {
                        binding.scrollAlcoholemia.post {
                            val positionY = container.top + itemLayout.top
                            binding.scrollAlcoholemia.smoothScrollTo(0, positionY)
                        }
                    }
                }
            }

            // 2. Campo de Texto (TextInputLayout + TextInputEditText) - Solo si NO es vehículo
            val textInputLayout = if (!esVehiculo) {
                TextInputLayout(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    hint = "Observaciones / Descripción de ${bien.nombre}"
                    boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
                    visibility = if (checkBox.isChecked) View.VISIBLE else View.GONE

                    val editText = TextInputEditText(context).apply {
                        setText(actaViewModel.bienesDescripciones[bien.id] ?: "")
                        isSingleLine = true
                        imeOptions = EditorInfo.IME_ACTION_DONE
                        setSelectAllOnFocus(true)

                        // Scroll suave al enfocar
                        setOnFocusChangeListener { v, hasFocus ->
                            if (hasFocus) {
                                ejecutarAutoScroll(v)
                                v.setBackgroundResource(R.drawable.bg_edittext_focused)
                            } else {
                                v.setBackgroundResource(0)
                            }
                        }

                        // 🚀 Al presionar Enter / Listo: ocultar teclado y quitar foco
                        setOnEditorActionListener { _, actionId, _ ->
                            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_NULL) {
                                (activity as? MainActivity)?.hideKeyboard()
                                clearFocus()
                                true
                            } else {
                                false
                            }
                        }

                        addTextChangedListener(object : android.text.TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                                if (checkBox.isChecked) {
                                    actaViewModel.bienesDescripciones[bien.id] = s.toString()
                                }
                            }
                            override fun afterTextChanged(s: android.text.Editable?) {}
                        })
                    }
                    addView(editText)
                }
            } else null

            // 3. Lógica al marcar / desmarcar
            checkBox.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    if (!actaViewModel.bienesSeleccionadosIds.contains(bien.id)) {
                        actaViewModel.bienesSeleccionadosIds.add(bien.id)
                    }
                    textInputLayout?.visibility = View.VISIBLE

                    textInputLayout?.editText?.let { input ->
                        input.requestFocus()
                        (activity as? MainActivity)?.mostrarTeclado(input)
                    }
                } else {
                    actaViewModel.bienesSeleccionadosIds.remove(bien.id)
                    actaViewModel.bienesDescripciones.remove(bien.id)
                    textInputLayout?.visibility = View.GONE
                }

                if (esVehiculo) {
                    actaViewModel.retencionVehiculo = isChecked
                    actualizarVisibilidadCamposExtra()
                }
            }

            itemLayout.addView(checkBox)
            textInputLayout?.let { itemLayout.addView(it) }

            container.addView(itemLayout)
        }
    }

    private fun configurarDropdownEquipos() {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(requireContext().applicationContext)
            val equiposDb = db.catalogoDao().obtenerAlcoholimetros()

            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext

                listaEquipos = equiposDb

                if (listaEquipos.isNotEmpty()) {
                    val itemsDropdown = listaEquipos.map { "${it.marca ?: "Sin Marca"} (Serie: ${it.nroSerie ?: "S/C"})" }

                    val adapter = crearAdapterLimitado(itemsDropdown)
                    binding.spinnerAlcoMarca.setAdapter(adapter)

                    // 🚀 Limitar la altura física del dropdown para mostrar ~4 items y habilitar scroll
                    binding.spinnerAlcoMarca.dropDownHeight = (200 * resources.displayMetrics.density).toInt()

                    binding.spinnerAlcoMarca.threshold = 1

                    binding.spinnerAlcoMarca.setOnItemClickListener { _, _, position, _ ->
                        if (position in listaEquipos.indices) {
                            val equipoSeleccionado = listaEquipos[position]
                            binding.spinnerAlcoMarca.setText(equipoSeleccionado.marca ?: "", false)
                            autocompletarEquipo(equipoSeleccionado)

                            // Pasar foco al resultado automáticamente
                            binding.etResultado.requestFocus()
                            (activity as? MainActivity)?.mostrarTeclado(binding.etResultado)
                        }
                    }

                    if (SessionManager.obtenerAlcoholimetro(requireContext()) == null) {
                        restaurarSeleccionPrevia()
                    }
                }
            }
        }
    }

    private fun restaurarSeleccionPrevia() {
        val idGuardado = actaViewModel.alcoholimetroId
        if (idGuardado != null && idGuardado > 0) {
            val equipoGuardado = listaEquipos.find { it.id == idGuardado }
            equipoGuardado?.let { equipo ->
                val marca = equipo.marca ?: ""
                binding.spinnerAlcoMarca.setText(marca, false)
                binding.etAlcoModelo.setText(equipo.modelo ?: "")
                binding.etAlcoSerie.setText(equipo.nroSerie ?: "")
                binding.etAlcoAprobacion.setText(equipo.codHomologacion ?: "")
            }
        }
    }

    private fun autocompletarEquipo(equipo: AlcoholimetrosEntity) {
        binding.apply {
            etAlcoModelo.setText(equipo.modelo)
            etAlcoSerie.setText(equipo.nroSerie)
            etAlcoAprobacion.setText(equipo.codHomologacion)
        }

        actaViewModel.alcoholimetroId = equipo.id
        actaViewModel.alcoMarca = equipo.marca
        actaViewModel.alcoModelo = equipo.modelo
        actaViewModel.alcoSerie = equipo.nroSerie
        actaViewModel.alcoAprobacion = equipo.codHomologacion
    }

    private fun habilitarEscrituraCamposAlco(habilitar: Boolean) {
        binding.spinnerAlcoMarca.isEnabled = habilitar
        binding.etAlcoModelo.isEnabled = habilitar
        binding.etAlcoSerie.isEnabled = habilitar
        binding.etAlcoAprobacion.isEnabled = habilitar

        binding.etAlcoModelo.isFocusable = habilitar
        binding.etAlcoModelo.isFocusableInTouchMode = habilitar
        binding.etAlcoSerie.isFocusable = habilitar
        binding.etAlcoSerie.isFocusableInTouchMode = habilitar
        binding.etAlcoAprobacion.isFocusable = habilitar
        binding.etAlcoAprobacion.isFocusableInTouchMode = habilitar

        binding.spinnerAlcoMarca.inputType = if (habilitar) android.text.InputType.TYPE_CLASS_TEXT else android.text.InputType.TYPE_NULL
    }

    private fun setupListeners() {
        binding.checkHacerTest.setOnCheckedChangeListener { _, isChecked ->
            actaViewModel.hacerTestAlcoholemia = isChecked
            binding.cardTest.visibility = if (isChecked) View.VISIBLE else View.GONE

            if (isChecked) {
                binding.scrollAlcoholemia.postDelayed({
                    binding.scrollAlcoholemia.smoothScrollTo(0, binding.cardTest.top)
                }, 100)
            } else {
                binding.checkSeNegoControl.isChecked = false
                limpiarCamposTest()
            }
        }

        binding.checkSeNegoControl.setOnCheckedChangeListener { _, isChecked ->
            actaViewModel.seNegoControl = isChecked
            if (isChecked) {
                // Modo escritura y vaciar
                habilitarEscrituraCamposAlco(true)
                limpiarCamposTest()
                binding.etResultado.setText("0.0") // O vacío si prefiere
                actaViewModel.ftResultado = 0.0
            } else {
                habilitarEscrituraCamposAlco(false)
            }
        }

        setupErrorClearing()

        binding.etResultado.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {
                (activity as? MainActivity)?.hideKeyboard()
                binding.etResultado.clearFocus()
                true
            } else {
                false
            }
        }

        binding.btnVolverAlco.setOnClickListener { findNavController().navigateUp() }
        binding.btnSiguienteAlco.setOnClickListener { procesarSiguientePaso() }
    }

    private fun setupErrorClearing() {
        binding.spinnerAlcoMarca.doOnTextChanged { _, _, _, _ -> binding.spinnerAlcoMarca.error = null }
        binding.etResultado.doOnTextChanged { _, _, _, _ -> binding.etResultado.error = null }
        binding.spinnerDeposito.doOnTextChanged { _, _, _, _ -> binding.spinnerDeposito.error = null }
        binding.etPeritoVerificador.doOnTextChanged { _, _, _, _ -> binding.etPeritoVerificador.error = null }
        binding.etPeritoNombreCompleto.doOnTextChanged { _, _, _, _ -> binding.etPeritoNombreCompleto.error = null }
        binding.etObservacionesPericia.doOnTextChanged { _, _, _, _ -> binding.etObservacionesPericia.error = null }
    }

    private fun procesarSiguientePaso() {
        if (binding.checkHacerTest.visibility == View.VISIBLE && binding.checkHacerTest.isChecked) {
            if (!validarFormularioTest()) return
        }

        if (binding.cardDetalleRetencion.visibility == View.VISIBLE) {
            if (!validarCamposRetencion()) return
        }

        guardarEnViewModel()

        // Persistencia automática de borrador al avanzar
        lifecycleScope.launch {
            actaViewModel.guardarActaLocal("BORRADOR_AUTO")
        }

        // Si se seleccionó retención de vehículo en los CheckBoxes dinámicos
        if (actaViewModel.retencionVehiculo) {
            evaluarFlujoSecuestro()
        } else {
            findNavController().navigate(R.id.action_alcoholemia_to_testigos)
        }
    }

    private fun validarFormularioTest(): Boolean {
        if (binding.checkSeNegoControl.isChecked) return true

        var esValido = true

        if (binding.spinnerAlcoMarca.text.toString().trim().isEmpty()) {
            binding.spinnerAlcoMarca.error = "Seleccione una marca"
            esValido = false
        }
        if (binding.etResultado.text.toString().trim().isEmpty()) {
            binding.etResultado.error = "Ingrese el resultado (grs/l)"
            esValido = false
        }

        if (!esValido) {
            Toast.makeText(requireContext(), "Complete los campos obligatorios del test", Toast.LENGTH_SHORT).show()
        }
        return esValido
    }

    private fun validarCamposRetencion(): Boolean {
        var esValido = true
        val nombreDep = binding.spinnerDeposito.text.toString().trim()
        val depId = actaViewModel.idDepositoSeleccionado

        if (nombreDep.isEmpty()) {
            binding.spinnerDeposito.error = "El depósito es obligatorio"
            esValido = false
        } else if (depId == null || depId <= 0) {
            binding.spinnerDeposito.error = "Seleccione un depósito válido de la lista"
            esValido = false
        }

        val peritoAuto = binding.etPeritoVerificador.text.toString().trim()
        val peritoNombreManual = binding.etPeritoNombreCompleto.text.toString().trim()

        if (peritoAuto.isEmpty() && peritoNombreManual.isEmpty()) {
            binding.etPeritoVerificador.error = "Debe seleccionar o ingresar un perito"
            esValido = false
        }

        if (!esValido) {
            Toast.makeText(requireContext(), "Verifique los datos de retención", Toast.LENGTH_SHORT).show()
        }

        return esValido
    }

    private fun evaluarFlujoSecuestro() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Retención Vehicular")
            .setMessage("¿Desea realizar el inventario de secuestro ahora o derivarlo al Inspector B?")
            .setCancelable(false)
            .setPositiveButton("Hacer Ahora") { dialog, _ ->
                dialog.dismiss()
                actaViewModel.modoSecuestroDerivado = false
                findNavController().navigate(R.id.action_alcoholemia_to_secuestro)
            }
            .setNegativeButton("Derivar a Inspector B") { dialog, _ ->
                dialog.dismiss()
                actaViewModel.modoSecuestroDerivado = true

                // 🚀 ADVERTENCIA DE SINCRONIZACIÓN: Si deriva, el Inspector B solo lo verá si hay señal
                if (!isNetworkAvailable()) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Sin Conexión Detectada")
                        .setMessage("Has elegido DERIVAR el secuestro, pero el dispositivo no tiene señal.\n\nPara que el Inspector B pueda ver este acta en el sistema, deberás sincronizarla cuando recuperes conexión (se hará automáticamente en segundo plano).")
                        .setPositiveButton("Entendido") { d2, _ ->
                            d2.dismiss()
                            findNavController().navigate(R.id.action_alcoholemia_to_testigos)
                        }
                        .show()
                } else {
                    findNavController().navigate(R.id.action_alcoholemia_to_testigos)
                }
            }
            .show()
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val activeNetwork = connectivityManager.activeNetworkInfo
        return activeNetwork != null && activeNetwork.isConnected
    }

    private fun guardarEnViewModel() {
        if (binding.checkHacerTest.visibility == View.VISIBLE) {
            val textoCombo = binding.spinnerAlcoMarca.text.toString().trim()
            val marcaLimpia = if (textoCombo.contains(" (Serie:")) {
                textoCombo.substringBefore(" (Serie:")
            } else {
                textoCombo
            }

            actaViewModel.alcoMarca = marcaLimpia
            actaViewModel.alcoModelo = binding.etAlcoModelo.text.toString().trim()
            actaViewModel.alcoSerie = binding.etAlcoSerie.text.toString().trim()
            actaViewModel.alcoAprobacion = binding.etAlcoAprobacion.text.toString().trim()

            val resultadoStr = binding.etResultado.text.toString().trim().replace(",", ".")
            actaViewModel.ftResultado = resultadoStr.toDoubleOrNull() ?: 0.0
        }

        // Persistir Peritos y Depósito
        actaViewModel.peritoVerificador = binding.etPeritoVerificador.text.toString().trim()
        actaViewModel.peritoLegajo = binding.etPeritoLegajo.text.toString().trim()
        actaViewModel.peritoNombreManual = binding.etPeritoNombreCompleto.text.toString().trim()
        actaViewModel.observacionesPericia = binding.etObservacionesPericia.text.toString().trim()
        
        // El idPeritoVerificador y idDepositoSeleccionado se setean en los listeners de selección de los dropdowns
    }

    private fun recuperarDatos() {
        if (actaViewModel.tipoFormulario != TipoFormulario.INSPECCION) {
            // Cargar perito por defecto si está vacío (el inspector logueado)
            if (actaViewModel.peritoVerificador.isNullOrBlank() && actaViewModel.peritoNombreManual.isNullOrBlank()) {
                val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
                val nombre = prefs.getString("INSPECTOR_NOMBRE", "")
                val legajo = prefs.getString("INSPECTOR_LEGAJO", "")
                val idIns = prefs.getInt("INSPECTOR_ID", -1)

                actaViewModel.peritoVerificador = nombre
                actaViewModel.peritoLegajo = legajo
                actaViewModel.peritoNombreManual = nombre // Reflejamos el nombre completo abajo también
                if (idIns != -1) actaViewModel.idPeritoVerificador = idIns
            }

            binding.etPeritoVerificador.setText(actaViewModel.peritoVerificador)
            binding.etPeritoLegajo.setText(actaViewModel.peritoLegajo)
            binding.etPeritoNombreCompleto.setText(actaViewModel.peritoNombreManual)
            
            // Si es un inspector del catálogo (tiene ID), bloqueamos edición de legajo/nombre
            val esPeritoManual = !actaViewModel.peritoVerificador.isNullOrBlank() && actaViewModel.idPeritoVerificador == null
            binding.etPeritoLegajo.isEnabled = esPeritoManual
            binding.etPeritoNombreCompleto.isEnabled = esPeritoManual

            binding.etObservacionesPericia.setText(actaViewModel.observacionesPericia)
            // Nota: idPeritoVerificador se recupera implícitamente al cargar peritoVerificador y disparar el doOnTextChanged si fuera necesario, 
            // pero lo ideal es que esté en el ViewModel.


            actualizarVisibilidadCamposExtra()

            val idDep = actaViewModel.idDepositoSeleccionado
            if (idDep != null) {
                binding.spinnerDeposito.setText(actaViewModel.nombreDepositoSeleccionado, false)
            }

            val equipoSession = SessionManager.obtenerAlcoholimetro(requireContext())
            val marcaRaw = equipoSession["marca"] ?: ""
            val modelo = equipoSession["modelo"] ?: ""
            val serie = equipoSession["serie"] ?: ""
            val codHomologacion = equipoSession["codHomologacion"] ?: ""

            val marcaLimpia = if (marcaRaw.contains(" (Serie:")) {
                marcaRaw.substringBefore(" (Serie:")
            } else {
                marcaRaw
            }

            if (marcaLimpia.isNotEmpty() || serie.isNotEmpty()) {
                binding.checkHacerTest.isChecked = true
                binding.cardTest.visibility = View.VISIBLE

                binding.spinnerAlcoMarca.setText(marcaLimpia, false)
                binding.etAlcoModelo.setText(modelo)
                binding.etAlcoSerie.setText(serie)
                binding.etAlcoAprobacion.setText(codHomologacion)

                actaViewModel.hacerTestAlcoholemia = true
                actaViewModel.alcoMarca = marcaLimpia
                actaViewModel.alcoModelo = modelo
                actaViewModel.alcoSerie = serie
                actaViewModel.alcoAprobacion = codHomologacion
            } else {
                binding.checkHacerTest.isChecked = actaViewModel.hacerTestAlcoholemia
                binding.cardTest.visibility = if (actaViewModel.hacerTestAlcoholemia) View.VISIBLE else View.GONE

                binding.spinnerAlcoMarca.setText(actaViewModel.alcoMarca, false)
                binding.etAlcoModelo.setText(actaViewModel.alcoModelo)
                binding.etAlcoSerie.setText(actaViewModel.alcoSerie)
                binding.etAlcoAprobacion.setText(actaViewModel.alcoAprobacion)
            }

            if (actaViewModel.ftResultado > 0.0) {
                binding.etResultado.setText(actaViewModel.ftResultado.toString())
            } else {
                binding.etResultado.setText("")
            }

            binding.checkSeNegoControl.isChecked = actaViewModel.seNegoControl
            habilitarEscrituraCamposAlco(actaViewModel.seNegoControl)
        }
    }

    private fun limpiarCamposTest() {
        //binding.checkSeNegoControl.isChecked = false
        binding.spinnerAlcoMarca.text?.clear()
        binding.etAlcoModelo.text?.clear()
        binding.etAlcoSerie.text?.clear()
        binding.etAlcoAprobacion.text?.clear()
        binding.etResultado.text?.clear()

        actaViewModel.alcoMarca = ""
        actaViewModel.alcoModelo = ""
        actaViewModel.alcoSerie = ""
        actaViewModel.alcoAprobacion = ""
        actaViewModel.ftResultado = 0.0
    }

    private fun configurarTecladoYFocus() {
        binding.scrollAlcoholemia.setOnTouchListener { _, _ ->
            (activity as? MainActivity)?.hideKeyboard()
            false
        }

        // AutoCompleteTextViews
        binding.spinnerAlcoMarca.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.spinnerAlcoMarca.post {
                    binding.spinnerAlcoMarca.selectAll()
                }
                (v as? android.widget.AutoCompleteTextView)?.showDropDown()
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }
        binding.spinnerAlcoMarca.setOnClickListener {
            (it as? android.widget.AutoCompleteTextView)?.showDropDown()
        }

        binding.spinnerDeposito.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.spinnerDeposito.post {
                    binding.spinnerDeposito.selectAll()
                }
                (v as? android.widget.AutoCompleteTextView)?.showDropDown()
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }
        binding.spinnerDeposito.setOnClickListener {
            (it as? android.widget.AutoCompleteTextView)?.showDropDown()
        }

        // EditTexts
        binding.etResultado.setSelectAllOnFocus(true)
        binding.etResultado.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }

        // --- 6. GESTIÓN DEL TECLADO Y FOCOS ---
        binding.spinnerDeposito.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_NEXT) {
                binding.etPeritoVerificador.requestFocus()
                (binding.etPeritoVerificador as AutoCompleteTextView).showDropDown()
                true
            } else false
        }

        binding.etPeritoVerificador.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.etPeritoVerificador.post {
                    binding.etPeritoVerificador.selectAll()
                }
                (v as? AutoCompleteTextView)?.showDropDown()
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }

        binding.etPeritoVerificador.setOnClickListener {
            (it as? AutoCompleteTextView)?.showDropDown()
        }

        binding.etPeritoLegajo.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }

        binding.etPeritoNombreCompleto.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }

        binding.etObservacionesPericia.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)
            }
        }
    }

    private fun ejecutarAutoScroll(view: View) {
        binding.scrollAlcoholemia.postDelayed({
            if (_binding == null || !isAdded) return@postDelayed

            val rect = Rect()
            view.getDrawingRect(rect)
            binding.scrollAlcoholemia.offsetDescendantRectToMyCoords(view, rect)

            val density = resources.displayMetrics.density
            val offsetTop = (90 * density).toInt()

            val targetY = rect.top - offsetTop
            binding.scrollAlcoholemia.smoothScrollTo(0, targetY.coerceAtLeast(0))
        }, 500)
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

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}