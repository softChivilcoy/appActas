package com.chivilcoyactas

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import android.widget.TextView
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.chivilcoyactas.databinding.FragmentFirmaBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.github.gcacace.signaturepad.views.SignaturePad
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.chivilcoyactas.net.SincronizacionWorker
import com.chivilcoyactas.utils.GestionArchivosHelper.borrarArchivoFisico
import java.io.File
import java.util.Calendar
import android.util.Log
import android.animation.ObjectAnimator
import android.view.animation.LinearInterpolator
import com.google.android.material.progressindicator.LinearProgressIndicator
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkRequest
import androidx.work.workDataOf
import java.io.FileOutputStream

class FirmaFragment : Fragment() {

    private val actaViewModel: ActaViewModel by activityViewModels()
    private var _binding: FragmentFirmaBinding? = null
    private val binding get() = _binding!!

    private val TIEMPO_PRESION = 2000L

    private var esFirmaTestigo = false
    private var personaActual: PersonaVinculada? = null
    private var testigoIndexActual: Int = 0
    private var claveVinculoActual: String? = null
    private var currentAnimator: ObjectAnimator? = null

    private val handlerLongPress = android.os.Handler(android.os.Looper.getMainLooper())
    private val runnableFinalizar = Runnable { finalizarProceso() }
    private val runnableIrAFirmar = Runnable { ejecutarIrAFirmar() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentFirmaBinding.inflate(inflater, container, false)
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 0. Cargar firma del perfil al ViewModel si no está (para validación)
        val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
        if (actaViewModel.firmaInspectorBase64.isNullOrEmpty()) {
            actaViewModel.firmaInspectorBase64 = prefs.getString("INSPECTOR_FIRMA_BASE64", null)
        }

        // Estándar de Foco 3nStar
        binding.root.requestFocus()

        // 1. Configuración inicial
        generarBotonesDinamicos()

        // Mostrar check de negativa a control si es tránsito y tiene alcoholemia habilitada
        if (actaViewModel.tipoFormulario != TipoFormulario.INSPECCION && actaViewModel.hacerTestAlcoholemia) {
            binding.checkSeNegoControlFirma.visibility = View.VISIBLE
            binding.checkSeNegoControlFirma.isChecked = actaViewModel.seNegoControl
            binding.checkSeNegoControlFirma.setOnCheckedChangeListener { _, isChecked ->
                actaViewModel.seNegoControl = isChecked
            }
        } else {
            binding.checkSeNegoControlFirma.visibility = View.GONE
        }

        // 2. Observar si se descargaron firmas asíncronamente (Lazy Loading)
        actaViewModel.refreshFirmas.observe(viewLifecycleOwner) {
            generarBotonesDinamicos()
        }

        // 3. Botón volver de firma (desde el pad)
        binding.btnVolverDeFirma.setOnClickListener {
            binding.layoutModoFirma.visibility = View.GONE
            binding.layoutPreparacionFirma.visibility = View.VISIBLE
            generarBotonesDinamicos()
        }

        // 3. Botón Finalizar Acta (El que guarda todo el acta y sale con presión de 2 segundos)
        binding.btnIrAFirmar.setOnTouchListener { v, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    iniciarAnimacionProgreso(binding.progressIrAFirmar)
                    handlerLongPress.postDelayed(runnableIrAFirmar, TIEMPO_PRESION)
                    Toast.makeText(requireContext(), "Mantenga presionado para finalizar", Toast.LENGTH_SHORT).show()
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    cancelarAnimacionProgreso(binding.progressIrAFirmar)
                    handlerLongPress.removeCallbacks(runnableIrAFirmar)
                }
            }
            true
        }

        binding.checkSeNiegaAFirmar.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                binding.btnIrAFirmar.text = "FINALIZAR ACTA (SE NIEGA)"
            } else {
                binding.btnIrAFirmar.text = "FINALIZAR ACTA"
            }
        }

        // 4. Lógica del SignaturePad (Asegúrate que el ID coincida en el XML)
        binding.signaturePad.setOnSignedListener(object : SignaturePad.OnSignedListener {
            override fun onStartSigning() {}

            override fun onSigned() {
                // Cuando hay firma, mostramos el botón y lo habilitamos
                binding.btnFinalizarActa.visibility = View.VISIBLE
                habilitarBotonFinalizar(true)
                // Persistencia temporal para rotación
                actaViewModel.tempSignatureBitmap = binding.signaturePad.signatureBitmap
            }

            override fun onClear() {
                // Si borran la firma, ocultamos el botón y cancelamos cualquier proceso de presión
                binding.btnFinalizarActa.visibility = View.GONE
                habilitarBotonFinalizar(false)
                handlerLongPress.removeCallbacks(runnableFinalizar)
                actaViewModel.tempSignatureBitmap = null
            }
        })

        // Restaurar firma si el ViewModel tiene un bitmap temporal (Cambio de orientación)
        if (binding.layoutModoFirma.visibility == View.VISIBLE && actaViewModel.tempSignatureBitmap != null) {
            binding.signaturePad.signatureBitmap = actaViewModel.tempSignatureBitmap
            binding.btnFinalizarActa.visibility = View.VISIBLE
            habilitarBotonFinalizar(true)
        }

        // Listener para el botón BORRAR
        binding.btnLimpiarFirma.setOnClickListener {
            binding.signaturePad.clear() // Limpia el trazo
            habilitarBotonFinalizar(false) // Deshabilita el botón de finalizar hasta que firme de nuevo
        }

        // 5. Botón Finalizar (Presión larga)
        // REVISIÓN: Asegúrate de que el ID en el XML sea @+id/btnFinalizarActa
        binding.btnFinalizarActa.setOnTouchListener { v, event ->
            if (binding.btnFinalizarActa.isEnabled) {
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        iniciarAnimacionProgreso(binding.progressFinalizarFirma)
                        handlerLongPress.postDelayed(runnableFinalizar, TIEMPO_PRESION)

                        // Feedback visual y táctil inicial
                        Toast.makeText(requireContext(), "Mantenga presionado para finalizar", Toast.LENGTH_SHORT).show()
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        cancelarAnimacionProgreso(binding.progressFinalizarFirma)
                        handlerLongPress.removeCallbacks(runnableFinalizar)
                    }
                }
            }
            true
        }

        // Bloqueo del botón físico "Atrás" para que el infractor no salga
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.layoutModoFirma.visibility == View.VISIBLE) {
                    Toast.makeText(context, "El inspector debe retomar el equipo", Toast.LENGTH_SHORT).show()
                } else {
                    // CRUCIAL: Deshabilitamos este callback antes de navegar
                    // para que no cause el bucle infinito que rompe el SignaturePad
                    this.isEnabled = false
                    findNavController().navigateUp()
                }
            }
        })
    }

    private fun iniciarAnimacionProgreso(progressBar: LinearProgressIndicator) {
        progressBar.visibility = View.VISIBLE
        progressBar.progress = 0
        
        currentAnimator = ObjectAnimator.ofInt(progressBar, "progress", 0, 100).apply {
            duration = TIEMPO_PRESION
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun cancelarAnimacionProgreso(progressBar: LinearProgressIndicator) {
        currentAnimator?.cancel()
        currentAnimator = null
        progressBar.progress = 0
        progressBar.visibility = View.INVISIBLE
    }

    private fun generarBotonesDinamicos() {
        binding.containerBotonesFirmas.removeAllViews()

        // 1. Botones para Testigos
        if (!actaViewModel.Testigo1Nombre.isNullOrBlank()) {
            val yaFirmado = !actaViewModel.Testigo1FirmaPath.isNullOrEmpty() || !actaViewModel.Testigo1FirmaUrlRemota.isNullOrEmpty()
            agregarFilaFirma("Testigo: ${actaViewModel.Testigo1Nombre}", "TESTIGO_1", yaFirmado)
        }
        if (!actaViewModel.Testigo2Nombre.isNullOrBlank()) {
            val yaFirmado = !actaViewModel.Testigo2FirmaPath.isNullOrEmpty() || !actaViewModel.Testigo2FirmaUrlRemota.isNullOrEmpty()
            agregarFilaFirma("Testigo: ${actaViewModel.Testigo2Nombre}", "TESTIGO_2", yaFirmado)
        }

        // 2. Botones para Vinculados / Infractores
        actaViewModel.listaInfractores.forEach { p ->
            val rol = p.tipoVinculo ?: "Infractor"
            val texto = "$rol: ${p.nombre}"
            val clave = if (p.dni.isNotBlank()) p.dni.replace(".", "").replace("-", "").trim() else p.nombre.trim().lowercase()
            val yaFirmado = !p.firmaPath.isNullOrEmpty() || !p.firmaUrlRemota.isNullOrEmpty()
            agregarFilaFirma(texto, "VINCULO_$clave", yaFirmado)
        }

        // 3. Firma del Inspector
        val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
        val firmaPerfil = prefs.getString("INSPECTOR_FIRMA_BASE64", null)
        val nombreIns = prefs.getString("INSPECTOR_NOMBRE", "Inspector")

        // 🚀 Si tiene perfil, firma manual o firma remota, actúa como si ya estuviera firmado
        val yaFirmadoManualmente = !actaViewModel.firmaInspectorPath.isNullOrEmpty()
        val yaFirmadoRemoto = !actaViewModel.firmaInspectorUrlRemota.isNullOrEmpty()
        val tienePerfil = !firmaPerfil.isNullOrEmpty()
        val yaEstaFirmado = yaFirmadoManualmente || tienePerfil || yaFirmadoRemoto

        val textoBoton = if (tienePerfil && !yaFirmadoManualmente && !yaFirmadoRemoto) {
            "Firma Inspector (Perfil OK): $nombreIns"
        } else {
            "Firma Inspector: $nombreIns"
        }

        agregarFilaFirma(textoBoton, "INSPECTOR", yaEstaFirmado)

        // 4. Firma del Perito (Solo si es Tránsito y el perito es diferente al inspector)
        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO && !actaViewModel.peritoVerificador.isNullOrBlank()) {
            val peritoSeleccionado = actaViewModel.peritoVerificador?.trim()?.uppercase()
            val inspectorLogueado = nombreIns?.trim()?.uppercase()
            
            // Si el perito es diferente al inspector que inició sesión, requerimos su firma
            if (peritoSeleccionado != inspectorLogueado) {
                val yaFirmadoPerito = !actaViewModel.firmaPeritoPath.isNullOrEmpty() || !actaViewModel.firmaPeritoUrlRemota.isNullOrEmpty()
                val nombrePeritoDisplay = actaViewModel.peritoNombreManual ?: actaViewModel.peritoVerificador ?: "Perito"
                agregarFilaFirma("Firma Perito: $nombrePeritoDisplay", "PERITO", yaFirmadoPerito)
            } else {
                // 🚀 REFUERZO: Si el perito es el mismo inspector, limpiamos cualquier firma de perito residual
                if (!actaViewModel.firmaPeritoPath.isNullOrEmpty()) {
                    borrarArchivoFisico(actaViewModel.firmaPeritoPath)
                    actaViewModel.firmaPeritoPath = null
                    actaViewModel.firmaPeritoBase64 = null
                    actaViewModel.firmaPeritoUrlRemota = null
                }
            }
        } else {
            // Limpiar si no es tránsito o no hay perito
            if (!actaViewModel.firmaPeritoPath.isNullOrEmpty()) {
                borrarArchivoFisico(actaViewModel.firmaPeritoPath)
                actaViewModel.firmaPeritoPath = null
            }
        }
    }

    private fun agregarFilaFirma(texto: String, tag: String, yaFirmado: Boolean) {
        val context = requireContext()
        val layoutFila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 16)
        }

        // Colores dinámicos para botones
        val colorPrimary = com.google.android.material.color.MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimary, android.graphics.Color.BLACK)
        val colorSurfaceVariant = com.google.android.material.color.MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceVariant, android.graphics.Color.LTGRAY)
        val colorOnSurfaceVariant = com.google.android.material.color.MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, android.graphics.Color.BLACK)
        val colorOutline = com.google.android.material.color.MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, android.graphics.Color.GRAY)

        val btn = com.google.android.material.button.MaterialButton(context, null, com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton).apply {
            this.text = if (yaFirmado) "✅ $texto" else texto
            this.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            this.textSize = 14f
            this.setPadding(32, 40, 32, 40)
            
            if (yaFirmado) {
                this.strokeColor = android.content.res.ColorStateList.valueOf(colorPrimary)
                this.strokeWidth = 3
                this.setBackgroundColor(colorSurfaceVariant)
                this.setTextColor(colorPrimary)
                this.iconTint = android.content.res.ColorStateList.valueOf(colorPrimary)
            } else {
                this.strokeColor = android.content.res.ColorStateList.valueOf(colorOutline)
                this.strokeWidth = 2
                this.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                this.setTextColor(colorOnSurfaceVariant)
            }
            this.isAllCaps = false
            
            // Siempre permitimos el clic para registrar firma manual (Firma Física)
            this.setOnClickListener {
                procesarSeleccionFirma(tag)
            }
        }

        layoutFila.addView(btn)

        // Si ya está firmado, agregamos el botón de borrar
        if (yaFirmado) {
            val btnBorrar = android.widget.ImageButton(context).apply {
                setImageResource(android.R.drawable.ic_menu_delete)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setColorFilter(android.graphics.Color.RED)
                setPadding(24, 24, 24, 24)
                setOnClickListener {
                    confirmarEliminarFirma(tag)
                }
            }
            layoutFila.addView(btnBorrar)
        }

        binding.containerBotonesFirmas.addView(layoutFila)
    }

    private fun confirmarEliminarFirma(tag: String) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("Eliminar Firma")
            .setMessage("¿Desea borrar la firma registrada?")
            .setPositiveButton("SÍ, BORRAR") { _, _ ->
                eliminarFirmaDeViewModel(tag)
                generarBotonesDinamicos()
                Toast.makeText(context, "Firma eliminada", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CANCELAR", null)
            .show()
    }

    private fun eliminarFirmaDeViewModel(tag: String) {
        when {
            tag == "TESTIGO_1" -> {
                borrarArchivoFisico(actaViewModel.Testigo1FirmaPath)
                actaViewModel.Testigo1FirmaPath = null
                actaViewModel.Testigo1FirmaUrlRemota = null
            }
            tag == "TESTIGO_2" -> {
                borrarArchivoFisico(actaViewModel.Testigo2FirmaPath)
                actaViewModel.Testigo2FirmaPath = null
                actaViewModel.Testigo2FirmaUrlRemota = null
            }
            tag == "INSPECTOR" -> {
                borrarArchivoFisico(actaViewModel.firmaInspectorPath)
                actaViewModel.firmaInspectorPath = null
                actaViewModel.firmaInspectorUrlRemota = null
            }
            tag.startsWith("VINCULO_") -> {
                val identificador = tag.replace("VINCULO_", "")
                
                // 1. Limpiar en el principal si coincide
                val clavePrincipal = if (actaViewModel.dniInfractor.isNotBlank()) 
                    actaViewModel.dniInfractor.replace(".", "").replace("-", "").trim() 
                    else actaViewModel.ApellidoNombreInfractor.trim().lowercase()
                
                if (identificador == clavePrincipal) {
                    borrarArchivoFisico(actaViewModel.firmaInfractorPath)
                    actaViewModel.firmaInfractorPath = null
                    actaViewModel.firmaInfractorUrlRemota = null
                }
                
                // 2. Limpiar en el mapa de vinculados
                actaViewModel.datosPersonasVinculadas.forEach { (_, p) ->
                    val clavePv = if (p.dni.isNotBlank()) p.dni.replace(".", "").replace("-", "").trim() else p.nombre.trim().lowercase()
                    if (clavePv == identificador) {
                        borrarArchivoFisico(p.firmaPath)
                        p.firmaPath = null
                        p.firmaUrlRemota = null
                    }
                }
            }
        }
    }

    /* private fun borrarArchivoFisico(path: String?) {
        if (path.isNullOrEmpty()) return
        try {
            val file = java.io.File(path)
            if (file.exists()) {
                val eliminado = file.delete()
                android.util.Log.d("FIRMA_DELETE", "Archivo físico eliminado: $path -> $eliminado")
            }
        } catch (e: Exception) {
            android.util.Log.e("FIRMA_DELETE", "Error al borrar archivo físico: ${e.message}")
        }
    } */

    private fun procesarSeleccionFirma(tag: String) {
        when {
            tag.startsWith("TESTIGO_") -> {
                esFirmaTestigo = true
                testigoIndexActual = tag.replace("TESTIGO_", "").toInt()
                personaActual = null
                claveVinculoActual = tag

                val nombre = if (testigoIndexActual == 1) actaViewModel.Testigo1Nombre else actaViewModel.Testigo2Nombre

                if (!nombre.isNullOrBlank()) {
                    prepararModoFirma(true, false)
                }
            }
            tag == "INSPECTOR" -> {
                esFirmaTestigo = false
                personaActual = null
                claveVinculoActual = "INSPECTOR"
                prepararModoFirma(false, true, false)
            }
            tag == "PERITO" -> {
                esFirmaTestigo = false
                personaActual = null
                claveVinculoActual = "PERITO"
                prepararModoFirma(false, false, true)
            }
            tag.startsWith("VINCULO_") -> {
                esFirmaTestigo = false
                val identificador = tag.replace("VINCULO_", "")
                claveVinculoActual = identificador
                
                // Buscamos en la lista procesada para tener el objeto visual
                personaActual = actaViewModel.listaInfractores.find {
                    val clave = if (it.dni.isNotBlank()) it.dni.replace(".", "").replace("-", "").trim() else it.nombre.trim().lowercase()
                    clave == identificador
                }
                
                testigoIndexActual = 0
                prepararModoFirma(false, false, false)
            }
        }
    }

    private fun prepararModoFirma(esTestigo: Boolean, esInspector: Boolean, esPerito: Boolean = false) {
        val titulo = when {
            esTestigo -> "FIRMA DE TESTIGO"
            esInspector -> "FIRMA DEL INSPECTOR"
            esPerito -> "FIRMA DEL PERITO"
            else -> "FIRMA DE VÍNCULO"
        }
        val nombre = when {
            esTestigo -> {
                if (testigoIndexActual == 1) actaViewModel.Testigo1Nombre else actaViewModel.Testigo2Nombre
            }
            esInspector -> {
                val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
                prefs.getString("INSPECTOR_NOMBRE", "Inspector")
            }
            esPerito -> actaViewModel.peritoNombreManual ?: actaViewModel.peritoVerificador ?: "Perito"
            else -> personaActual?.nombre ?: "Desconocido"
        }

        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val fechaHoy = sdf.format(Date())

        val sb = StringBuilder()
        sb.append(titulo).append("\n")
        sb.append("NOMBRE: ").append(nombre).append("\n")
        sb.append("FECHA: ").append(fechaHoy).append("\n")

        if (esInspector && actaViewModel.tipoFormulario == TipoFormulario.TRANSITO) {
            actaViewModel.observacionesPericia?.takeIf { it.isNotBlank() }?.let {
                sb.append("\nOBSERVACIONES PERICIA:\n").append(it).append("\n")
            }
        }

        binding.tvResumenActa.text = sb.toString().trim()
        binding.layoutPreparacionFirma.visibility = View.GONE
        binding.layoutModoFirma.visibility = View.VISIBLE
        binding.signaturePad.clear()
        actaViewModel.tempSignatureBitmap = null // Reset al entrar a un nuevo modo de firma
        habilitarBotonFinalizar(false)
    }

    private fun ejecutarIrAFirmar() {
        val seNiega = binding.checkSeNiegaAFirmar.isChecked

        // 1. Validar Inspector (SIEMPRE REQUERIDO: manual, perfil o remota)
        val tieneFirmaInspector = !actaViewModel.firmaInspectorPath.isNullOrEmpty() ||
                !actaViewModel.firmaInspectorBase64.isNullOrEmpty() ||
                !actaViewModel.firmaInspectorUrlRemota.isNullOrEmpty()

        if (!tieneFirmaInspector) {
            return
        }

        // 1.5. Validar Perito (Si aplica)
        val prefs = requireContext().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
        val nombreIns = prefs.getString("INSPECTOR_NOMBRE", "Inspector")
        if (actaViewModel.tipoFormulario == TipoFormulario.TRANSITO && !actaViewModel.peritoVerificador.isNullOrBlank()) {
             val peritoSeleccionado = actaViewModel.peritoVerificador?.trim()?.uppercase()
             val inspectorLogueado = nombreIns?.trim()?.uppercase()
             if (peritoSeleccionado != inspectorLogueado) {
                 val tieneFirmaPerito = !actaViewModel.firmaPeritoPath.isNullOrEmpty() || !actaViewModel.firmaPeritoUrlRemota.isNullOrEmpty()
                 if (!tieneFirmaPerito) {
                     Toast.makeText(requireContext(), "Falta firma del Perito.", Toast.LENGTH_LONG).show()
                     return
                 }
             }
        }

        // 2. Validar Testigos e Infractores (Solo si NO se niega)
        if (!seNiega) {
            // Testigo 1
            if (!actaViewModel.Testigo1Nombre.isNullOrBlank() && actaViewModel.Testigo1FirmaPath.isNullOrEmpty() && actaViewModel.Testigo1FirmaUrlRemota.isNullOrEmpty()) {
                Toast.makeText(requireContext(), "Falta firma de Testigo 1: ${actaViewModel.Testigo1Nombre}", Toast.LENGTH_LONG).show()
                return
            }
            // Testigo 2
            if (!actaViewModel.Testigo2Nombre.isNullOrBlank() && actaViewModel.Testigo2FirmaPath.isNullOrEmpty() && actaViewModel.Testigo2FirmaUrlRemota.isNullOrEmpty()) {
                Toast.makeText(requireContext(), "Falta firma de Testigo 2: ${actaViewModel.Testigo2Nombre}", Toast.LENGTH_LONG).show()
                return
            }
            // Infractores / Vinculados (Todos los que están en la lista)
            val infractorSinFirma = actaViewModel.listaInfractores.find { it.firmaPath.isNullOrEmpty() && it.firmaUrlRemota.isNullOrEmpty() }
            if (infractorSinFirma != null) {
                Toast.makeText(requireContext(), "Falta firma de: ${infractorSinFirma.nombre}", Toast.LENGTH_LONG).show()
                return
            }
        }

        if (actaViewModel.tipoFormulario == TipoFormulario.INSPECCION) {
            mostrarDialogoEstadoInspeccion()
        } else {
            guardarYTerminar("ENVIADA")
        }
    }

    private fun finalizarProceso() {
        if (binding.signaturePad.isEmpty) {
            Toast.makeText(context, "Falta la firma obligatoria", Toast.LENGTH_SHORT).show()
            return
        }

        // 1. Guardar firma física
        val bitmapFirma = binding.signaturePad.transparentSignatureBitmap
        val identificadorFirma = if (esFirmaTestigo) "testigo_$testigoIndexActual" else "vinculo_$claveVinculoActual"
        val ruta = guardarFirmaEnDisco(bitmapFirma, identificadorFirma)

        actaViewModel.tempSignatureBitmap = null

        // 2. Persistir en ViewModel (Borrando la anterior si existía para evitar huérfanos)
        if (esFirmaTestigo) {
            if (testigoIndexActual == 1) {
                borrarArchivoFisico(actaViewModel.Testigo1FirmaPath)
                actaViewModel.Testigo1FirmaPath = ruta
                actaViewModel.Testigo1FirmaUrlRemota = null
            } else {
                borrarArchivoFisico(actaViewModel.Testigo2FirmaPath)
                actaViewModel.Testigo2FirmaPath = ruta
                actaViewModel.Testigo2FirmaUrlRemota = null
            }
        } else if (claveVinculoActual == "INSPECTOR") {
            borrarArchivoFisico(actaViewModel.firmaInspectorPath)
            actaViewModel.firmaInspectorPath = ruta
            actaViewModel.firmaInspectorUrlRemota = null
        } else if (claveVinculoActual == "PERITO") {
            borrarArchivoFisico(actaViewModel.firmaPeritoPath)
            actaViewModel.firmaPeritoPath = ruta
            actaViewModel.firmaPeritoUrlRemota = null
        } else {
            val claveAComparar = claveVinculoActual ?: ""

            // Actualizar Infractor Principal si coincide
            val clavePrincipal = if (actaViewModel.dniInfractor.isNotBlank()) 
                actaViewModel.dniInfractor.replace(".", "").replace("-", "").trim() 
                else actaViewModel.ApellidoNombreInfractor.trim().lowercase()

            if (claveAComparar == clavePrincipal) {
                borrarArchivoFisico(actaViewModel.firmaInfractorPath)
                actaViewModel.firmaInfractorPath = ruta
                actaViewModel.firmaInfractorUrlRemota = null
            }

            // Actualizar en el mapa de vinculados (IMPORTANTE: Recorrer para actualizar el objeto real)
            actaViewModel.datosPersonasVinculadas.forEach { (rol, p) ->
                val clavePv = if (p.dni.isNotBlank()) p.dni.replace(".", "").replace("-", "").trim() else p.nombre.trim().lowercase()
                if (clavePv == claveAComparar) {
                    borrarArchivoFisico(p.firmaPath)
                    p.firmaPath = ruta
                    p.firmaUrlRemota = null
                }
            }
        }

        // 2. Volver a la pantalla de selección
        binding.layoutModoFirma.visibility = View.GONE
        binding.layoutPreparacionFirma.visibility = View.VISIBLE
        
        generarBotonesDinamicos() // Refrescar estados de botones
        Toast.makeText(context, "Firma guardada correctamente", Toast.LENGTH_SHORT).show()
    }

    private fun habilitarBotonFinalizar(estado: Boolean) {
        binding.btnFinalizarActa.isEnabled = estado
        binding.btnFinalizarActa.alpha = if (estado) 1.0f else 0.5f
    }

    private fun mostrarDialogoEstadoInspeccion() {
        val opciones = arrayOf("Finalizar y enviar al Juzgado", "Guardar como Pendiente (Borrador)")

        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("Estado del Acta")
            .setCancelable(false) // Obligamos a elegir una opción
            .setItems(opciones) { _, which ->
                when (which) {
                    0 -> { // Finalizar
                        confirmarFinalizacionTotal()
                    }
                    1 -> { // Pendiente
                        guardarYTerminar("BORRADOR")
                    }
                }
            }
            .setNegativeButton("Cancelar") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun confirmarFinalizacionTotal() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("¿Confirmar envío al Juzgado?")
            .setMessage("Una vez finalizada, no podrá editar el acta desde la hoja de ruta.")
            .setPositiveButton("SÍ, FINALIZAR") { _, _ ->
                guardarYTerminar("ENVIADA")
            }
            .setNegativeButton("VOLVER", null)
            .show()
    }

    private fun guardarYTerminar(estadoActa: String) {
        val loadingDialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setMessage(if (estadoActa == "BORRADOR") "Guardando borrador..." else "Procesando firmas e imágenes...")
            .setCancelable(false)
            .create()

        loadingDialog.show()

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    // 1. Liberar el bloqueo en el servidor para actas remotas
                    /*if (actaViewModel.idServer != null) {
                        actaViewModel.liberarBloqueo()
                    }*/

                    // 1. Guardar el acta (esto también encola la sincronización si no es borrador)
                    actaViewModel.guardarActaLocal(estadoActa)
                    
                    withContext(Dispatchers.Main) {
                        loadingDialog.dismiss()
                        val mensaje = if (estadoActa == "BORRADOR") {
                            "Borrador guardado localmente"
                        } else {
                            "Acta guardada y en cola de envío"
                        }
                        Toast.makeText(requireContext(), mensaje, Toast.LENGTH_SHORT).show()
                        findNavController().navigate(R.id.action_firma_to_exito)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        loadingDialog.dismiss()
                        Toast.makeText(requireContext(), "Error al guardar: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
    }

    private fun guardarBitmapEnAlmacenamiento(bitmap: Bitmap, nombreArchivo: String): String {
        val carpetaFotos = File(requireContext().filesDir, "fotos_actas")
        if (!carpetaFotos.exists()) {
            carpetaFotos.mkdirs()
        }

        // Evita duplicar ".jpg" si nombreArchivo ya lo trae
        val nombreLimpio = if (nombreArchivo.endsWith(".jpg", ignoreCase = true)) {
            nombreArchivo
        } else {
            "$nombreArchivo.jpg"
        }

        val archivoDestino = File(carpetaFotos, nombreLimpio)

        try {
            FileOutputStream(archivoDestino).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.flush()
            }
        } catch (e: Exception) {
            Log.e("GUARDAR_FOTO", "Error al guardar foto en disco: ${e.message}")
        }

        return archivoDestino.absolutePath
    }

    private fun guardarFirmaEnDisco(bitmap: Bitmap, nombreTipo: String): String {
        val context = requireContext()
        // Generar un nombre único basado en el timestamp o el número de acta
        val nombreArchivo = "firma_${nombreTipo}_${System.currentTimeMillis()}.png"
        val archivo = File(context.filesDir, nombreArchivo)

        FileOutputStream(archivo).use { out ->
            // Comprimir en PNG para mantener la transparencia/calidad sin pérdida
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        return archivo.absolutePath // Retorna la ruta absoluta del archivo local
    }

    private fun serializarInventario(inventario: Map<String, String>): String {
        if (inventario.isEmpty()) return ""
        // Une cada par Clave=Valor usando un punto y coma como separador
        return inventario.entries.joinToString(separator = ";") { "${it.key}:${it.value}" }
    }
}