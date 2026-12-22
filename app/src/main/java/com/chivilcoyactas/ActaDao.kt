package com.chivilcoyactas

import androidx.room.*
import com.chivilcoyactas.db.ActaCompletaDb

@Dao
interface ActaDao {

    // --- INSERCIONES ---

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarCabecera(acta: ActaEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarInfractor(infractor: ActaInfractorEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarInfractores(infractores: List<ActaInfractorEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarFaltas(faltas: List<ActaFaltasEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarVehiculo(vehiculo: ActaVehiculoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarAlcoholemia(alcoholemia: ActaAlcoholemiaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarMedidasPreventivas(medidas: ActaMedidaPreventivaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarBienesRetenidos(bienes: List<ActaBienRetenidoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarSecuestro(secuestro: List<ActaSecuestroEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarTestigos(testigos: List<ActaTestigoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarMedia(media: List<ActaMediaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarProcedimiento(procedimiento: ActaProcedimientoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarComercio(comercio: ActaComercioEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarCatastro(catastro: ActaCatastroEntity)

    // --- CONSULTAS ---

    @Transaction
    @Query("SELECT * FROM actas ORDER BY fecha DESC, hora DESC")
    suspend fun obtenerTodasLasActas(): List<ActaCompletaDb>

    @Transaction
    @Query("SELECT * FROM actas WHERE idLocal = :id")
    suspend fun obtenerActaPorId(id: Long): ActaCompleta?

    @Transaction
    @Query("SELECT * FROM actas WHERE estadoEnvio = 'PENDIENTE' OR estadoEnvio = 'BORRADOR'")
    suspend fun obtenerActasPendientes(): List<ActaCompleta>

    @Transaction
    @Query("SELECT * FROM actas WHERE idLocal = :actaId")
    suspend fun obtenerActaCompleta(actaId: Long): ActaCompletaDb?

    @Query("SELECT * FROM actas WHERE estadoEnvio = :estado")
    suspend fun obtenerActasPorEstado(estado: String): List<ActaEntity>

    @Query("SELECT tipoBienId FROM acta_bienes_retenidos WHERE actaId = :actaId")
    suspend fun obtenerBienesPorActa(actaId: Long): List<Int>

    // --- ACTUALIZACIONES ---

    @Query("UPDATE actas SET estadoEnvio = :nuevoEstado, idServer = :idServer, lastSyncHash = :hash WHERE idLocal = :idLocal")
    suspend fun actualizarEstadoEnvio(idLocal: Long, nuevoEstado: String, idServer: Long?, hash: String?)

    @Query("SELECT idLocal FROM actas WHERE idServer = :idServer LIMIT 1")
    suspend fun buscarIdLocalPorServer(idServer: Long): Long?

    @Query("DELETE FROM actas WHERE idServer = :idServer")
    suspend fun eliminarPorIdServer(idServer: Long)

    @Query("SELECT idServer FROM actas WHERE idServer IS NOT NULL")
    suspend fun obtenerTodosLosIdsServer(): List<Long>

    @Query("SELECT idServer FROM actas WHERE idServer IS NOT NULL AND (idLocal IN (SELECT actaId FROM acta_vehiculo) OR idLocal IN (SELECT actaId FROM acta_medidas_preventivas WHERE esSecuestroDerivado = 1))")
    suspend fun obtenerIdsServerTransito(): List<Long>

    @Query("SELECT idServer FROM actas WHERE idServer IS NOT NULL AND idLocal NOT IN (SELECT actaId FROM acta_vehiculo UNION SELECT actaId FROM acta_medidas_preventivas WHERE esSecuestroDerivado = 1)")
    suspend fun obtenerIdsServerInspeccion(): List<Long>

    // --- ELIMINACIÓN ---

    @Query("SELECT * FROM actas WHERE idServer = :idServer LIMIT 1")
    suspend fun obtenerActaPorIdServer(idServer: Long): ActaEntity?

    @Query("DELETE FROM acta_infractor WHERE actaId = :actaId")
    suspend fun eliminarInfractoresPorActa(actaId: Long)

    @Query("DELETE FROM acta_faltas WHERE actaId = :actaId")
    suspend fun eliminarFaltasPorActa(actaId: Long)

    @Query("DELETE FROM acta_vehiculo WHERE actaId = :actaId")
    suspend fun eliminarVehiculoPorActa(actaId: Long)

    @Query("DELETE FROM acta_alcoholemia WHERE actaId = :actaId")
    suspend fun eliminarAlcoholemiaPorActa(actaId: Long)

    @Query("DELETE FROM acta_medidas_preventivas WHERE actaId = :actaId")
    suspend fun eliminarMedidasPreventivasPorActa(actaId: Long)

    @Query("DELETE FROM acta_bienes_retenidos WHERE actaId = :actaId")
    suspend fun eliminarBienesRetenidosPorActa(actaId: Long)

    @Query("DELETE FROM acta_secuestros WHERE actaId = :actaId")
    suspend fun eliminarSecuestrosPorActa(actaId: Long)

    @Query("DELETE FROM acta_testigos WHERE actaId = :actaId")
    suspend fun eliminarTestigosPorActa(actaId: Long)

    @Query("DELETE FROM acta_procedimiento WHERE actaId = :actaId")
    suspend fun eliminarProcedimientoPorActa(actaId: Long)

    @Query("DELETE FROM acta_comercio WHERE actaId = :actaId")
    suspend fun eliminarComercioPorActa(actaId: Long)

    @Query("DELETE FROM acta_catastro WHERE actaId = :actaId")
    suspend fun eliminarCatastroPorActa(actaId: Long)

    @Query("DELETE FROM acta_media WHERE actaId = :actaId")
    suspend fun eliminarMediaPorActaId(actaId: Long)

    @Transaction
    suspend fun marcarComoEnviadaYLimpiarMedia(idLocal: Long, idServer: Long, hash: String) {
        val acta = obtenerActaCompleta(idLocal)
        if (acta != null) {
            // Borramos solo las FOTOS físicas para liberar espacio (manteniendo las firmas si se desea, o borrando todo)
            acta.media.forEach { media ->
                com.chivilcoyactas.utils.GestionArchivosHelper.borrarArchivoFisico(media.rutaArchivo)
            }
            // Actualizamos el estado en la DB
            actualizarEstadoEnvio(idLocal, "ENVIADO", idServer, hash)
        }
    }

    @Transaction
    suspend fun eliminarActaLocalCompletaConArchivos(idLocal: Long) {
        val acta = obtenerActaCompleta(idLocal)
        if (acta != null) {
            // Se asume que GestionArchivosHelper ya existe o se llamará a su lógica aquí.
            // Para mantener el DAO puro, lo ideal es que el Repository o ViewModel orquesten esto,
            // pero si queremos que sea atómico desde el DAO, usamos una interfaz/callback o helper.
            com.chivilcoyactas.utils.GestionArchivosHelper.eliminarArchivosDeActa(acta)
            
            // Una vez borrados los archivos físicos, procedemos a borrar de Room.
            // El resto de tablas tienen CASCADE, por lo que borrar la cabecera limpia todo.
            eliminarActaLocalCompleta(idLocal)
        }
    }

    @Query("DELETE FROM actas WHERE idLocal = :idLocal")
    suspend fun eliminarActaLocalCompleta(idLocal: Long)

    // 🚀 ACTUALIZACIONES PARA LAZY LOADING
    @Query("UPDATE acta_media SET rutaArchivo = :rutaLocal WHERE id = :idMedia")
    suspend fun actualizarRutaLocalMedia(idMedia: Long, rutaLocal: String)

    @Query("UPDATE acta_infractor SET firmaPath = :rutaLocal WHERE id = :idInfractor")
    suspend fun actualizarRutaFirmaInfractor(idInfractor: Long, rutaLocal: String)

    @Query("UPDATE acta_testigos SET firmaPath = :rutaLocal WHERE id = :idTestigo")
    suspend fun actualizarRutaFirmaTestigo(idTestigo: Long, rutaLocal: String)

    @Query("UPDATE actas SET firmaInspectorPath = :rutaLocal WHERE idLocal = :idLocal")
    suspend fun actualizarRutaFirmaInspector(idLocal: Long, rutaLocal: String)

    @Query("""
    SELECT a.idLocal, a.idServer, a.nroActa, a.hora, a.estadoEnvio, a.tipoActa,
           MAX(i.nombreCompleto) AS nombreInfractor,
           a.nombreCalle, a.alturaCalle,
           a.idReparticion,
           MAX(CASE WHEN m.esSecuestroDerivado = 1 THEN 1 ELSE 0 END) AS esSecuestroDerivado,
           MAX(CASE WHEN m.retencionVehiculo = 1 THEN 1 ELSE 0 END) AS tieneSecuestro, -- NUEVO
           MAX(v.dominio) AS dominio
    FROM actas a
    LEFT JOIN acta_infractor i ON a.idLocal = i.actaId
    LEFT JOIN acta_medidas_preventivas m ON a.idLocal = m.actaId
    LEFT JOIN acta_vehiculo v ON a.idLocal = v.actaId
    WHERE (a.fecha = :fechaDma OR a.fecha LIKE :fechaAmd || '%') -- Actas de hoy
       OR (a.estadoEnvio != 'ENVIADO')                          -- Borradores/Pendientes de días previos
       OR (m.esSecuestroDerivado = 1 AND a.estadoEnvio = 'ENVIADO') -- Secuestros pendientes de derivación
    GROUP BY a.idLocal
    ORDER BY a.hora DESC
""")
    fun obtenerResumenActasDelDia(fechaDma: String, fechaAmd: String): androidx.lifecycle.LiveData<List<ResumenActaDiaria>>

    // 🚀 Transacción para guardar/actualizar la sección de inspección completa
    @Transaction
    suspend fun guardarModuloInspeccion(
        cabecera: ActaEntity,
        procedimiento: ActaProcedimientoEntity?,
        comercio: ActaComercioEntity?,
        catastro: ActaCatastroEntity?
    ) {
        val idActa = insertarCabecera(cabecera)

        procedimiento?.let {
            insertarProcedimiento(it.copy(actaId = idActa))
        }

        if (comercio != null && !comercio.esVacio()) {
            insertarComercio(comercio.copy(actaId = idActa))
        }

        if (catastro != null && !catastro.esVacio()) {
            insertarCatastro(catastro.copy(actaId = idActa))
        }
    }
}