package com.chivilcoyactas

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "geo_calles",
    indices = [Index(value = ["nombre"])]
)
data class CalleEntity(
    @PrimaryKey val id: String,
    val nombre: String,
    val categoria: String?,
    val localidad: String?,
    val alt_ini_der: Int?,
    val alt_fin_der: Int?,
    val alt_ini_izq: Int?,
    val alt_fin_izq: Int?,
    val lat_ini: Double? = null,
    val lon_ini: Double? = null,
    val lat_fin: Double? = null,
    val lon_fin: Double? = null
)
