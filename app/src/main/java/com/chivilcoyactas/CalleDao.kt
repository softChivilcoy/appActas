package com.chivilcoyactas

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CalleDao {
    @Query("SELECT * FROM geo_calles WHERE nombre LIKE :query || '%' OR nombre LIKE '% ' || :query || '%' ORDER BY nombre ASC LIMIT :limit")
    fun buscarCalles(query: String, limit: Int = 20): List<CalleEntity>

    @Query("SELECT * FROM geo_calles WHERE nombre = :nombre LIMIT 1")
    fun buscarCallePorNombreExacto(nombre: String): CalleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarCalles(calles: List<CalleEntity>)

    @Query("DELETE FROM geo_calles")
    suspend fun vaciarCalles()

    @Query("SELECT COUNT(*) FROM geo_calles")
    suspend fun contarCalles(): Int
}
