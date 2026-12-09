package com.chivilcoyactas.net

import retrofit2.http.Query
import com.google.gson.annotations.SerializedName
import com.chivilcoyactas.CatalogosMaestrosResponse
import com.chivilcoyactas.LoginRequest
import com.chivilcoyactas.LoginResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

interface ActaApiService {
    @POST("api/login")
    suspend fun login(@Body request: LoginRequest): Response<LoginResponse>

    @Multipart
    @POST("api/actas")
    suspend fun enviarActaMultipart(
        @Part("acta_datos") datosActa: RequestBody,
        @Part fotos: List<MultipartBody.Part>,
        @Part firmas: List<MultipartBody.Part>,
        @Part firmasTestigos: List<MultipartBody.Part>
    ): Response<SincronizacionResponse>

    @GET("api/catalogos")
    suspend fun obtenerCatalogosMaestros(
        @Query("reparticion_id") reparticionId: Int? = null
    ): Response<CatalogosMaestrosResponse>

    @GET("api/pendientes")
    suspend fun obtenerActasPendientes(
        @Query("idInspector") idInspector: Int,
        @Query("idReparticion") idReparticion: Int,
        @Query("tipoFormulario") tipoFormulario: String
    ): Response<List<com.chivilcoyactas.ActaBorradorDto>>


    @GET("api/bloquear")
    suspend fun bloquearActa(
        @Query("id") idServer: Long,
        @Query("idInspector") idInspector: Int
    ): Response<SincronizacionResponse>

    @GET("api/desbloquear")
    suspend fun desbloquearActa(
        @Query("id") idServer: Long,
        @Query("idInspector") idInspector: Int
    ): Response<SincronizacionResponse>

    @GET
    suspend fun descargarArchivo(@retrofit2.http.Url url: String): okhttp3.ResponseBody
}

data class SincronizacionResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("idServer") val idServer: Long? = null,
    @SerializedName("id") val id: Long? = null
) {
    val realId: Long? get() = idServer ?: id
}