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

    fun filtrar(texto: String) {
        val query = texto.lowercase().trim()
        items = if (query.isEmpty()) {
            itemsFull
        } else {
            itemsFull.filter {
                it.nroActa?.lowercase()?.contains(query) == true ||
                it.fecha?.lowercase()?.contains(query) == true ||
                it.getNombreAMostrar().lowercase().contains(query) ||
                it.calle?.lowercase()?.contains(query) == true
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
            binding.tvInfractorHoja.text = if (nombre != "Sin identificar") "Persona: $nombre" else nombre
            
            binding.tvFechaHoja.text = item.fecha ?: "--/--/----"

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