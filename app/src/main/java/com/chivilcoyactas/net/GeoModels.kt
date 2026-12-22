package com.chivilcoyactas.net

import com.chivilcoyactas.EjidoUrbanoDto
import com.google.gson.annotations.SerializedName

/**
 * Respuesta envoltorio para el autocompletado
 */
data class GeoAutocompleteResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("sugerencias") val sugerencias: List<CalleSugerencia>,
    @SerializedName("degradado") val degradado: Boolean = false
)

data class CalleSugerencia(
    @SerializedName("calle_id") val calleId: String,
    @SerializedName("calle") val calle: String,
    @SerializedName("texto") val texto: String,
    @SerializedName("altura_minima") val alturaMinima: Int? = null,
    @SerializedName("altura_maxima") val alturaMaxima: Int? = null,
    @SerializedName("zona") val zona: String? = null,
    @SerializedName("localidad_nombre") val localidadNombre: String? = null,
    @SerializedName("provincia_nombre") val provinciaNombre: String? = null
)

/**
 * Respuesta para Geocodificación (Dirección -> Lat/Lon)
 */
data class GeoGeocodeResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("resultados") val resultados: List<GeocodeResultado>,
    @SerializedName("fuente") val fuente: String? = null
)

data class GeocodeResultado(
    @SerializedName("nomenclatura") val nomenclatura: String,
    @SerializedName("lat") val lat: Double,
    @SerializedName("lon") val lon: Double,
    @SerializedName("precision") val precision: String,
    @SerializedName("calle") val calle: String? = null,
    @SerializedName("altura") val altura: Int? = null
)

/**
 * Respuesta para Reverso (Lat/Lon -> Dirección)
 */
data class GeoReversoResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("display") val display: String,
    @SerializedName("calle") val calle: String? = null,
    @SerializedName("altura") val altura: String? = null,
    @SerializedName("localidad") val localidad: String? = null,
    @SerializedName("provincia") val provincia: String? = null,
    @SerializedName("dentro_del_partido") val dentroDelPartido: Boolean = true
)

/**
 * Respuesta del endpoint de validación de punto
 */
data class GeoValidacionResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("dentro") val dentro: Boolean,
    @SerializedName("zona") val zona: String? = null,
    @SerializedName("mensaje") val mensaje: String? = null
)

/**
 * Body para validación de punto
 */
data class GeoValidarRequest(
    @SerializedName("lat") val lat: Double,
    @SerializedName("lon") val lon: Double
)

/**
 * Respuesta para el dataset completo (Caché Offline)
 */
data class GeoDatasetResponse(
    @SerializedName("ok") val ok: Boolean,
    @SerializedName("version") val version: String,
    @SerializedName("calles") val calles: List<CalleDatasetItem>,
    @SerializedName("ejido_urbano") val ejidoUrbano: EjidoUrbanoDto? = null,
    @SerializedName("ttl_segundos") val ttlSegundos: Int
)

data class CalleDatasetItem(
    @SerializedName("id") val id: String,
    @SerializedName("nombre") val nombre: String,
    @SerializedName("categoria") val categoria: String?,
    @SerializedName("localidad") val localidad: String?,
    @SerializedName("alt_ini_der") val altIniDer: Int?,
    @SerializedName("alt_fin_der") val altFinDer: Int?,
    @SerializedName("alt_ini_izq") val altIniIzq: Int?,
    @SerializedName("alt_fin_izq") val altFinIzq: Int?,
    @SerializedName("lat_ini") val latIni: Double? = null,
    @SerializedName("lon_ini") val lonIni: Double? = null,
    @SerializedName("lat_fin") val latFin: Double? = null,
    @SerializedName("lon_fin") val lonFin: Double? = null
)
