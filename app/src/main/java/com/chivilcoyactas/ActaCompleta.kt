package com.chivilcoyactas

import androidx.room.Embedded
import androidx.room.Relation

data class ActaCompleta(
    @Embedded val acta: ActaEntity,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val infractores: List<ActaInfractorEntity>,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val vehiculo: ActaVehiculoEntity?, // Puede ser nulo en Inspección

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val faltas: List<ActaFaltasEntity>, // Lista porque puede haber varias

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val multimedia: List<ActaMediaEntity>,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val medidasPreventivas: ActaMedidaPreventivaEntity?,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val procedimiento: ActaProcedimientoEntity?,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val comercio: ActaComercioEntity?,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val catastro: ActaCatastroEntity?,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val alcoholemia: ActaAlcoholemiaEntity?,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val testigos: List<ActaTestigoEntity>,

    @Relation(
        parentColumn = "idLocal",
        entityColumn = "actaId"
    )
    val secuestros: List<ActaSecuestroEntity>

)
