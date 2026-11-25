package com.chivilcoyactas

import com.google.gson.annotations.SerializedName

enum class TipoOrigenItem {
    LOCAL_BORRADOR,
    REMOTO_BORRADOR,
    ORDEN_SERVICIO
}

data class ItemHojaRuta(
    val id: Long,
    val nroActa: String? = null,
    val calle: String? = null,
    val altura: String? = null,
    val motivo: String? = null,
    val infractorNombre: String? = null,
    val fecha: String? = null,
    val estadoTexto: String? = null,
    val origen: TipoOrigenItem = TipoOrigenItem.REMOTO_BORRADOR,
    val borrador: ActaBorradorDto? = null, // 🚀 Guardamos el DTO completo aquí
    val actaEntity: ActaEntity? = null
) {
    fun getNombreAMostrar(): String {
        if (!infractorNombre.isNullOrBlank()) return infractorNombre
        val primerVinculado = borrador?.vinculados?.firstOrNull()?.nombre
        return if (!primerVinculado.isNullOrBlank()) primerVinculado else "Sin identificar"
    }
}