package com.chivilcoyactas.ui.acta

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.chivilcoyactas.databinding.DialogMapaCompletoBinding
import com.chivilcoyactas.net.RetrofitClient
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

class MapaCompletoDialogFragment(
    private var latitud: Double,
    private var longitud: Double,
    private val puntosEjido: List<GeoPoint>,
    private val onUbicacionSeleccionada: (Double, Double) -> Unit
) : DialogFragment() {

    private var _binding: DialogMapaCompletoBinding? = null
    private val binding get() = _binding!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Estilo pantalla completa
        setStyle(STYLE_NORMAL, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogMapaCompletoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val mapa = binding.mapViewFull
        mapa.setMultiTouchControls(true) // En la vista grande PERMITIMOS explorar

        val puntoGps = GeoPoint(latitud, longitud)
        mapa.controller.setZoom(17.0)
        mapa.controller.setCenter(puntoGps)

        // Dibujar Polígono en la vista grande (Lo agregamos al fondo)
        if (puntosEjido.size >= 3) {
            val poligono = Polygon(mapa).apply {
                points = puntosEjido
                fillPaint.color = Color.argb(50, 46, 125, 50)
                outlinePaint.color = Color.parseColor("#2E7D32")
                outlinePaint.strokeWidth = 4f
                setOnClickListener { _, _, _ -> false }
                infoWindow = null
            }
            mapa.overlays.add(0, poligono)
        }

        // Agregar Marcador de la posición seleccionada
        val marcador = Marker(mapa).apply {
            position = puntoGps
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Buscando dirección..."
        }
        mapa.overlays.add(marcador)

        // Cargar dirección inicial si ya tenemos coordenadas
        actualizarDireccionEnMarcador(latitud, longitud, marcador)

        // Escucha de clic en el mapa (Lo agregamos al FINAL para que sea el TOP y capture el evento)
        val mReceive = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                latitud = p.latitude
                longitud = p.longitude
                
                marcador.position = p
                marcador.title = "Buscando..."
                marcador.snippet = ""
                marcador.showInfoWindow()
                mapa.postInvalidate()
                
                actualizarDireccionEnMarcador(latitud, longitud, marcador)
                
                onUbicacionSeleccionada(latitud, longitud)
                return true
            }
            override fun longPressHelper(p: GeoPoint): Boolean = false
        }
        mapa.overlays.add(MapEventsOverlay(mReceive))

        binding.btnCerrarMapa.setOnClickListener {
            dismiss()
        }
    }

    private fun actualizarDireccionEnMarcador(lat: Double, lon: Double, marcador: Marker) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitClient.geoApiService.reverso(lat, lon)
                if (response.isSuccessful && response.body()?.ok == true) {
                    val data = response.body()
                    val calle = data?.calle ?: "Calle desconocida"
                    val altura = data?.altura ?: "S/N"
                    marcador.title = "$calle $altura"
                    marcador.snippet = data?.localidad ?: "Chivilcoy"
                } else {
                    marcador.title = "Dirección no encontrada"
                }
            } catch (e: Exception) {
                marcador.title = "Punto seleccionado"
                marcador.snippet = "${String.format("%.5f", lat)}, ${String.format("%.5f", lon)}"
            }
            marcador.showInfoWindow()
            binding.mapViewFull.postInvalidate()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}