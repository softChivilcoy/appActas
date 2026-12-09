package com.chivilcoyactas

import android.graphics.Rect
import android.os.Bundle
import android.text.InputFilter
import android.util.Log
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Filter
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.chivilcoyactas.databinding.FragmentTestigosBinding
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

class TestigosFragment : Fragment() {

    private var testigoActualEscaneando = 1 // Para saber si cargar en el 1 o en el 2

    private val actaViewModel: ActaViewModel by activityViewModels()

    private var _binding: FragmentTestigosBinding? = null
    private val binding get() = _binding!!

    private val barcodeLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents == null) {
            Toast.makeText(requireContext(), "Escaneo cancelado", Toast.LENGTH_LONG).show()
        } else {
            parsearDatosDNI(result.contents)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTestigosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Foco inicial en el contenedor raíz para hardware 3nStar
        binding.rootTestigos.requestFocus()

        // Forzar scroll al inicio al entrar o volver
        binding.scrollTestigos.post {
            binding.scrollTestigos.scrollTo(0, 0)
        }

        // Aplicar padding dinámico según el teclado
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollTestigos) { v, insets ->
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val density = resources.displayMetrics.density
            val extraPadding = (32 * density).toInt()
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, imeHeight + extraPadding)
            insets
        }

        // Ajustar el número de paso según el área
        if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
            (activity as? MainActivity)?.actualizarProgreso(5)
        } else {
            (activity as? MainActivity)?.actualizarProgreso(7)
        }

        val autoFilterUpper = InputFilter.AllCaps()

        binding.etTestigo1Calle.filters = arrayOf(autoFilterUpper)
        binding.etTestigo2Calle.filters = arrayOf(autoFilterUpper)

        // 🚀 OBSERVAMOS LAS CALLES PRE-CARGADAS (OFFLOADING DEL MAIN THREAD)
        actaViewModel.callesStrings.observe(viewLifecycleOwner) { calles ->
            if (calles.isNullOrEmpty()) return@observe
            val adapterCalles = crearAdapterLimitado(calles)
            binding.etTestigo1Calle.setAdapter(adapterCalles)
            binding.etTestigo2Calle.setAdapter(adapterCalles)
        }

        // 🚀 Limitar la altura física del dropdown para mostrar ~4 items y habilitar scroll
        val dropDownHeight = (200 * resources.displayMetrics.density).toInt()
        binding.etTestigo1Calle.dropDownHeight = dropDownHeight
        binding.etTestigo2Calle.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo1Pais.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo2Pais.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo1Provincia.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo2Provincia.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo1Localidad.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo2Localidad.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo1Partido.dropDownHeight = dropDownHeight
        binding.autoCompleteTestigo2Partido.dropDownHeight = dropDownHeight

        // Sugerir a partir de la primera letra tipeada
        binding.etTestigo1Calle.threshold = 1
        binding.etTestigo2Calle.threshold = 1

        // 4. Si toca el campo, mostrar todas las sugerencias
        binding.etTestigo1Calle.setOnClickListener {
            binding.etTestigo1Calle.showDropDown()
        }
        binding.etTestigo2Calle.setOnClickListener {
            binding.etTestigo2Calle.showDropDown()
        }

        binding.etTestigo1Calle.setOnItemClickListener { _, _, _, _ ->
            binding.etTestigo1CalleNro.requestFocus()
        }

        binding.etTestigo2Calle.setOnItemClickListener { _, _, _, _ ->
            binding.etTestigo2CalleNro.requestFocus()
        }

        // 1. Lógica del botón Agregar
        binding.btnAgregarTestigo.setOnClickListener {
            if (binding.cardTestigo1.visibility == View.GONE) {
                binding.cardTestigo1.visibility = View.VISIBLE
                binding.btnEscanearDniTestigo.visibility = View.VISIBLE
                binding.etTestigo1Dni.requestFocus()
                (activity as? MainActivity)?.mostrarTeclado(binding.etTestigo1Dni)
                testigoActualEscaneando = 1
            } else if (binding.cardTestigo2.visibility == View.GONE) {
                binding.cardTestigo2.visibility = View.VISIBLE
                testigoActualEscaneando = 2
                binding.btnAgregarTestigo.visibility = View.GONE
                binding.etTestigo2Dni.requestFocus()
                (activity as? MainActivity)?.mostrarTeclado(binding.etTestigo2Dni)
            }
        }

        // Al presionar Escanear
        binding.btnEscanearDniTestigo.setOnClickListener {
            val options = ScanOptions()
            options.setDesiredBarcodeFormats(ScanOptions.ALL_CODE_TYPES)
            options.setPrompt("ALEJE EL DNI (5-10 cm) HASTA QUE HAGA FOCO")
            options.setBeepEnabled(true)
            options.setOrientationLocked(false)
            options.setBarcodeImageEnabled(false)
            options.setTorchEnabled(false)
            barcodeLauncher.launch(options)
        }

        // Ocultar teclado al tocar fuera de los campos
        binding.scrollTestigos.setOnTouchListener { _, _ ->
            (activity as? MainActivity)?.hideKeyboard()
            binding.contenedorPrincipalTestigos.requestFocus()
            false
        }



        binding.btnAgregarTestigo.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                binding.scrollTestigos.postDelayed({
                    binding.scrollTestigos.smoothScrollTo(0, v.top - 100)
                }, 200)
            }
        }

        // Testigo 1. Nro Calle PResionar Eneter
        binding.etTestigo1CalleNro.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_NEXT ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {

                (activity as? MainActivity)?.hideKeyboard()
                binding.etTestigo1CalleNro.clearFocus()
                true
            } else {
                false
            }
        }

        // Lógica de eliminación de testigos
        binding.btnEliminarTestigo1.setOnClickListener {
            // Limpiar datos en ViewModel
            actaViewModel.Testigo1Dni = ""
            actaViewModel.Testigo1Nombre = ""
            actaViewModel.Testigo1Pais = "ARGENTINA"
            actaViewModel.Testigo1Provincia = ""
            actaViewModel.Testigo1Partido = ""
            actaViewModel.Testigo1Calle = ""
            actaViewModel.Testigo1CalleNro = ""
            actaViewModel.Testigo1Localidad = ""
            actaViewModel.Testigo1Cp = ""
            actaViewModel.Testigo1IdProvincia = null
            actaViewModel.Testigo1IdPartido = null
            actaViewModel.Testigo1IdLocalidad = null

            // Limpiar UI
            binding.etTestigo1Dni.setText("")
            binding.etTestigo1Nombre.setText("")
            binding.etTestigo1Calle.setText("")
            binding.etTestigo1CalleNro.setText("")
            binding.autoCompleteTestigo1Provincia.setText("BUENOS AIRES", false)
            binding.autoCompleteTestigo1Partido.setText("CHIVILCOY", false)
            binding.autoCompleteTestigo1Pais.setText("ARGENTINA", false)
            binding.autoCompleteTestigo1Localidad.setText("CHIVILCOY", false)
            binding.etTestigo1Cp.setText("6620")
            actaViewModel.Testigo1IdPais = 1
            actualizarTextoResumenUbicacion()

            binding.cardTestigo1.visibility = View.GONE
            
            if (binding.cardTestigo2.visibility == View.GONE) {
                binding.btnEscanearDniTestigo.visibility = View.GONE
            }
            binding.btnAgregarTestigo.visibility = View.VISIBLE
        }

        binding.btnEliminarTestigo2.setOnClickListener {
            // Limpiar datos en ViewModel
            actaViewModel.Testigo2Dni = ""
            actaViewModel.Testigo2Nombre = ""
            actaViewModel.Testigo2Pais = "ARGENTINA"
            actaViewModel.Testigo2Provincia = ""
            actaViewModel.Testigo2Partido = ""
            actaViewModel.Testigo2Calle = ""
            actaViewModel.Testigo2CalleNro = ""
            actaViewModel.Testigo2Localidad = ""
            actaViewModel.Testigo2Cp = ""
            actaViewModel.Testigo2IdProvincia = null
            actaViewModel.Testigo2IdPartido = null
            actaViewModel.Testigo2IdLocalidad = null

            // Limpiar UI
            binding.etTestigo2Dni.setText("")
            binding.etTestigo2Nombre.setText("")
            binding.etTestigo2Calle.setText("")
            binding.etTestigo2CalleNro.setText("")
            binding.autoCompleteTestigo2Provincia.setText("BUENOS AIRES", false)
            binding.autoCompleteTestigo2Partido.setText("CHIVILCOY", false)
            binding.autoCompleteTestigo2Pais.setText("ARGENTINA", false)
            binding.autoCompleteTestigo2Localidad.setText("CHIVILCOY", false)
            binding.etTestigo2Cp.setText("6620")
            actaViewModel.Testigo2IdPais = 1
            actualizarTextoResumenUbicacionT2()

            binding.cardTestigo2.visibility = View.GONE
            binding.btnAgregarTestigo.visibility = View.VISIBLE
        }


        // ==========================================
        // 🚀 COMBOS DINÁMICOS OPTIMIZADOS (VIEWMODEL CACHE)
        // ==========================================

        // 1. Carga de Países y Provincias pre-formateadas
        actaViewModel.paisesStrings.observe(viewLifecycleOwner) { nombresPaises ->
            if (nombresPaises.isNullOrEmpty()) return@observe
            val adapterPais = crearAdapterLimitado(nombresPaises)
            
            binding.autoCompleteTestigo1Pais.setAdapter(adapterPais)
            binding.autoCompleteTestigo2Pais.setAdapter(adapterPais)
        }

        actaViewModel.provinciasStrings.observe(viewLifecycleOwner) { nombresProvincias ->
            if (nombresProvincias.isNullOrEmpty()) return@observe
            val adapterProvincia = crearAdapterLimitado(nombresProvincias)
            
            binding.autoCompleteTestigo1Provincia.setAdapter(adapterProvincia)
            binding.autoCompleteTestigo2Provincia.setAdapter(adapterProvincia)

            if (actaViewModel.Testigo1Provincia.isNotEmpty()) {
                binding.autoCompleteTestigo1Provincia.setText(actaViewModel.Testigo1Provincia, false)
            }
            if (actaViewModel.Testigo2Provincia.isNotEmpty()) {
                binding.autoCompleteTestigo2Provincia.setText(actaViewModel.Testigo2Provincia, false)
            }
        }

        actaViewModel.partidosStrings.observe(viewLifecycleOwner) { partidos ->
            if (partidos.isNullOrEmpty()) return@observe
            val adapterPartido = crearAdapterLimitado(partidos)
            binding.autoCompleteTestigo1Partido.setAdapter(adapterPartido)
            binding.autoCompleteTestigo2Partido.setAdapter(adapterPartido)

            if (actaViewModel.Testigo1Partido.isNotEmpty()) {
                binding.autoCompleteTestigo1Partido.setText(actaViewModel.Testigo1Partido, false)
            }
            if (actaViewModel.Testigo2Partido.isNotEmpty()) {
                binding.autoCompleteTestigo2Partido.setText(actaViewModel.Testigo2Partido, false)
            }
        }

        actaViewModel.localidadesStrings.observe(viewLifecycleOwner) { localidades ->
            if (localidades.isNullOrEmpty()) return@observe
            
            if (actaViewModel.Testigo1IdPartido == null) {
                configurarAutoCompleteLocalidad(binding.autoCompleteTestigo1Localidad as MaterialAutoCompleteTextView, localidades, 1)
            }
            if (actaViewModel.Testigo2IdPartido == null) {
                configurarAutoCompleteLocalidad(binding.autoCompleteTestigo2Localidad as MaterialAutoCompleteTextView, localidades, 2)
            }
        }

        // --- LÓGICA TESTIGO 1 ---
        binding.autoCompleteTestigo1Pais.setOnItemClickListener { parent, _, position, _ ->
            val paisSeleccionado = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo1Pais = paisSeleccionado
            val objetoPais = actaViewModel.todosLosPaises.value?.find { it.nombre.uppercase() == paisSeleccionado }
            val paisId = objetoPais?.id ?: 32
            actaViewModel.Testigo1IdPais = paisId

            binding.autoCompleteTestigo1Provincia.setText("", false)
            actaViewModel.Testigo1Provincia = ""
            actaViewModel.Testigo1IdProvincia = null
            binding.autoCompleteTestigo1Partido.setText("", false)
            actaViewModel.Testigo1Partido = ""
            actaViewModel.Testigo1IdPartido = null
            binding.autoCompleteTestigo1Localidad.setText("", false)
            actaViewModel.Testigo1Localidad = ""
            actaViewModel.Testigo1IdLocalidad = null

            lifecycleScope.launch {
                val provincias = AppDatabase.getDatabase(requireContext()).catalogoDao().obtenerProvinciasPorPais(paisId)
                val nombresProvincias = provincias.map { it.nombre.uppercase() }
                binding.autoCompleteTestigo1Provincia.setAdapter(crearAdapterLimitado(nombresProvincias))
            }
            actualizarTextoResumenUbicacion()
            binding.autoCompleteTestigo1Provincia.requestFocus()
        }

        binding.autoCompleteTestigo1Pais.doAfterTextChanged {
            if (binding.autoCompleteTestigo1Pais.hasFocus()) {
                actaViewModel.Testigo1IdPais = null
                binding.autoCompleteTestigo1Provincia.setText("", false)
                actaViewModel.Testigo1IdProvincia = null
                binding.autoCompleteTestigo1Partido.setText("", false)
                actaViewModel.Testigo1IdPartido = null
                binding.autoCompleteTestigo1Localidad.setText("", false)
                actaViewModel.Testigo1IdLocalidad = null
            }
            actualizarTextoResumenUbicacion()
        }

        binding.autoCompleteTestigo1Provincia.doAfterTextChanged {
            if (binding.autoCompleteTestigo1Provincia.hasFocus()) {
                actaViewModel.Testigo1IdProvincia = null
                binding.autoCompleteTestigo1Partido.setText("", false)
                actaViewModel.Testigo1IdPartido = null
                binding.autoCompleteTestigo1Localidad.setText("", false)
                actaViewModel.Testigo1IdLocalidad = null
            }
            actualizarTextoResumenUbicacion()
        }

        binding.autoCompleteTestigo1Provincia.setOnItemClickListener { parent, _, position, _ ->
            val provSeleccionada = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo1Provincia = provSeleccionada

            val objetoProvincia = actaViewModel.todasLasProvincias.value?.find { it.nombre.uppercase() == provSeleccionada }
            val provinciaId = objetoProvincia?.id ?: 0
            actaViewModel.Testigo1IdProvincia = provinciaId

            binding.autoCompleteTestigo1Partido.setText("", false)
            actaViewModel.Testigo1Partido = ""
            actaViewModel.Testigo1IdPartido = null
            binding.autoCompleteTestigo1Localidad.setText("", false)
            actaViewModel.Testigo1Localidad = ""
            actaViewModel.Testigo1IdLocalidad = null

            lifecycleScope.launch {
                val partidosFiltrados = AppDatabase.getDatabase(requireContext())
                    .catalogoDao()
                    .obtenerPartidosPorProvincia(provinciaId)

                val nombresPartidos = partidosFiltrados.map { it.nombre.uppercase() }
                binding.autoCompleteTestigo1Partido.setAdapter(crearAdapterLimitado(nombresPartidos))

                if (binding.autoCompleteTestigo1Partido.hasFocus()) {
                    binding.autoCompleteTestigo1Partido.showDropDown()
                }
            }
            actualizarTextoResumenUbicacion()
            binding.autoCompleteTestigo1Partido.requestFocus()
        }

        binding.autoCompleteTestigo1Partido.doAfterTextChanged {
            if (binding.autoCompleteTestigo1Partido.hasFocus()) {
                actaViewModel.Testigo1IdPartido = null
                binding.autoCompleteTestigo1Localidad.setText("", false)
                actaViewModel.Testigo1IdLocalidad = null
                configurarValidacionCalle(1)
            }
            actualizarTextoResumenUbicacion()
        }

        binding.autoCompleteTestigo1Partido.setOnItemClickListener { parent, _, position, _ ->
            val partSeleccionado = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo1Partido = partSeleccionado

            val objetoPartido = actaViewModel.todosLosPartidos.value?.find { it.nombre.uppercase() == partSeleccionado }
            val partidoId = objetoPartido?.id ?: 0
            actaViewModel.Testigo1IdPartido = partidoId

            binding.autoCompleteTestigo1Localidad.setText("", false)
            actaViewModel.Testigo1Localidad = ""
            actaViewModel.Testigo1IdLocalidad = null

            lifecycleScope.launch {
                val localidadesFiltradas = AppDatabase.getDatabase(requireContext())
                    .catalogoDao()
                    .obtenerLocalidadesPorPartido(partidoId)

                val nombresLocalidades = localidadesFiltradas.map { it.nombre.uppercase() }

                configurarAutoCompleteLocalidad(
                    binding.autoCompleteTestigo1Localidad as MaterialAutoCompleteTextView,
                    nombresLocalidades,
                    1
                )

                if (binding.autoCompleteTestigo1Localidad.hasFocus()) {
                    binding.autoCompleteTestigo1Localidad.showDropDown()
                }
            }
            configurarValidacionCalle(1)
            actualizarTextoResumenUbicacion()
            binding.autoCompleteTestigo1Localidad.requestFocus()
        }

        binding.autoCompleteTestigo1Localidad.doAfterTextChanged {
            if (binding.autoCompleteTestigo1Localidad.hasFocus()) {
                actaViewModel.Testigo1IdLocalidad = null
                configurarValidacionCalle(1)
            }
            actualizarTextoResumenUbicacion()
        }

        binding.autoCompleteTestigo1Localidad.setOnItemClickListener { parent, _, position, _ ->
            val locSeleccionada = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo1Localidad = locSeleccionada

            lifecycleScope.launch {
                val dao = AppDatabase.getDatabase(requireContext()).catalogoDao()
                val provinciaId = actaViewModel.Testigo1IdProvincia ?: 0
                val localidades = dao.obtenerLocalidadesPorProvincia(provinciaId)
                val objetoLocalidad = localidades.find { it.nombre.equals(locSeleccionada, ignoreCase = true) }
                val locId = objetoLocalidad?.id
                actaViewModel.Testigo1IdLocalidad = locId

                if (locId != null) {
                    val cps = dao.obtenerCpostalPorLocalidad(locId)
                    if (cps.isNotEmpty()) {
                        binding.etTestigo1Cp.setText(cps[0].codigo)
                    }
                }
                actualizarTextoResumenUbicacion()
            }
            binding.etTestigo1Cp.requestFocus()
        }

        // 3. Al presionar "Hecho / Enter" en C.P. -> Oculta el teclado
        binding.etTestigo1Cp.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {

                actualizarTextoResumenUbicacion()
                (activity as? MainActivity)?.hideKeyboard()
                binding.etTestigo1Cp.clearFocus()
                true
            } else {
                false
            }
        }




        // --- LÓGICA TESTIGO 2 ---
        binding.autoCompleteTestigo2Pais.setOnItemClickListener { parent, _, position, _ ->
            val paisSeleccionado = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo2Pais = paisSeleccionado
            val objetoPais = actaViewModel.todosLosPaises.value?.find { it.nombre.uppercase() == paisSeleccionado }
            val paisId = objetoPais?.id ?: 32
            actaViewModel.Testigo2IdPais = paisId

            binding.autoCompleteTestigo2Provincia.setText("", false)
            actaViewModel.Testigo2Provincia = ""
            actaViewModel.Testigo2IdProvincia = null
            binding.autoCompleteTestigo2Partido.setText("", false)
            actaViewModel.Testigo2Partido = ""
            actaViewModel.Testigo2IdPartido = null
            binding.autoCompleteTestigo2Localidad.setText("", false)
            actaViewModel.Testigo2Localidad = ""
            actaViewModel.Testigo2IdLocalidad = null

            lifecycleScope.launch {
                val provincias = AppDatabase.getDatabase(requireContext()).catalogoDao().obtenerProvinciasPorPais(paisId)
                val nombresProvincias = provincias.map { it.nombre.uppercase() }
                binding.autoCompleteTestigo2Provincia.setAdapter(crearAdapterLimitado(nombresProvincias))
            }
            actualizarTextoResumenUbicacionT2()
            binding.autoCompleteTestigo2Provincia.requestFocus()
        }

        binding.autoCompleteTestigo2Pais.doAfterTextChanged {
            if (binding.autoCompleteTestigo2Pais.hasFocus()) {
                actaViewModel.Testigo2IdPais = null
                binding.autoCompleteTestigo2Provincia.setText("", false)
                actaViewModel.Testigo2IdProvincia = null
                binding.autoCompleteTestigo2Partido.setText("", false)
                actaViewModel.Testigo2IdPartido = null
                binding.autoCompleteTestigo2Localidad.setText("", false)
                actaViewModel.Testigo2IdLocalidad = null
            }
            actualizarTextoResumenUbicacionT2()
        }

        binding.autoCompleteTestigo2Provincia.doAfterTextChanged {
            if (binding.autoCompleteTestigo2Provincia.hasFocus()) {
                actaViewModel.Testigo2IdProvincia = null
                binding.autoCompleteTestigo2Partido.setText("", false)
                actaViewModel.Testigo2IdPartido = null
                binding.autoCompleteTestigo2Localidad.setText("", false)
                actaViewModel.Testigo2IdLocalidad = null
            }
            actualizarTextoResumenUbicacionT2()
        }

        binding.autoCompleteTestigo2Provincia.setOnItemClickListener { parent, _, position, _ ->
            val provSeleccionada = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo2Provincia = provSeleccionada

            val objetoProvincia = actaViewModel.todasLasProvincias.value?.find { it.nombre.uppercase() == provSeleccionada }
            val provinciaId = objetoProvincia?.id ?: 0
            actaViewModel.Testigo2IdProvincia = provinciaId

            binding.autoCompleteTestigo2Partido.setText("", false)
            actaViewModel.Testigo2Partido = ""
            actaViewModel.Testigo2IdPartido = null
            binding.autoCompleteTestigo2Localidad.setText("", false)
            actaViewModel.Testigo2Localidad = ""
            actaViewModel.Testigo2IdLocalidad = null

            lifecycleScope.launch {
                val partidosFiltrados = AppDatabase.getDatabase(requireContext())
                    .catalogoDao()
                    .obtenerPartidosPorProvincia(provinciaId)

                val nombresPartidos = partidosFiltrados.map { it.nombre.uppercase() }
                binding.autoCompleteTestigo2Partido.setAdapter(crearAdapterLimitado(nombresPartidos))

                if (binding.autoCompleteTestigo2Partido.hasFocus()) {
                    binding.autoCompleteTestigo2Partido.showDropDown()
                }
            }
            actualizarTextoResumenUbicacionT2()
            binding.autoCompleteTestigo2Partido.requestFocus()
        }

        binding.autoCompleteTestigo2Partido.doAfterTextChanged {
            if (binding.autoCompleteTestigo2Partido.hasFocus()) {
                actaViewModel.Testigo2IdPartido = null
                binding.autoCompleteTestigo2Localidad.setText("", false)
                actaViewModel.Testigo2IdLocalidad = null
                configurarValidacionCalle(2)
            }
            actualizarTextoResumenUbicacionT2()
        }

        binding.autoCompleteTestigo2Partido.setOnItemClickListener { parent, _, position, _ ->
            val partSeleccionado = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo2Partido = partSeleccionado

            val objetoPartido = actaViewModel.todosLosPartidos.value?.find { it.nombre.uppercase() == partSeleccionado }
            val partidoId = objetoPartido?.id ?: 0
            actaViewModel.Testigo2IdPartido = partidoId

            binding.autoCompleteTestigo2Localidad.setText("", false)
            actaViewModel.Testigo2Localidad = ""
            actaViewModel.Testigo2IdLocalidad = null

            lifecycleScope.launch {
                val localidadesFiltradas = AppDatabase.getDatabase(requireContext())
                    .catalogoDao()
                    .obtenerLocalidadesPorPartido(partidoId)

                val nombresLocalidades = localidadesFiltradas.map { it.nombre.uppercase() }

                configurarAutoCompleteLocalidad(
                    binding.autoCompleteTestigo2Localidad as MaterialAutoCompleteTextView,
                    nombresLocalidades,
                    2
                )

                if (binding.autoCompleteTestigo2Localidad.hasFocus()) {
                    binding.autoCompleteTestigo2Localidad.showDropDown()
                }
            }
            configurarValidacionCalle(2)
            actualizarTextoResumenUbicacionT2()
            binding.autoCompleteTestigo2Localidad.requestFocus()
        }

        binding.autoCompleteTestigo2Localidad.doAfterTextChanged {
            if (binding.autoCompleteTestigo2Localidad.hasFocus()) {
                actaViewModel.Testigo2IdLocalidad = null
                configurarValidacionCalle(2)
            }
            actualizarTextoResumenUbicacionT2()
        }

        binding.autoCompleteTestigo2Localidad.setOnItemClickListener { parent, _, position, _ ->
            val locSeleccionada = parent.getItemAtPosition(position).toString()
            actaViewModel.Testigo2Localidad = locSeleccionada

            lifecycleScope.launch {
                val dao = AppDatabase.getDatabase(requireContext()).catalogoDao()
                val provinciaId = actaViewModel.Testigo2IdProvincia ?: 0
                val localidades = dao.obtenerLocalidadesPorProvincia(provinciaId)
                val objetoLocalidad = localidades.find { it.nombre.equals(locSeleccionada, ignoreCase = true) }
                val locId = objetoLocalidad?.id
                actaViewModel.Testigo2IdLocalidad = locId

                if (locId != null) {
                    val cps = dao.obtenerCpostalPorLocalidad(locId)
                    if (cps.isNotEmpty()) {
                        binding.etTestigo2Cp.setText(cps[0].codigo)
                    }
                }
                actualizarTextoResumenUbicacionT2()
            }
            binding.etTestigo2Cp.requestFocus()
        }

        // 3. Al presionar "Hecho / Enter" en C.P. -> Oculta el teclado
        binding.etTestigo2Cp.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {

                actualizarTextoResumenUbicacionT2()
                (activity as? MainActivity)?.hideKeyboard()
                binding.etTestigo2Cp.clearFocus()
                true
            } else {
                false
            }
        }


        // Nro Calle PResionar Eneter
        binding.etTestigo2CalleNro.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {

                (activity as? MainActivity)?.hideKeyboard()
                binding.etTestigo2CalleNro.clearFocus()
                true
            } else {
                false
            }
        }

        // 6. UBicacion Provincia.Localidad
        //TESTIGO 1
        // Mostrar / Ocultar ubicación avanzada
        binding.cardUbicacionTestigo1.setOnClickListener {
            if (binding.containerUbicacionExtraTestigo1.visibility == View.GONE) {
                binding.containerUbicacionExtraTestigo1.visibility = View.VISIBLE
                binding.autoCompleteTestigo1Provincia.requestFocus()
            } else {
                binding.containerUbicacionExtraTestigo1.visibility = View.GONE
            }
        }

        //TESTIGO 2
        // Mostrar / Ocultar ubicación avanzada
        binding.cardUbicacionTestigo2.setOnClickListener {
            if (binding.containerUbicacionExtraTestigo2.visibility == View.GONE) {
                binding.containerUbicacionExtraTestigo2.visibility = View.VISIBLE
                binding.autoCompleteTestigo2Provincia.requestFocus()
            } else {
                binding.containerUbicacionExtraTestigo2.visibility = View.GONE
            }
        }

        vincularBotones()
        recuperarDatosDeCaja()

        setupFocusListeners()
    }

    private fun setupFocusListeners() {
        // AutoCompleteTextViews
        // Nota: Localidad se maneja por separado vía configurarAutoCompleteLocalidad para validación dinámica
        val combos = listOf(
            binding.etTestigo1Calle,
            binding.autoCompleteTestigo1Pais,
            binding.autoCompleteTestigo1Provincia,
            binding.autoCompleteTestigo1Partido,
            binding.etTestigo2Calle,
            binding.autoCompleteTestigo2Pais,
            binding.autoCompleteTestigo2Provincia,
            binding.autoCompleteTestigo2Partido
        )
        combos.forEach { combo ->
            combo.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    (v as? android.widget.AutoCompleteTextView)?.showDropDown()
                    
                    // Selección automática del texto
                    (v as? android.widget.EditText)?.let { et ->
                        if (et.text.isNotEmpty()) {
                            et.post { et.selectAll() }
                        }
                    }
                    
                    ejecutarAutoScroll(v)
                    v.setBackgroundResource(R.drawable.bg_edittext_focused)
                } else {
                    v.setBackgroundResource(0)
                    
                    // Solo normalizamos a mayúsculas si el usuario escribió algo,
                    // pero permitimos que mantenga su entrada manual aunque no esté en el catálogo.
                    if (v.id == R.id.etTestigo1Calle || v.id == R.id.etTestigo2Calle) {
                        val et = v as android.widget.AutoCompleteTextView
                        val texto = et.text.toString().trim().uppercase()
                        if (texto.isNotEmpty()) {
                            et.setText(texto)
                        }
                    }
                }
            }
            combo.setOnClickListener {
                (it as? android.widget.AutoCompleteTextView)?.showDropDown()
            }
        }

        // EditTexts
        val edits = listOf(
            binding.etTestigo1Dni,
            binding.etTestigo1Nombre,
            binding.etTestigo1CalleNro,
            binding.etTestigo1Cp,
            binding.etTestigo2Dni,
            binding.etTestigo2Nombre,
            binding.etTestigo2CalleNro,
            binding.etTestigo2Cp
        )
        edits.forEach { edit ->
            edit.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    if (edit.text?.isNotEmpty() == true) {
                        edit.post { edit.selectAll() }
                    }
                    ejecutarAutoScroll(v)
                    v.setBackgroundResource(R.drawable.bg_edittext_focused)
                } else {
                    v.setBackgroundResource(0)
                }
            }
        }
    }

    private fun ejecutarAutoScroll(view: View) {
        binding.scrollTestigos.postDelayed({
            if (_binding == null || !isAdded) return@postDelayed

            val rect = Rect()
            view.getDrawingRect(rect)
            binding.scrollTestigos.offsetDescendantRectToMyCoords(view, rect)

            val density = resources.displayMetrics.density
            val offsetTop = (90 * density).toInt()

            val targetY = rect.top - offsetTop
            binding.scrollTestigos.smoothScrollTo(0, targetY.coerceAtLeast(0))
        }, 500)
    }

    private fun vincularBotones() {
        binding.btnVolverTestigos.setOnClickListener { findNavController().navigateUp() }

        binding.btnSiguienteTestigos.setOnClickListener {
            // Guardamos todo en el ViewModel
            actaViewModel.Testigo1Dni = binding.etTestigo1Dni.text.toString()
            actaViewModel.Testigo1Nombre = binding.etTestigo1Nombre.text.toString()
            actaViewModel.Testigo1Pais = binding.autoCompleteTestigo1Pais.text.toString()
            actaViewModel.Testigo1Provincia = binding.autoCompleteTestigo1Provincia.text.toString()
            actaViewModel.Testigo1Partido = binding.autoCompleteTestigo1Partido.text.toString()
            actaViewModel.Testigo1Calle = binding.etTestigo1Calle.text.toString().uppercase()
            actaViewModel.Testigo1Localidad = binding.autoCompleteTestigo1Localidad.text.toString()
            actaViewModel.Testigo1Cp = binding.etTestigo1Cp.text.toString()

            actaViewModel.Testigo2Dni = binding.etTestigo2Dni.text.toString()
            actaViewModel.Testigo2Nombre = binding.etTestigo2Nombre.text.toString()
            actaViewModel.Testigo2Pais = binding.autoCompleteTestigo2Pais.text.toString()
            actaViewModel.Testigo2Provincia = binding.autoCompleteTestigo2Provincia.text.toString()
            actaViewModel.Testigo2Partido = binding.autoCompleteTestigo2Partido.text.toString()
            actaViewModel.Testigo2Calle = binding.etTestigo2Calle.text.toString().uppercase()
            actaViewModel.Testigo2Localidad = binding.autoCompleteTestigo2Localidad.text.toString()
            actaViewModel.Testigo2Cp = binding.etTestigo2Cp.text.toString()

            // 🚀 PERSISTENCIA TEMPRANA: Guardar borrador antes de navegar
            lifecycleScope.launch {
                actaViewModel.guardarActaLocal("BORRADOR_AUTO")
                findNavController().navigate(R.id.action_testigos_to_fotos)
            }
        }
    }

    /**
     * Carga asíncrona de localidades en el AutoCompleteTextView según el partido elegido
     */
    private fun cargarLocalidadesPorPartidoNombre(nombrePartido: String, numeroTestigo: Int) {
        lifecycleScope.launch {
            val objetoPartido = actaViewModel.todosLosPartidos.value?.find {
                it.nombre.equals(nombrePartido, ignoreCase = true)
            }
            val partidoId = objetoPartido?.id ?: 0

            val localidadesFiltradas = AppDatabase.getDatabase(requireContext())
                .catalogoDao()
                .obtenerLocalidadesPorPartido(partidoId)

            val nombresLocalidades = localidadesFiltradas.map { it.nombre.uppercase() }
            
            if (numeroTestigo == 1) {
                configurarAutoCompleteLocalidad(binding.autoCompleteTestigo1Localidad, nombresLocalidades, 1)
            } else {
                configurarAutoCompleteLocalidad(binding.autoCompleteTestigo2Localidad, nombresLocalidades, 2)
            }
        }
    }

    private fun configurarValidacionCalle(numeroTestigo: Int) {
        val partido = if (numeroTestigo == 1) binding.autoCompleteTestigo1Partido.text.toString() else binding.autoCompleteTestigo2Partido.text.toString()
        val localidad = if (numeroTestigo == 1) binding.autoCompleteTestigo1Localidad.text.toString() else binding.autoCompleteTestigo2Localidad.text.toString()
        val autoCompleteCalle = if (numeroTestigo == 1) binding.etTestigo1Calle else binding.etTestigo2Calle

        if (partido.equals("CHIVILCOY", ignoreCase = true) && localidad.equals("CHIVILCOY", ignoreCase = true)) {
            // Validación estricta contra catálogo
            autoCompleteCalle.setValidator(object : android.widget.AutoCompleteTextView.Validator {
                override fun isValid(text: CharSequence?): Boolean {
                    val validas = actaViewModel.callesStrings.value ?: emptyList()
                    return validas.any { it.equals(text?.toString(), ignoreCase = true) }
                }
                override fun fixText(invalidText: CharSequence?): CharSequence {
                    return ""
                }
            })
        } else {
            // Entrada libre
            autoCompleteCalle.setValidator(null)
        }
    }

    // =========================================================
    // 🔄 HELPER PARA CONFIGURAR LOCALIDADES CON VALIDACIÓN
    // =========================================================
    private fun configurarAutoCompleteLocalidad(
        autoCompleteView: MaterialAutoCompleteTextView,
        nombresLocalidades: List<String>,
        numeroTestigo: Int
    ) {
        val autoFilterUpper = InputFilter.AllCaps()
        val adapterLocalidad = crearAdapterLimitado(nombresLocalidades)

        autoCompleteView.setAdapter(adapterLocalidad)
        autoCompleteView.threshold = 1

        // Habilitar escritura manual (editable) y forzar mayúsculas
        autoCompleteView.keyListener = android.text.method.TextKeyListener.getInstance()
        autoCompleteView.filters = arrayOf(autoFilterUpper)

        // Forzar que despliegue la lista al hacer clic o ganar foco
        autoCompleteView.setOnClickListener {
            autoCompleteView.showDropDown()
        }

        autoCompleteView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                autoCompleteView.showDropDown()
                if (autoCompleteView.text.isNotEmpty()) {
                    autoCompleteView.post { autoCompleteView.selectAll() }
                }
                ejecutarAutoScroll(v)
                v.setBackgroundResource(R.drawable.bg_edittext_focused)
            } else {
                v.setBackgroundResource(0)

                // Solo normalizamos a mayúsculas, permitiendo entrada manual.
                val textoIngresado = autoCompleteView.text.toString().trim().uppercase()
                if (textoIngresado.isNotEmpty()) {
                    autoCompleteView.setText(textoIngresado)
                }
                configurarValidacionCalle(numeroTestigo)
            }
        }
    }
    private fun recuperarDatosDeCaja() {
        if (actaViewModel.Testigo1Dni.isNotEmpty() || actaViewModel.Testigo1Nombre.isNotEmpty()) {
            binding.cardTestigo1.visibility = View.VISIBLE
        }
        if (actaViewModel.Testigo2Dni.isNotEmpty() || actaViewModel.Testigo2Nombre.isNotEmpty()) {
            binding.cardTestigo2.visibility = View.VISIBLE
            binding.btnAgregarTestigo.visibility = View.GONE
        } else if (binding.cardTestigo1.visibility == View.VISIBLE) {
            binding.btnAgregarTestigo.visibility = View.VISIBLE
        }

        binding.etTestigo1Dni.setText(actaViewModel.Testigo1Dni)
        binding.etTestigo1Nombre.setText(actaViewModel.Testigo1Nombre)

        binding.autoCompleteTestigo1Pais.setText(if (actaViewModel.Testigo1Pais.isEmpty()) "ARGENTINA" else actaViewModel.Testigo1Pais, false)
        binding.autoCompleteTestigo1Provincia.setText(if (actaViewModel.Testigo1Provincia.isEmpty()) "BUENOS AIRES" else actaViewModel.Testigo1Provincia, false)
        binding.autoCompleteTestigo1Partido.setText(if (actaViewModel.Testigo1Partido.isEmpty()) "CHIVILCOY" else actaViewModel.Testigo1Partido, false)
        binding.autoCompleteTestigo1Localidad.setText(if (actaViewModel.Testigo1Localidad.isEmpty()) "CHIVILCOY" else actaViewModel.Testigo1Localidad, false)

        binding.etTestigo1Calle.setText(actaViewModel.Testigo1Calle, false)
        binding.etTestigo1CalleNro.setText(actaViewModel.Testigo1CalleNro)

        //binding.autoCompleteTestigo1Localidad.setText(actaViewModel.Testigo1Localidad, false)
        binding.etTestigo1Cp.setText(if (actaViewModel.Testigo1Cp.isEmpty()) "6620" else actaViewModel.Testigo1Cp)

        binding.etTestigo2Dni.setText(actaViewModel.Testigo2Dni)
        binding.etTestigo2Nombre.setText(actaViewModel.Testigo2Nombre)
        binding.autoCompleteTestigo2Pais.setText(if (actaViewModel.Testigo2Pais.isEmpty()) "ARGENTINA" else actaViewModel.Testigo2Pais, false)
        binding.autoCompleteTestigo2Provincia.setText(if (actaViewModel.Testigo2Provincia.isEmpty()) "BUENOS AIRES" else actaViewModel.Testigo2Provincia, false)
        binding.autoCompleteTestigo2Partido.setText(if (actaViewModel.Testigo2Partido.isEmpty()) "CHIVILCOY" else actaViewModel.Testigo2Partido, false)
        binding.autoCompleteTestigo2Localidad.setText(if (actaViewModel.Testigo2Localidad.isEmpty()) "CHIVILCOY" else actaViewModel.Testigo2Localidad, false)

        binding.etTestigo2Calle.setText(actaViewModel.Testigo2Calle, false)
        binding.etTestigo2CalleNro.setText(actaViewModel.Testigo2CalleNro)

        binding.etTestigo2Cp.setText(if (actaViewModel.Testigo2Cp.isEmpty()) "6620" else actaViewModel.Testigo2Cp)
        
        configurarValidacionCalle(1)
        configurarValidacionCalle(2)
    }

    // --- FUNCIÓN DE ACTUALIZACIÓN DEL CARD RESUMEN ---
    private fun actualizarTextoResumenUbicacion() {
        val pais = binding.autoCompleteTestigo1Pais.text.toString().trim()
        val prov = binding.autoCompleteTestigo1Provincia.text.toString().trim()
        val part = binding.autoCompleteTestigo1Partido.text.toString().trim()
        val loc = binding.autoCompleteTestigo1Localidad.text.toString().trim()
        val cp = binding.etTestigo1Cp.text.toString().trim()

        binding.tvUbicacionResumenT1.text = "$loc ($part), $prov, $pais (CP $cp)"
    }

    // --- FUNCIÓN DE ACTUALIZACIÓN DEL CARD RESUMEN ---
    private fun actualizarTextoResumenUbicacionT2() {
        val pais = binding.autoCompleteTestigo2Pais.text.toString().trim()
        val prov = binding.autoCompleteTestigo2Provincia.text.toString().trim()
        val part = binding.autoCompleteTestigo2Partido.text.toString().trim()
        val loc = binding.autoCompleteTestigo2Localidad.text.toString().trim()
        val cp = binding.etTestigo2Cp.text.toString().trim()

        binding.tvUbicacionResumenT2.text = "$loc ($part), $prov, $pais (CP $cp)"
    }


    override fun onPause() {
        super.onPause()

        // Testigo 1
        actaViewModel.Testigo1Dni = binding.etTestigo1Dni.text.toString().trim()
        actaViewModel.Testigo1Nombre = binding.etTestigo1Nombre.text.toString().trim()
        actaViewModel.Testigo1Pais = binding.autoCompleteTestigo1Pais.text.toString().trim()
        actaViewModel.Testigo1Provincia = binding.autoCompleteTestigo1Provincia.text.toString().trim()
        actaViewModel.Testigo1Partido = binding.autoCompleteTestigo1Partido.text.toString().trim()
        actaViewModel.Testigo1Calle = binding.etTestigo1Calle.text.toString().trim()
        actaViewModel.Testigo1CalleNro = binding.etTestigo1CalleNro.text.toString().trim()
        actaViewModel.Testigo1Localidad = binding.autoCompleteTestigo1Localidad.text.toString().trim()
        actaViewModel.Testigo1Cp = binding.etTestigo1Cp.text.toString().trim()

        // Testigo 2
        actaViewModel.Testigo2Dni = binding.etTestigo2Dni.text.toString().trim()
        actaViewModel.Testigo2Nombre = binding.etTestigo2Nombre.text.toString().trim()
        actaViewModel.Testigo2Pais = binding.autoCompleteTestigo2Pais.text.toString().trim()
        actaViewModel.Testigo2Provincia = binding.autoCompleteTestigo2Provincia.text.toString().trim()
        actaViewModel.Testigo2Partido = binding.autoCompleteTestigo2Partido.text.toString().trim()

        actaViewModel.Testigo2Calle = binding.etTestigo2Calle.text.toString().trim()
        actaViewModel.Testigo2CalleNro = binding.etTestigo2CalleNro.text.toString().trim()

        actaViewModel.Testigo2Localidad = binding.autoCompleteTestigo2Localidad.text.toString().trim()
        actaViewModel.Testigo2Cp = binding.etTestigo2Cp.text.toString().trim()
    }

    private fun parsearDatosDNI(datos: String) {
        try {
            val rawData = datos.trim()
            if (rawData.contains("@")) {
                val campos = rawData.split("@")
                if (campos.size >= 5) {
                    val apellido = campos[1].trim().uppercase()
                    val nombre = campos[2].trim().uppercase()
                    val dni = campos[4].trim()

                    if (testigoActualEscaneando == 1) {
                        binding.etTestigo1Dni.setText(dni)
                        binding.etTestigo1Nombre.setText("$apellido $nombre")
                    } else {
                        binding.etTestigo2Dni.setText(dni)
                        binding.etTestigo2Nombre.setText("$apellido $nombre")
                    }
                    Toast.makeText(requireContext(), "DNI detectado: $dni", Toast.LENGTH_SHORT).show()
                }
            } else {
                Log.w("SCANNER", "Formato no estándar: $rawData")
            }
        } catch (e: Exception) {
            Log.e("SCANNER", "Error al parsear: ${e.message}")
            Toast.makeText(requireContext(), "Error al leer los datos del documento", Toast.LENGTH_SHORT).show()
        }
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
}
