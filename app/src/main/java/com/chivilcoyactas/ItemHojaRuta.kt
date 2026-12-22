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
    val dominio: String? = null,
    val fecha: String? = null,
    val estadoTexto: String? = null,
    val origen: TipoOrigenItem = TipoOrigenItem.REMOTO_BORRADOR,
    val esSecuestroDerivado: Boolean = false,
    val borrador: ActaBorradorDto? = null, // 🚀 Guardamos el DTO completo aquí
    val actaEntity: ActaEntity? = null
) {
    fun getNombreAMostrar(): String {
        if (!infractorNombre.isNullOrBlank()) return infractorNombre
        val primerVinculado = borrador?.vinculados?.firstOrNull()?.nombre
        return if (!primerVinculado.isNullOrBlank()) primerVinculado else "Sin identificar"
    }

    fun getFechaFormateada(): String {
        val f = fecha?.trim() ?: ""
        if (f.isEmpty()) return "--/--/----"

        // Si ya tiene formato dd/mm/yyyy, lo devolvemos tal cual
        if (f.length >= 10 && f.contains("/") && f.indexOf("/") == 2) return f

        // Si viene yyyy-mm-dd o yyyy/mm/dd
        return try {
            if (f.length >= 10 && (f[4] == '-' || f[4] == '/')) {
                val anio = f.substring(0, 4)
                val mes = f.substring(5, 7)
                val dia = f.substring(8, 10)
                "$dia/$mes/$anio"
            } else {
                f
            }
        } catch (e: Exception) {
            f
        }
    }
}