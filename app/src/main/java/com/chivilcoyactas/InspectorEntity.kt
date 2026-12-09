package com.chivilcoyactas

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "inspectores", primaryKeys = ["id", "reparticionId"])
data class InspectorEntity(
    val id: Int,
    val legajo: String,
    val nombreCompleto: String,
    val reparticionId: Int
)
