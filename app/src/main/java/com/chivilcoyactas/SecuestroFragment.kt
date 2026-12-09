package com.chivilcoyactas

import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.chivilcoyactas.databinding.FragmentSecuestroBinding
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SecuestroFragment : Fragment() {

    private var _binding: FragmentSecuestroBinding? = null
    private val binding get() = _binding!!
    private val actaViewModel: ActaViewModel by activityViewModels()

    // Mapa para rastrear las Views dinámicas vinculadas a su codigo_clave
    private val mapaViewsCampos = mutableMapOf<String, View>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSecuestroBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Foco inicial en el contenedor raíz para hardware 3nStar
        binding.rootSecuestro.requestFocus()

        // Reinicio de scroll al entrar
        binding.scrollSecuestro.post {
            binding.scrollSecuestro.scrollTo(0, 0)
        }

        (activity as? MainActivity)?.actualizarProgreso(6)

        // Aplicar padding dinámico según el teclado
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollSecuestro) { v, insets ->
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val density = resources.displayMetrics.density
            val extraPadding = (32 * density).toInt()
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, imeHeight + extraPadding)
            insets
        }

        binding.tvTituloSecuestro.text = "📋 ACTA DE SECUESTRO: INVENTARIO"

        // Toggle para la sección de Interior (si aplica)
        binding.checkIncluirInterior.setOnCheckedChangeListener { _, isChecked ->
            binding.cardInterior.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        // Cargar el inventario desde Room
        cargarChecklistDinamico()

        binding.btnSiguienteSecuestro.setOnClickListener {
            guardarInventarioDinamico()
            // 🚀 PERSISTENCIA TEMPRANA: Guardar borrador antes de navegar
            lifecycleScope.launch {
                actaViewModel.guardarActaLocal("BORRADOR_AUTO")
                findNavController().navigate(R.id.action_secuestro_to_testigos)
            }
        }

        binding.btnVolverSecuestro.setOnClickListener {
            // 🚀 Si es un acta de tránsito remota, el Secuestro es la pantalla de inicio
            if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO && actaViewModel.idServer != null) {
                viewLifecycleOwner.lifecycleScope.launch {
                    actaViewModel.liberarBloqueo()
                    actaViewModel.resetearActa()
                    findNavController().navigate(R.id.hojaRutaFragment)
                }
            } else {
                guardarInventarioDinamico()
                findNavController().navigateUp()
            }
        }

        val callback = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO && actaViewModel.idServer != null) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        actaViewModel.liberarBloqueo()
                        actaViewModel.resetearActa()
                        findNavController().navigate(R.id.hojaRutaFragment)
                    }
                } else {
                    guardarInventarioDinamico()
                    findNavController().popBackStack()
                }
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)

        binding.scrollSecuestro.setOnTouchListener { _, _ ->
            (activity as? MainActivity)?.hideKeyboard()
            false
        }

        binding.btnTodosBueno.setOnClickListener { marcarTodoComo("B") }
        binding.btnTodosMalo.setOnClickListener { marcarTodoComo("M") }
    }

    private fun marcarTodoComo(estado: String) {
        mapaViewsCampos.values.forEach { view ->
            if (view is LinearLayout) {
                val rgPosee = view.findViewWithTag<RadioGroup>("rgPosee")
                val rgEstado = view.findViewWithTag<RadioGroup>("rgEstado")

                if (rgPosee != null && rgEstado != null) {
                    // Primero marcar que SI posee el elemento
                    val rbSi = rgPosee.getChildAt(0) as? RadioButton
                    if (rbSi?.isChecked == false) {
                        rbSi.isChecked = true
                    }

                    // Luego marcar el estado (Bueno o Malo)
                    val index = if (estado == "B") 0 else 1
                    val rbEstado = rgEstado.getChildAt(index) as? RadioButton
                    rbEstado?.isChecked = true
                }
            }
        }
        Toast.makeText(requireContext(), "Se marcaron todos como $estado", Toast.LENGTH_SHORT).show()
    }

    private fun cargarChecklistDinamico() {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(requireContext())
            
            // 1. Obtener ID del ViewModel
            var tipoVehiculoId = actaViewModel.idTipoVehiculoSeleccionado ?: 0
            
            // 2. Si el ID es 0, intentamos recuperarlo por el nombre (Plan B)
            if (tipoVehiculoId == 0 && actaViewModel.tipoVehiculo.isNotEmpty()) {
                val tipoEntity = db.catalogoDao().obtenerTiposVehiculos()
                    .find { it.nombre.equals(actaViewModel.tipoVehiculo, ignoreCase = true) }
                tipoVehiculoId = tipoEntity?.id ?: 0
                actaViewModel.idTipoVehiculoSeleccionado = tipoVehiculoId
            }

            // 3. Cargar checklist específico
            var itemsChecklist = db.catalogoDao().obtenerChecklistPorTipoVehiculo(tipoVehiculoId)

            // FALLBACK DE SEGURIDAD: Solo si realmente no hay nada configurado para este tipo
            if (itemsChecklist.isEmpty()) {
                android.util.Log.w("SecuestroFragment", "Checklist vacío para ID $tipoVehiculoId, usando todos.")
                itemsChecklist = db.catalogoDao().obtenerTodosLosChecklist()
            }

            withContext(Dispatchers.Main) {
                renderizarInventario(itemsChecklist)
            }
        }
    }

    private fun renderizarInventario(items: List<CheckVehicularEntity>) {
        mapaViewsCampos.clear()

        binding.containerMotor.removeAllViews()
        binding.containerExterior.removeAllViews()
        binding.containerInterior.removeAllViews()

        // Agrupamos por sector ordenado por orden_ui
        val agrupadosPorSector = items
            .sortedBy { it.ordenUi }
            .groupBy { it.sectorVehiculo?.uppercase() ?: "EXTERIOR" }

        // 1. MOTOR / BAÚL MOTOR
        val itemsMotor = (agrupadosPorSector["BAUL_MOTOR"] ?: emptyList()) + (agrupadosPorSector["MOTOR"] ?: emptyList())
        if (itemsMotor.isNotEmpty()) {
            binding.cardMotor.visibility = View.VISIBLE
            itemsMotor.forEach { item ->
                val viewCampo = crearControlDinamico(item)
                binding.containerMotor.addView(viewCampo)
                mapaViewsCampos[item.codigoClave] = viewCampo
            }
        } else {
            binding.cardMotor.visibility = View.GONE
        }

        // 2. EXTERIOR
        val itemsExterior = agrupadosPorSector["EXTERIOR"] ?: emptyList()
        if (itemsExterior.isNotEmpty()) {
            binding.cardExterior.visibility = View.VISIBLE
            itemsExterior.forEach { item ->
                val viewCampo = crearControlDinamico(item)
                binding.containerExterior.addView(viewCampo)
                mapaViewsCampos[item.codigoClave] = viewCampo
            }
        } else {
            binding.cardExterior.visibility = View.GONE
        }

        // 3. INTERIOR (Automóviles u otros con habitáculo)
        val itemsInterior = agrupadosPorSector["INTERIOR"] ?: emptyList()
        if (itemsInterior.isNotEmpty()) {
            binding.checkIncluirInterior.visibility = View.VISIBLE
            binding.cardInterior.visibility = if (binding.checkIncluirInterior.isChecked) View.VISIBLE else View.GONE

            itemsInterior.forEach { item ->
                val viewCampo = crearControlDinamico(item)
                binding.containerInterior.addView(viewCampo)
                mapaViewsCampos[item.codigoClave] = viewCampo
            }
        } else {
            // Si es Moto o no tiene ítems de interior, se oculta completamente esta sección
            binding.checkIncluirInterior.visibility = View.GONE
            binding.cardInterior.visibility = View.GONE
        }
    }

    private fun crearControlDinamico(item: CheckVehicularEntity): View {
        val valorPrevio = actaViewModel.inventarioDinamico[item.codigoClave]

        return when (item.tipoDato.uppercase()) {

            "BOOLEAN" -> {
                SwitchMaterial(requireContext()).apply {
                    text = item.etiquetaVisible
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 4, 0, 8) }
                    isChecked = valorPrevio == "S" || valorPrevio == "true"
                    setOnCheckedChangeListener { _, _ ->
                        ejecutarAutoScroll(this)
                    }
                }
            }

            "INTEGER", "NUMBER" -> {
                val itemLayout = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 8, 0, 16) }
                }

                val tvTitulo = TextView(requireContext()).apply {
                    text = item.etiquetaVisible
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    val typedValue = android.util.TypedValue()
                    context.theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true)
                    setTextColor(typedValue.data)
                    setPadding(0, 4, 0, 4)
                }
                itemLayout.addView(tvTitulo)

                val etInput = EditText(requireContext()).apply {
                    hint = "0"
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setText(valorPrevio ?: "")
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    setSelectAllOnFocus(true)
                    isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_DONE

                    setOnFocusChangeListener { v, hasFocus ->
                        if (hasFocus) {
                            ejecutarAutoScroll(v)
                            v.setBackgroundResource(R.drawable.bg_edittext_focused)
                        } else {
                            v.setBackgroundResource(0)
                        }
                    }

                    setOnEditorActionListener { _, actionId, _ ->
                        if (actionId == EditorInfo.IME_ACTION_DONE) {
                            (activity as? MainActivity)?.hideKeyboard()
                            clearFocus()
                            true
                        } else false
                    }
                }
                itemLayout.addView(etInput)
                itemLayout
            }

            else -> { // LISTA, TEXT, OPCIONES: POSEE | OBS | ESTADO
                val partes = valorPrevio?.split("|")
                val poseePrevio = partes?.getOrNull(0)
                val estadoPrevio = partes?.getOrNull(1)
                val obsPrevia = partes?.getOrNull(2) ?: ""

                val itemLayout = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 8, 0, 16) }
                }

                val tvTitulo = TextView(requireContext()).apply {
                    text = item.etiquetaVisible.uppercase()
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    val typedValue = android.util.TypedValue()
                    context.theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true)
                    setTextColor(typedValue.data)
                }
                itemLayout.addView(tvTitulo)

                val rowControles = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }

                // --- OBSERVACION ---
                val etObs = EditText(requireContext()).apply {
                    hint = "..."
                    setText(obsPrevia.uppercase())
                    textSize = 12f
                    // Forzar mayúsculas
                    filters = arrayOf(android.text.InputFilter.AllCaps())
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                    
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(8, 0, 8, 0)
                    }
                    tag = "etObs"
                    setOnFocusChangeListener { v, hasFocus -> if (hasFocus) ejecutarAutoScroll(v) }
                }

                // --- ESTADO (B/M) ---
                val rgEstado = RadioGroup(requireContext()).apply {
                    orientation = RadioGroup.HORIZONTAL
                    val rbB = RadioButton(requireContext()).apply { text = "B"; textSize = 11f; id = View.generateViewId() }
                    val rbM = RadioButton(requireContext()).apply { text = "M"; textSize = 11f; id = View.generateViewId() }
                    addView(rbB); addView(rbM)
                    
                    // Inicialmente limpios si no hay valor previo
                    if (estadoPrevio == "M") rbM.isChecked = true 
                    else if (estadoPrevio == "B") rbB.isChecked = true
                    
                    tag = "rgEstado"
                    setOnCheckedChangeListener { _, checkedId ->
                        val rb = findViewById<RadioButton>(checkedId) ?: return@setOnCheckedChangeListener
                        val estadoTxt = rb.text.toString()
                        actualizarEstiloItem(itemLayout, estadoTxt)
                        
                        val currentObs = etObs.text.toString().trim()
                        // Solo removemos si está al principio (case-insensitive)
                        val cleanObs = currentObs
                            .replaceFirst(Regex("(?i)^BUENO\\.\\s*"), "")
                            .replaceFirst(Regex("(?i)^MALO\\.\\s*"), "")
                            .trim()

                        if (estadoTxt == "M") {
                            etObs.setText("MALO. $cleanObs".uppercase())
                        } else if (estadoTxt == "B") {
                            etObs.setText("BUENO. $cleanObs".uppercase())
                        }
                    }
                }

                // --- POSEE (SI/NO) ---
                val rgPosee = RadioGroup(requireContext()).apply {
                    orientation = RadioGroup.HORIZONTAL
                    val rbSi = RadioButton(requireContext()).apply { text = "SI"; textSize = 11f; id = View.generateViewId() }
                    val rbNo = RadioButton(requireContext()).apply { text = "NO"; textSize = 11f; id = View.generateViewId() }
                    addView(rbSi); addView(rbNo)
                    
                    // Inicialmente limpios si no hay valor previo
                    if (poseePrevio == "S") rbSi.isChecked = true 
                    else if (poseePrevio == "N") rbNo.isChecked = true
                    
                    tag = "rgPosee"
                    setOnCheckedChangeListener { _, checkedId ->
                        val rb = findViewById<RadioButton>(checkedId)
                        val posee = rb?.text?.toString() == "SI"
                        
                        etObs.isEnabled = posee
                        for (i in 0 until rgEstado.childCount) {
                            rgEstado.getChildAt(i).isEnabled = posee
                        }
                        
                        if (!posee) {
                            // Si marca NO, reseteamos todo lo demás
                            rgEstado.setOnCheckedChangeListener(null) // Evitar disparar el prefijado al limpiar
                            rgEstado.clearCheck()
                            etObs.setText("")
                            actualizarEstiloItem(itemLayout, "")
                            // Reasignar el listener después de limpiar
                            rgEstado.setOnCheckedChangeListener { _, cid ->
                                val selectedRb = rgEstado.findViewById<RadioButton>(cid) ?: return@setOnCheckedChangeListener
                                val est = selectedRb.text.toString()
                                actualizarEstiloItem(itemLayout, est)
                                val curObs = etObs.text.toString().trim()
                                val clObs = curObs.replaceFirst(Regex("(?i)^BUENO\\.\\s*"), "").replaceFirst(Regex("(?i)^MALO\\.\\s*"), "").trim()
                                if (est == "M") etObs.setText("MALO. $clObs".uppercase())
                                else if (est == "B") etObs.setText("BUENO. $clObs".uppercase())
                            }
                        }
                    }
                }

                // Aplicar estado inicial de habilitación
                val inicialPosee = poseePrevio == "S"
                etObs.isEnabled = inicialPosee
                for (i in 0 until rgEstado.childCount) {
                    rgEstado.getChildAt(i).isEnabled = inicialPosee
                }

                if (estadoPrevio == "M") actualizarEstiloItem(itemLayout, "M")
                else if (estadoPrevio == "B") actualizarEstiloItem(itemLayout, "B")

                rowControles.addView(rgPosee)
                rowControles.addView(etObs)
                rowControles.addView(rgEstado)
                itemLayout.addView(rowControles)

                val divider = View(requireContext()).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { setMargins(0, 8, 0, 0) }
                    setBackgroundColor(ContextCompat.getColor(context, android.R.color.darker_gray))
                    alpha = 0.3f
                }
                itemLayout.addView(divider)

                itemLayout
            }
        }
    }

    private fun ejecutarAutoScroll(view: View) {
        binding.scrollSecuestro.postDelayed({
            if (_binding == null || !isAdded) return@postDelayed

            val rect = android.graphics.Rect()
            view.getDrawingRect(rect)
            binding.scrollSecuestro.offsetDescendantRectToMyCoords(view, rect)

            val density = resources.displayMetrics.density
            val offsetTop = (90 * density).toInt()

            val targetY = rect.top - offsetTop
            binding.scrollSecuestro.smoothScrollTo(0, targetY.coerceAtLeast(0))
        }, 500)
    }

    private fun actualizarEstiloItem(container: LinearLayout, estado: String) {
        val isDarkMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

        when {
            estado.equals("Malo", ignoreCase = true) || estado.equals("M", ignoreCase = true) -> {
                container.setBackgroundColor(if (isDarkMode) android.graphics.Color.parseColor("#442020") else android.graphics.Color.parseColor("#FFF1F1"))
            }
            estado.equals("Bueno", ignoreCase = true) || estado.equals("B", ignoreCase = true) -> {
                container.setBackgroundColor(if (isDarkMode) android.graphics.Color.parseColor("#203320") else android.graphics.Color.parseColor("#F1FFF1"))
            }
            else -> {
                container.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        }
    }

    private fun guardarInventarioDinamico() {
        actaViewModel.inventarioDinamico.clear()

        mapaViewsCampos.forEach { (codigoClave, view) ->
            val valor: String = when (view) {
                is LinearLayout -> {
                    val rgPosee = view.findViewWithTag<RadioGroup>("rgPosee")
                    val rgEstado = view.findViewWithTag<RadioGroup>("rgEstado")
                    val etObs = view.findViewWithTag<EditText>("etObs")

                    if (rgPosee != null && rgEstado != null && etObs != null) {
                        val posee = if (rgPosee.checkedRadioButtonId != -1) {
                            val rb = rgPosee.findViewById<RadioButton>(rgPosee.checkedRadioButtonId)
                            if (rb?.text == "SI") "S" else "N"
                        } else "N"

                        val estado = if (rgEstado.checkedRadioButtonId != -1) {
                            val rb = rgEstado.findViewById<RadioButton>(rgEstado.checkedRadioButtonId)
                            rb?.text?.toString() ?: ""
                        } else ""

                        val obs = etObs.text.toString().trim().uppercase()
                        "$posee|$estado|$obs"
                    } else {
                        // Fallback para INTEGER/NUMBER o layouts de una sola vista
                        val editText = view.children.filterIsInstance<EditText>().firstOrNull()
                        editText?.text?.toString()?.trim() ?: ""
                    }
                }
                is SwitchMaterial -> if (view.isChecked) "S" else "N"
                is EditText -> view.text.toString().trim()
                else -> ""
            }

            if (valor.isNotEmpty()) {
                actaViewModel.inventarioDinamico[codigoClave] = valor
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
