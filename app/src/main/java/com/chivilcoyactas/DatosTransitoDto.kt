package com.chivilcoyactas.net

import com.google.gson.annotations.SerializedName


data class BienRetenidoDto(
    @SerializedName("tipo_bien_id") val tipoBienId: Int,
    @SerializedName("observacion") val observacion: String?
)
data class DatosTransitoDto(
    @SerializedName("vehiculo") val vehiculo: VehiculoDto?,
    @SerializedName("retencion_licencia") val retencionLicencia: Boolean,
    @SerializedName("retencion_vehiculo") val retencionVehiculo: Boolean,
    @SerializedName("id_deposito") val idDeposito: Int? = null,
    @SerializedName("perito_verificador") val peritoVerificador: String? = null,
    @SerializedName("observaciones_pericia") val observacionesPericia: String? = null,
    @SerializedName("firma_perito") val firmaPerito: String? = null,
    @SerializedName("alcoholemia") val alcoholemia: AlcoholemiaDto?,
    @SerializedName("secuestro") val secuestro: SecuestroDto?,
    @SerializedName("bienes_retenidos") val bienesRetenidos: List<BienRetenidoDto> = emptyList()
)
data class VehiculoDto(
    @SerializedName("dominio_patente") val dominioPatente: String,
    @SerializedName("marca") val marca: String?,
    @SerializedName("modelo") val modelo: String?,
    @SerializedName("tipo_vehiculo") val tipoVehiculo: String
)

data class AlcoholemiaDto(
    @SerializedName("resultado_alcoholemia") val resultadoAlcoholemia: Double,
    @SerializedName("marca_alcoholimetro") val marcaAlcoholimetro: String,
    @SerializedName("modelo_alcoholimetro") val modeloAlcoholimetro: String,
    @SerializedName("nro_serie_alcoholimetro") val nroSerieAlcoholimetro: String,
    @SerializedName("cod_aprobacion_alcoholimetro") val codAprobacionAlcoholimetro: String,
    @SerializedName("alcoholimetro_id") val alcoholimetroId: Int? = null,
    @SerializedName("se_nego_control") val seNegoControl: Boolean = false
)

data class SecuestroDto(
    @SerializedName("es_secuestro_derivado") val esSecuestroDerivado: Boolean = false,
    @SerializedName("items") val items: List<SecuestroChecklistDto> = emptyList()
)

data class SecuestroChecklistDto(
    @SerializedName("codigo") val codigoClave: String,
    @SerializedName("valor_booleano") val valorBooleano: Boolean? = null,
    @SerializedName("val") val valorTexto: String? = null
)
