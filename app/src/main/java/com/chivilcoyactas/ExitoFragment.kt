package com.chivilcoyactas

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Toast
import androidx.activity.addCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.chivilcoyactas.databinding.FragmentExitoBinding
import kotlinx.coroutines.launch

class ExitoFragment : Fragment() {

    private val actaViewModel: ActaViewModel by activityViewModels()

    private var _binding: FragmentExitoBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentExitoBinding.inflate(inflater, container, false)

        (activity as? MainActivity)?.findViewById<View>(R.id.progressBar)?.visibility = View.GONE
        (activity as? MainActivity)?.findViewById<View>(R.id.tvProgreso)?.visibility = View.GONE

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {}

        binding.tvNroActaFinal.text = actaViewModel.nroActa
        binding.tvIdSistema.text = "Secuencia: ${actaViewModel.secuenciaActual}"
        binding.tvTokenValidacion.text = "Token: ${actaViewModel.codigoValidacion}"

        binding.btnNuevaActa.setOnClickListener {
            val tipoActual = actaViewModel.tipoFormulario

            actaViewModel.resetearActa()
            actaViewModel.tipoFormulario = tipoActual

            // 🚀 Se unifica el comportamiento: Todas las actas (INSPECCION, TRANSITO o DERIVACION) 
            // vuelven a la Hoja de Ruta al finalizar para visualizar el listado actualizado.
            (activity as? MainActivity)?.findViewById<View>(R.id.progressBar)?.visibility = View.GONE
            (activity as? MainActivity)?.findViewById<View>(R.id.tvProgreso)?.visibility = View.GONE
            
            findNavController().navigate(R.id.action_exito_to_hojaRuta)
        }

        binding.btnImprimir.setOnClickListener {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.BLUETOOTH_CONNECT)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), 101)
                    return@setOnClickListener
                }
            }

            Toast.makeText(context, "Iniciando impresión...", Toast.LENGTH_SHORT).show()

            val impresora = ImpresoraTermica()
            impresora.imprimirActaReal(actaViewModel) { mensaje ->
                activity?.runOnUiThread {
                    Toast.makeText(context, mensaje, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            binding.btnImprimir.performClick()
        } else {
            Toast.makeText(context, "Se necesita permiso de Bluetooth para imprimir", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
