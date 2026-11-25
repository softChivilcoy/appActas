package com.chivilcoyactas

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "inspectores")
data class InspectorEntity(
    @PrimaryKey val id: Int,
    val legajo: String,
    val nombreCompleto: String,
    val reparticionId: Int?
)
