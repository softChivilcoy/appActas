package com.chivilcoyactas.net

import com.google.gson.annotations.SerializedName

// 👤 Datos Completos del Infractor / Responsable
data class InfractorDto(
    @SerializedName("nombrecompleto") val nombreCompleto: String,
    @SerializedName("dni") val dni: String,
    @SerializedName("pais") val pais: String,             // 🚀 AGREGADO
    @SerializedName("provincia") val provincia: String,   // 🚀 AGREGADO
    @SerializedName("partido") val partido: String,       // 🚀 AGREGADO
    @SerializedName("localidad") val localidad: String,   // 🚀 AGREGADO
    @SerializedName("partido_snap") val partidoSnap: String? = null, // 🚀 Añadido por paridad con BD
    @SerializedName("idpartido") val idPartido: Int? = null,        // 🚀 Forzar clave para evitar Undefined Index
    @SerializedName("cp") val cp: String,                 // 🚀 AGREGADO
    @SerializedName("calle") val calle: String,
    @SerializedName("altura") val altura: String,
    @SerializedName("niegadatos") val niegaDatos: Int,
    @SerializedName("vinculolugar") val vinculoLugar: String?, // 👈 Agregado el vínculo para Inspección General
    @SerializedName("nroLicencia") val nroLicencia: String? = null, // 🚀 AGREGADO
    @SerializedName("firma_base64") val firmaBase64: String? = null,
    @SerializedName("motivoniega") val motivoNiega: String? = null
)

// 📝 Faltas (Queda igual)
data class FaltaDto(
    @SerializedName("codigofalta") val codigoArticulo: String,
    @SerializedName("descripcion") val descripcion: String
)

// 👥 Testigos (Enviamos solo lo original que se cargó en la calle)
data class TestigoDto(
    @SerializedName("dnioriginal") val dniOriginal: String,             // 👈 Sacados los guiones bajos
    @SerializedName("nombreoriginal") val nombreOriginal: String,         // 👈 Sacados los guiones bajos
    @SerializedName("paisoriginal") val paisOriginal: String,             // 🚀 AGREGADO
    @SerializedName("domiciliooriginal") val domicilioOriginal: String,   // 👈 Sacados los guiones bajos
    @SerializedName("provinciaoriginal") val provinciaOriginal: String,
    @SerializedName("snap_partido") val snapPartido: String? = null, // 🚀 Añadido por paridad con BD
    @SerializedName("idpartidooriginal") val idPartidoOriginal: Int? = null,
    @SerializedName("partidooriginal") val partidoOriginal: String,      // 🚀 AGREGADO
    @SerializedName("localidadoriginal") val localidadOriginal: String,   // 👈 Sacados los guiones bajos
    @SerializedName("calleoriginal") val calleOriginal: String? = null,
    @SerializedName("alturacalle") val alturaCalle: String? = null,        // 🚀 NUEVO CAMPO
    @SerializedName("cporiginal") val cpOriginal: String,                 // 👈 Sacados los guiones bajos
    @SerializedName("firma_base64") val firmaBase64: String? = null
)