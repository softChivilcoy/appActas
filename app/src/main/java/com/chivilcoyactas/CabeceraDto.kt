package com.chivilcoyactas.net

import com.google.gson.annotations.SerializedName

data class CabeceraDto(
    @SerializedName("id_local") val idLocal: Long,
    @SerializedName("idServer") val idServer: Long?,             // 🚀 AGREGADO: Para evitar duplicados en el server
    @SerializedName("id") val id: Long? = null,                 // 🚀 ALIAS para backend Laravel
    @SerializedName("nro_acta") val nroActa: String,
    @SerializedName("tipoacta") val tipoActa: Int,
    @SerializedName("tipo_formulario") val tipoFormulario: String,
    @SerializedName("idinspector") val idInspector: Int,
    @SerializedName("fecha") val fecha: String,
    @SerializedName("hora") val hora: String,
    @SerializedName("latitud") val latitud: Double,
    @SerializedName("longitud") val longitud: Double,
    @SerializedName("idhojaruta") val idHojaRuta: Int?,
    @SerializedName("firmainspector_base64") val firmaInspectorBase64: String?,
    @SerializedName("esoperativo") val esOperativo: Boolean,
    @SerializedName("ejidourbano") val ejidoUrbano: Int,
    @SerializedName("idprovincia") val idProvincia: Int? = null,
    @SerializedName("idpartido") val idPartido: Int? = null,
    @SerializedName("idlocalidad") val idLocalidad: Int? = null,
    @SerializedName("idcalle") val idCalle: String? = null, // 🚀 NUEVO: ID de Catálogo
    @SerializedName("partido_id") val partidoId: Int? = null, // 🚀 Añadido por paridad con BD
    @SerializedName("nombrecalle") val nombreCalle: String,
    @SerializedName("alturacalle") val alturaCalle: Int?, // 👈 Cambiado a String? para machear con tu VM
    @SerializedName("detallepiso") val detallePiso: String?,
    @SerializedName("detallereferencia") val detalleReferencia: String?,
    @SerializedName("idjuzgado") val idJuzgado: Int?,
    @SerializedName("idreparticion") val idReparticion: Int?,
    @SerializedName("detallefalta") val detalleFalta: String?,
    @SerializedName("observaciones") val observaciones: String?, // 🚀 Agregado
    @SerializedName("tipo_inmueble") val tipoInmueble: String?,   // 🚀 Agregado
    @SerializedName("estado_envio") val estadoEnvio: String,      // 🚀 AGREGADO: "ENVIADA" o "BORRADOR"
    @SerializedName("serie") val serie: String,
    @SerializedName("punto_emision_id") val puntoEmisionId: Int?,
    @SerializedName("anio") val anio: Int,
    @SerializedName("secuencia") val secuencia: Int,
    @SerializedName("codigo_validacion") val codigoValidacion: String?,
)