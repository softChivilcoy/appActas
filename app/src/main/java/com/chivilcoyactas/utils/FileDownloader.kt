package com.chivilcoyactas.utils

import android.content.Context
import android.util.Log
import com.chivilcoyactas.net.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

object FileDownloader {

    private const val TAG = "FileDownloader"

    /**
     * Descarga un archivo desde una URL relativa o absoluta y lo guarda en el almacenamiento interno.
     * Implementa reintentos exponenciales para resiliencia ante microcortes.
     * @param context Contexto de la aplicación.
     * @param urlRuta La ruta que viene del servidor (ej: "storage/actas/foto.png").
     * @param subDir Subdirectorio interno (ej: "actas", "firmas").
     * @param maxRetries Número máximo de reintentos.
     * @return La ruta absoluta del archivo local guardado, o null si falló tras los reintentos.
     */
    suspend fun descargarYGuardar(
        context: Context,
        urlRuta: String,
        subDir: String,
        maxRetries: Int = 3
    ): String? = withContext(Dispatchers.IO) {
        var currentAttempt = 0
        var lastException: Exception? = null

        while (currentAttempt < maxRetries) {
            try {
                Log.d(TAG, "Descargando (Intento ${currentAttempt + 1}): $urlRuta")
                val responseBody = RetrofitClient.apiService.descargarArchivo(urlRuta)

                val directory = File(context.filesDir, subDir)
                if (!directory.exists()) {
                    directory.mkdirs()
                }

                val fileName = urlRuta.substringAfterLast("/")
                val localFile = File(directory, fileName)
                
                // Si el archivo ya existe y tiene tamaño, podríamos verificar integridad. 
                // Por ahora lo sobreescribimos para asegurar que está completo si hubo un fallo previo.
                val tempFile = File(directory, "${fileName}.tmp")

                val inputStream: InputStream = responseBody.byteStream()
                FileOutputStream(tempFile).use { outputStream ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        outputStream.write(buffer, 0, bytesRead)
                    }
                    outputStream.flush()
                }
                inputStream.close()

                // Si llegamos aquí, la descarga fue exitosa. Renombramos el temporal al final.
                if (tempFile.renameTo(localFile)) {
                    Log.d(TAG, "Archivo guardado exitosamente: ${localFile.absolutePath}")
                    return@withContext localFile.absolutePath
                } else {
                    // Fallback si falla renameTo (ej. en algunos sistemas de archivos)
                    tempFile.copyTo(localFile, overwrite = true)
                    tempFile.delete()
                    return@withContext localFile.absolutePath
                }

            } catch (e: Exception) {
                currentAttempt++
                lastException = e
                Log.w(TAG, "Error en intento $currentAttempt para $urlRuta: ${e.message}")
                
                if (currentAttempt < maxRetries) {
                    val delayMillis = 2000L * currentAttempt // Backoff lineal simple 2s, 4s...
                    kotlinx.coroutines.delay(delayMillis)
                }
            }
        }
        
        Log.e(TAG, "Fallo definitivo tras $maxRetries intentos para $urlRuta. Error: ${lastException?.message}")
        null
    }
}
