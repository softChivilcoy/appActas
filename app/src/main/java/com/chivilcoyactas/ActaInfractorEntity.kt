package com.chivilcoyactas

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "acta_infractor",
    foreignKeys = [ForeignKey(
        entity = ActaEntity::class,
        parentColumns = ["idLocal"],
        childColumns = ["actaId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("actaId")]
)
data class ActaInfractorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actaId: Long,
    val nombreCompleto: String,
    val dni: String,
    val pais: String? = "ARGENTINA",
    val provincia: String,
    val partido: String,
    val localidad: String,
    val idPais: Int? = null,
    val idProvincia: Int? = null,
    val idPartido: Int? = null,
    val idLocalidad: Int? = null,
    val idCalle: Int? = null,
    val cp: String,          // 👈 NUEVO
    val calle: String,
    val altura: String,
    val niegaDatos: Int,

    // Solo Tránsito
    val nroLicencia: String? = null,
    val tieneLicencia: Int = 0, // 0 = No, 1 = Sí

    // Solo Inspección
    val vinculoLugar: String? = null,
    val nombreResponsable: String? = null,
    val dniResponsable: String? = null,
    val calleResponsable: String? = null,
    val alturaResponsable: String? = null,
    val firmaPath: String? = null,
    val firmaUrlRemota: String? = null, // 🚀 Para Lazy Loading de la firma
    val motivoNiega: String? = null
)