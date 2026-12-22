package com.chivilcoyactas

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.room.withTransaction
import com.chivilcoyactas.net.RetrofitClient
import com.chivilcoyactas.mappers.toEntity

class GeoSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.d("GEO_SYNC", "Iniciando sincronización de dataset de calles...")

        val prefs = applicationContext.getSharedPreferences("geo_prefs", Context.MODE_PRIVATE)
        val lastEtag = prefs.getString("calle_dataset_etag", null)

        return try {
            val response = RetrofitClient.geoApiService.getDataset(etag = lastEtag)

            if (response.code() == 304) {
                Log.d("GEO_SYNC", "Dataset sin cambios (304 Not Modified).")
                return Result.success()
            }

            if (response.isSuccessful && response.body()?.ok == true) {
                val data = response.body()!!
                val newEtag = response.headers()["ETag"]

                val db = AppDatabase.getDatabase(applicationContext)
                val calleDao = db.calleDao()

                val entities = data.calles.map { item ->
                    CalleEntity(
                        id = item.id,
                        nombre = item.nombre,
                        categoria = item.categoria,
                        localidad = item.localidad,
                        alt_ini_der = item.altIniDer,
                        alt_fin_der = item.altFinDer,
                        alt_ini_izq = item.altIniIzq,
                        alt_fin_izq = item.altFinIzq
                    )
                }

                db.withTransaction {
                    // 1. Limpiamos e insertamos calles
                    calleDao.vaciarCalles()
                    calleDao.insertarCalles(entities)

                    // 2. 🚀 Sincronización del Ejido Urbano (Polígono)
                    data.ejidoUrbano?.let { ejidoDto ->
                        val localDate = db.catalogoDao().obtenerUltimaFechaEjido()
                        if (localDate == null || localDate != ejidoDto.updatedAt) {
                            db.catalogoDao().guardarEjidoUrbano(ejidoDto.toEntity())
                            Log.d("GEO_SYNC", "Ejido Urbano actualizado desde dataset geo.")
                        }
                    }
                }

                Log.d("GEO_SYNC", "Dataset actualizado: ${entities.size} calles guardadas.")

                if (newEtag != null) {
                    prefs.edit().putString("calle_dataset_etag", newEtag).apply()
                }

                Result.success()
            } else {
                Log.e("GEO_SYNC", "Error al descargar dataset: ${response.code()}")
                Result.retry()
            }
        } catch (e: Exception) {
            Log.e("GEO_SYNC", "Fallo de red en GeoSyncWorker", e)
            Result.retry()
        }
    }
}
