package com.chivilcoyactas.net

import retrofit2.Response
import retrofit2.http.*

interface GeoApiService {

    /**
     * Autocompletado predictivo de calles
     * 'r' es el parámetro de ruta en el script PHP
     */
    @GET("geo.php")
    suspend fun autocomplete(
        @Query("q") query: String,
        @Query("scope") scope: String = "local",
        @Query("r") ruta: String = "autocomplete"
    ): Response<GeoAutocompleteResponse>

    /**
     * Convierte una dirección de texto a coordenadas
     */
    @GET("geo.php")
    suspend fun geocode(
        @Query("direccion") direccion: String,
        @Query("provincia") provincia: String? = null,
        @Query("departamento") departamento: String? = null,
        @Query("scope") scope: String? = "local",
        @Query("r") ruta: String = "geocode"
    ): Response<GeoGeocodeResponse>

    /**
     * Convierte coordenadas a una dirección de texto
     */
    @GET("geo.php")
    suspend fun reverso(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("r") ruta: String = "reverso"
    ): Response<GeoReversoResponse>

    /**
     * Valida si un punto está dentro del polígono
     */
    @POST("geo.php")
    suspend fun validarPunto(
        @Body request: GeoValidarRequest,
        @Query("r") ruta: String = "validar"
    ): Response<GeoValidacionResponse>

    /**
     * Descarga el dataset completo de calles para caché offline
     */
    @GET("geo.php")
    suspend fun getDataset(
        @Query("r") ruta: String = "dataset",
        @Header("If-None-Match") etag: String? = null
    ): Response<GeoDatasetResponse>
}
