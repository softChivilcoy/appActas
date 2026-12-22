package com.chivilcoyactas

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.chivilcoyactas.databinding.ItemHojaRutaBinding

class HojaRutaAdapter(
    private var items: List<ItemHojaRuta> = emptyList(),
    private val onItemClick: (ItemHojaRuta) -> Unit,
    private val onDerivarClick: (ItemHojaRuta) -> Unit = {}
) : RecyclerView.Adapter<HojaRutaAdapter.HojaRutaViewHolder>() {

    private var itemsFull: List<ItemHojaRuta> = ArrayList(items)

    fun updateData(newItems: List<ItemHojaRuta>) {
        items = newItems
        itemsFull = ArrayList(newItems)
        notifyDataSetChanged()
    }

    fun getItemsFull(): List<ItemHojaRuta> = itemsFull

    fun filtrar(texto: String) {
        val query = texto.lowercase().trim()
        items = if (query.isEmpty()) {
            itemsFull
        } else {
            itemsFull.filter {
                val fechaFormateada = it.getFechaFormateada()
                
                it.nroActa?.lowercase()?.contains(query) == true ||
                it.fecha?.lowercase()?.contains(query) == true ||
                fechaFormateada.contains(query) ||
                it.getNombreAMostrar().lowercase().contains(query) ||
                it.calle?.lowercase()?.contains(query) == true ||
                it.dominio?.lowercase()?.contains(query) == true ||
                it.estadoTexto?.lowercase()?.contains(query) == true
            }
        }
        notifyDataSetChanged()
    }

    inner class HojaRutaViewHolder(private val binding: ItemHojaRutaBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: ItemHojaRuta) {
            // Asignación de datos con protección contra nulos
            binding.tvNroActaItem.text = item.nroActa ?: "BORRADOR #${item.id}"

            val calle = item.calle ?: ""
            val altura = item.altura ?: ""
            
            val direccionCompleta = if (altura.isNotBlank()) {
                "$calle $altura"
            } else if (calle.isNotBlank()) {
                calle
            } else {
                "Sin ubicación"
            }
            binding.tvDireccionHoja.text = direccionCompleta

            binding.tvMotivoHoja.text = item.motivo ?: "Sin detalle de falta"
            
            // Usamos el helper que busca en infractorNombre o en el primer vinculado
            val nombre = item.getNombreAMostrar()
            binding.tvInfractorHoja.text = if (nombre != "Sin identificar") "👤 Persona: $nombre" else nombre

            // Dominio (Solo visible si existe)
            if (!item.dominio.isNullOrBlank()) {
                binding.tvDominioHoja.text = item.dominio.uppercase()
                binding.tvDominioHoja.visibility = android.view.View.VISIBLE
            } else {
                binding.tvDominioHoja.visibility = android.view.View.GONE
            }

            binding.tvFechaHoja.text = item.getFechaFormateada()

            // ☁️/💾 Indicador de Sincronización y Estado
            val colorEstado: Int
            val iconoRes: Int
            val textoEstado: String

            when(item.origen) {
                TipoOrigenItem.LOCAL_BORRADOR -> {
                    when (item.estadoTexto) {
                        "ENVIADO" -> {
                            colorEstado = android.graphics.Color.parseColor("#33BB66") // Verde
                            iconoRes = android.R.drawable.stat_sys_upload_done
                            textoEstado = "ENVIADO"
                        }
                        "ERROR" -> {
                            colorEstado = android.graphics.Color.parseColor("#F44336") // Rojo
                            iconoRes = android.R.drawable.stat_notify_error
                            textoEstado = "ERROR"
                        }
                        else -> {
                            colorEstado = android.graphics.Color.parseColor("#FF9800") // Naranja
                            iconoRes = android.R.drawable.ic_menu_save
                            textoEstado = "PENDIENTE"
                        }
                    }
                }
                TipoOrigenItem.REMOTO_BORRADOR -> {
                    colorEstado = android.graphics.Color.parseColor("#2196F3") // Azul
                    iconoRes = android.R.drawable.stat_sys_download_done
                    textoEstado = "BORRADOR REMOTO"
                }
                else -> {
                    colorEstado = android.graphics.Color.parseColor("#9E9E9E") // Gris
                    iconoRes = android.R.drawable.ic_menu_agenda
                    textoEstado = item.estadoTexto ?: "OTRO"
                }
            }

            binding.ivEstadoSincro.setImageResource(iconoRes)
            binding.ivEstadoSincro.setColorFilter(colorEstado)
            binding.tvEstadoTexto.text = textoEstado
            binding.tvEstadoTexto.setTextColor(colorEstado)
            binding.llEstadoContenedor.background?.setTint(colorEstado)
            binding.llEstadoContenedor.background?.alpha = 40 // Sutil fondo de color

            // Evento de clic al seleccionar la tarjeta
            binding.root.setOnClickListener {
                onItemClick(item)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HojaRutaViewHolder {
        val binding = ItemHojaRutaBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return HojaRutaViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HojaRutaViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size
}