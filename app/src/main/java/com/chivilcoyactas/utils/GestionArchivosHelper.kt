package com.chivilcoyactas.utils

import android.content.Context
import android.util.Log
import com.chivilcoyactas.AppDatabase
import com.chivilcoyactas.db.ActaCompletaDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object GestionArchivosHelper {

    private const val TAG = "GestionArchivos"

    /**
     * Elimina un archivo físico del almacenamiento.
     */
    fun borrarArchivoFisico(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists()) {
                val eliminado = file.delete()
                Log.d(TAG, "Archivo eliminado: $path -> $eliminado")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error al borrar archivo físico: ${e.message}")
        }
    }

    /**
     * Elimina todos los archivos físicos asociados a una instancia de ActaCompletaDb.
     */
    fun eliminarArchivosDeActa(acta: ActaCompletaDb) {
        Log.d(TAG, "Iniciando limpieza de archivos para acta local: ${acta.cabecera.idLocal}")
        
        // 1. Fotos (Media)
        acta.media.forEach { 
            if (it.rutaArchivo.isNotBlank()) borrarArchivoFisico(it.rutaArchivo) 
        }
        
        // 2. Firmas de Infractores y Vinculados
        acta.infractores.forEach { 
            borrarArchivoFisico(it.firmaPath) 
        }
        
        // 3. Firmas de Testigos
        acta.testigos.forEach { 
            borrarArchivoFisico(it.firmaPath) 
        }
        
        // 4. Firma del Inspector (el archivo específico de esta acta)
        borrarArchivoFisico(acta.cabecera.firmaInspectorPath)

        // 5. Firma del Perito
        acta.medidasPreventivas?.firmaPeritoPath?.let { 
            borrarArchivoFisico(it) 
        }
    }

    /**
     * Escanea el almacenamiento interno en busca de archivos que no estén referenciados en ninguna acta de la DB.
     * Ideal para ejecutar al inicio de la app o después de grandes sincronizaciones.
     */
    suspend fun ejecutarLimpiezaProfunda(context: Context, db: AppDatabase) = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "🚀 Iniciando limpieza profunda de archivos huérfanos...")
            
            val todosLosArchivosEnDb = mutableSetOf<String>()
            
            // Recolectamos todas las rutas de todas las actas presentes en la DB
            val todasLasActas = db.actaDao().obtenerTodasLasActas()
            
            todasLasActas.forEach { acta ->
                // Fotos
                acta.media.forEach { if (it.rutaArchivo.isNotBlank()) todosLosArchivosEnDb.add(File(it.rutaArchivo).name) }
                // Firmas Infractores
                acta.infractores.forEach { it.firmaPath?.let { p -> todosLosArchivosEnDb.add(File(p).name) } }
                // Firmas Testigos
                acta.testigos.forEach { it.firmaPath?.let { p -> todosLosArchivosEnDb.add(File(p).name) } }
                // Firma Inspector
                acta.cabecera.firmaInspectorPath?.let { todosLosArchivosEnDb.add(File(it).name) }
                // Firma Perito
                acta.medidasPreventivas?.firmaPeritoPath?.let { todosLosArchivosEnDb.add(File(it).name) }
            }

            var contadorBorrados = 0

            // 1. Limpieza en la carpeta de fotos
            val folderFotos = File(context.filesDir, "fotos_actas")
            if (folderFotos.exists()) {
                folderFotos.listFiles()?.forEach { file ->
                    if (file.isFile && !todosLosArchivosEnDb.contains(file.name)) {
                        if (file.delete()) contadorBorrados++
                    }
                }
            }

            // 2. Limpieza en la raíz de filesDir (donde se guardan las firmas)
            context.filesDir.listFiles()?.forEach { file ->
                // Filtramos por el prefijo que usamos para firmas y extensión .png
                if (file.isFile && file.name.startsWith("firma_") && file.name.endsWith(".png")) {
                    if (!todosLosArchivosEnDb.contains(file.name)) {
                        if (file.delete()) contadorBorrados++
                    }
                }
            }

            Log.d(TAG, "✅ Limpieza profunda finalizada. Se eliminaron $contadorBorrados archivos huérfanos.")

        } catch (e: Exception) {
            Log.e(TAG, "Error durante la limpieza profunda: ${e.message}")
        }
    }
}
