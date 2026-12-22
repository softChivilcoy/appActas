package com.chivilcoyactas.net

import com.google.gson.GsonBuilder
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {

    /**
     * 🚀 SOLUCIÓN DEFINITIVA: Túnel ADB
     * Usamos 127.0.0.1 y mapeamos el puerto con 'adb reverse'.
     */
    private const val CURRENT_HOST = "127.0.0.1"

    private const val BASE_URL_ACTAS = "http://$CURRENT_HOST:8080/"
    private const val BASE_URL_GEO = "http://$CURRENT_HOST:8080/geo-service/public/"

    val apiService: ActaApiService by lazy {
        buildRetrofit(BASE_URL_ACTAS).create(ActaApiService::class.java)
    }

    val geoApiService: GeoApiService by lazy {
        buildRetrofit(BASE_URL_GEO).create(GeoApiService::class.java)
    }

    private fun buildRetrofit(baseUrl: String): Retrofit {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }

        val httpClient = OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(10, TimeUnit.SECONDS) // Menos tiempo para debuguear rápido
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        val gson = GsonBuilder()
            .serializeNulls()
            .setLenient()
            .create()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .client(httpClient)
            .build()
    }
}
