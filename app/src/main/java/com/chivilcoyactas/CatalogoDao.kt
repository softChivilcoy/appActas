package com.chivilcoyactas

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface CatalogoDao {

    // --- 1. MÉTODOS DE LIMPIEZA (VACIAR TABLAS) ---
    @Query("DELETE FROM alcoholimetros")
    suspend fun vaciarAlcoholimetros()
    @Query("DELETE FROM local_tipos_faltas")
    suspend fun vaciarFaltas()

    @Query("DELETE FROM local_tipos_vehiculos")
    suspend fun vaciarVehiculos()

    @Query("DELETE FROM local_tipo_marcas")
    suspend fun vaciarMarcas()

    @Query("DELETE FROM local_tipo_modelos")
    suspend fun vaciarModelos()

    @Query("DELETE FROM local_tipo_provincias")
    suspend fun vaciarProvincias()

    @Query("DELETE FROM local_tipo_partidos")
    suspend fun vaciarPartidos()

    @Query("DELETE FROM local_paises")
    suspend fun vaciarPaises()

    @Query("DELETE FROM local_tipo_localidades")
    suspend fun vaciarLocalidades()

    @Query("DELETE FROM local_tipo_cpostales")
    suspend fun vaciarCpostal()

    @Query("DELETE FROM local_tipos_actas")
    suspend fun vaciarActas()

    @Query("DELETE FROM configuracion_quincenas")
    suspend fun vaciarQuincenas()

    @Query("DELETE FROM categorias_inspeccion") // 👈 AGREGADO
    suspend fun vaciarCategorias()

    @Query("DELETE FROM param_checklist_vehicular")
    suspend fun vaciarCheckVehicular()

    @Query("DELETE FROM tipo_vehiculo_checklist")
    suspend fun vaciarTipoVehicularCheck()

    @Query("DELETE FROM tipo_roles_involucrado")
    suspend fun vaciarTipoRolesInvolucrado()

    @Query("DELETE FROM depositos")
    suspend fun vaciarDepositos()

    @Query("DELETE FROM inspectores")
    suspend fun eliminarInspectores()

    // --- 2. MÉTODOS DE INSERCIÓN MASIVA ---

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarAlcoholimetros(lista: List<AlcoholimetrosEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarFaltas(lista: List<TipoFaltaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarVehiculos(lista: List<TipoVehiculoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarMarcas(lista: List<TipoMarcaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarModelos(lista: List<TipoModeloEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarProvincias(lista: List<TipoProvinciaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarPartidos(lista: List<TipoPartidoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarPaises(lista: List<PaisEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarLocalidades(lista: List<TipoLocalidadEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarCpostales(lista: List<TipoCpostalEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarActas(lista: List<TipoActaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarQuincenas(lista: List<QuincenaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE) // 👈 AGREGADO
    suspend fun insertarCategorias(lista: List<CategoriaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE) // 👈 AGREGADO
    suspend fun insertarCheckVehicular(lista: List<CheckVehicularEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE) // 👈 AGREGADO
    suspend fun insertarTipoVehicularCheck(lista: List<TipoVehiculoCheckEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarTipoRolesInvolucrado(lista: List<TipoRolInvolucradoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarDepositos(lista: List<DepositoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertarInspectores(inspectores: List<InspectorEntity>)

    // --- 3. TRANSACCIÓN MAESTRA QUE VA A LLAMAR EL WORKER ---
    @Transaction
    suspend fun actualizarCatalogoCompleto(
        alcoholimetros: List<AlcoholimetrosEntity>,
        faltas: List<TipoFaltaEntity>,
        vehiculos: List<TipoVehiculoEntity>,
        marcas: List<TipoMarcaEntity>,
        modelos: List<TipoModeloEntity>,
        provincias: List<TipoProvinciaEntity>,
        partidos: List<TipoPartidoEntity>,
        paises: List<PaisEntity>,
        localidades: List<TipoLocalidadEntity>,
        cpostales: List<TipoCpostalEntity>,
        actas: List<TipoActaEntity>,
        quincenas: List<QuincenaEntity>,
        categorias: List<CategoriaEntity>,
        checkvehicular: List<CheckVehicularEntity>,
        tipovehicularcheck: List<TipoVehiculoCheckEntity>,
        tipoRoles: List<TipoRolInvolucradoEntity>,
        depositos: List<DepositoEntity>,
        inspectores: List<InspectorEntity>
    ) {
        // Vaciamos todo primero
        vaciarAlcoholimetros()
        vaciarFaltas()
        vaciarVehiculos()
        vaciarMarcas()
        vaciarModelos()
        vaciarProvincias()
        vaciarPartidos()
        vaciarPaises()
        vaciarLocalidades()
        vaciarCpostal()
        vaciarActas()
        vaciarQuincenas()
        vaciarCategorias()
        vaciarCheckVehicular()
        vaciarTipoVehicularCheck()
        vaciarTipoRolesInvolucrado()
        vaciarDepositos()
        eliminarInspectores()

        // Insertamos el catálogo nuevo
        insertarAlcoholimetros(alcoholimetros)
        insertarFaltas(faltas)
        insertarVehiculos(vehiculos)
        insertarMarcas(marcas)
        insertarModelos(modelos)
        insertarProvincias(provincias)
        insertarPartidos(partidos)
        insertarPaises(paises)
        insertarLocalidades(localidades)
        insertarCpostales(cpostales)
        insertarActas(actas)
        insertarQuincenas(quincenas)
        insertarCategorias(categorias)
        insertarCheckVehicular(checkvehicular)
        insertarTipoVehicularCheck(tipovehicularcheck)
        insertarTipoRolesInvolucrado(tipoRoles)
        insertarDepositos(depositos)
        insertarInspectores(inspectores)
    }

    // --- 4. CONSULTAS DE LECTURA PARA LA UI ---

    @Query("SELECT * FROM alcoholimetros ORDER BY marca ASC")
    suspend fun obtenerAlcoholimetros(): List<AlcoholimetrosEntity>

    // Trae todas las faltas completas
    @Query("SELECT * FROM local_tipos_faltas ORDER BY codigo ASC")
    suspend fun obtenerListaFaltasDirecta(): List<TipoFaltaEntity>

    @Query("SELECT * FROM local_tipos_vehiculos ORDER BY nombre ASC")
    suspend fun obtenerTiposVehiculos(): List<TipoVehiculoEntity>


    @Query("SELECT * FROM local_tipo_marcas ORDER BY nombre ASC")
    suspend fun obtenerTodasLasMarcas(): List<TipoMarcaEntity>

    @Query("SELECT * FROM local_tipo_modelos WHERE marcaid = :marcaId ORDER BY nombre ASC")
    suspend fun obtenerModelosPorMarca(marcaId: Int): List<TipoModeloEntity>

    @Query("SELECT * FROM local_tipo_provincias ORDER BY nombre ASC")
    suspend fun obtenerProvincias(): List<TipoProvinciaEntity>

    @Query("SELECT * FROM local_tipo_provincias WHERE paisId = :paisId ORDER BY nombre ASC")
    suspend fun obtenerProvinciasPorPais(paisId: Int): List<TipoProvinciaEntity>

    @Query("SELECT * FROM local_tipo_partidos WHERE provinciaId = :provinciaId ORDER BY nombre ASC")
    suspend fun obtenerPartidosPorProvincia(provinciaId: Int): List<TipoPartidoEntity>

    @Query("SELECT * FROM local_tipo_localidades ORDER BY nombre ASC")
    suspend fun obtenerTodasLasLocalidades(): List<TipoLocalidadEntity>

    @Query("SELECT * FROM local_paises ORDER BY nombre ASC")
    suspend fun obtenerPaises(): List<PaisEntity>

    @Query("SELECT * FROM local_tipo_localidades WHERE provinciaid = :provinciaId ORDER BY nombre ASC")
    suspend fun obtenerLocalidadesPorProvincia(provinciaId: Int): List<TipoLocalidadEntity>

    @Query("SELECT * FROM local_tipo_localidades WHERE partidoId = :partidoId ORDER BY nombre ASC")
    suspend fun obtenerLocalidadesPorPartido(partidoId: Int): List<TipoLocalidadEntity>

    @Query("SELECT * FROM local_tipo_cpostales WHERE localidadId = :localidadId ORDER BY codigo ASC")
    suspend fun obtenerCpostalPorLocalidad(localidadId: Int): List<TipoCpostalEntity>

    @Query("SELECT * FROM local_tipos_actas")
    suspend fun obtenerTodosLosTiposActa(): List<TipoActaEntity>

    // 🕵️‍♂️ Corregido: SQLite no lleva el "INT" ahí. Busca directo en el rango.
    @Query("SELECT idJuzgado FROM configuracion_quincenas WHERE :dia BETWEEN diaInicio AND diaFin LIMIT 1")
    suspend fun obtenerJuzgadoPorDia(dia: Int): Int?

    // --- 4. CONSULTAS DE LECTURA ---
    @Query("SELECT * FROM categorias_inspeccion") // 👈 AGREGADO
    suspend fun obtenerTodasLasCategorias(): List<CategoriaEntity>

    @Query("SELECT * FROM param_checklist_vehicular ORDER BY ordenUi ASC")
    suspend fun obtenerTodasLasCheckVehicular(): List<CheckVehicularEntity>

    @Query("SELECT * FROM tipo_vehiculo_checklist ORDER BY ordenUi ASC")
    suspend fun obtenerTiposVehiculosCheck(): List<TipoVehiculoCheckEntity>

    // 🚀 CONSULTA CLAVE PARA PANTALLA:
    // Trae los campos del checklist que corresponden al tipo de vehículo seleccionado (ej. Auto vs Moto)
    @Query("""
        SELECT p.* FROM param_checklist_vehicular p
        INNER JOIN tipo_vehiculo_checklist tvc ON p.id = tvc.paramChecklistId
        WHERE tvc.tipoVehiculoId = :tipoVehiculoId
        ORDER BY tvc.ordenUi ASC
    """)
    suspend fun obtenerChecklistPorTipoVehiculo(tipoVehiculoId: Int): List<CheckVehicularEntity>

    // Método Fallback
    @Query("SELECT * FROM param_checklist_vehicular ORDER BY ordenUi ASC")
    suspend fun obtenerTodosLosChecklist(): List<CheckVehicularEntity>

    @Query("SELECT * FROM tipo_roles_involucrado")
    suspend fun obtenerTodosLosRolesInvolucrado(): List<TipoRolInvolucradoEntity>

    @Query("SELECT * FROM depositos ORDER BY nombre ASC")
    suspend fun obtenerDepositos(): List<DepositoEntity>

    @Query("SELECT * FROM inspectores WHERE reparticionId = :reparticionId OR reparticionId IS NULL ORDER BY nombreCompleto ASC")
    suspend fun obtenerInspectoresPorReparticion(reparticionId: Int): List<InspectorEntity>

    @Query("SELECT * FROM inspectores GROUP BY id ORDER BY nombreCompleto ASC")
    suspend fun obtenerTodosLosInspectores(): List<InspectorEntity>

    // --- 5. EJIDO URBANO (POLÍGONO) ---

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardarEjidoUrbano(ejido: EjidoUrbanoEntity)

    @Query("SELECT * FROM ejido_urbano WHERE id = 1 LIMIT 1")
    suspend fun obtenerEjidoUrbano(): EjidoUrbanoEntity?

    @Query("SELECT updatedAt FROM ejido_urbano WHERE id = 1 LIMIT 1")
    suspend fun obtenerUltimaFechaEjido(): String?
}