package com.chivilcoyactas

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.chivilcoyactas.mappers.toEntity // 👈 Importamos la función mapper
import com.chivilcoyactas.net.RetrofitClient

class CatalogoUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.d("WORKER_CATALOGO", "Iniciando actualización diaria de catálogos maestros...")

        return try {
            // 0. Obtener repartición del usuario logueado (si existe)
            val prefs = applicationContext.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
            val reparticionId = prefs.getInt("reparticion_id", 0).let { if (it == 0) null else it }

            // 1. Le pegamos a la API de Laravel enviando la repartición para filtrar inspectores
            val response = RetrofitClient.apiService.obtenerCatalogosMaestros(reparticionId)

            if (response.isSuccessful && response.body()?.success == true) {
                val catalogos = response.body()!!
                Log.d("WORKER_CATALOGO", "Catálogos descargados con éxito. Mapeando a Room...")

                // 2. Instanciamos la base de datos local
                val db = AppDatabase.getDatabase(applicationContext)

                // 3. Mapeamos los DTOs de red a las Entities de Room
                val listaInspectores = catalogos.inspectores?.map {
                    val nombreAMostrar = if (!it.nombreCompleto.isNullOrBlank()) {
                        it.nombreCompleto
                    } else {
                        "${it.apellido ?: ""}, ${it.nombre ?: ""}".trim(',',' ')
                    }
                    
                    InspectorEntity(
                        id = it.id,
                        legajo = it.legajo ?: "",
                        nombreCompleto = nombreAMostrar,
                        reparticionId = it.reparticionId ?: 0
                    )
                } ?: emptyList()

                val listaAlcoholimetros = catalogos.alcoholimetros.map {
                    AlcoholimetrosEntity(id = it.id, marca = it.marca, modelo = it.modelo, nroSerie = it.nroSerie, codHomologacion = it.codHomologacion)
                }

                val listaFaltas = catalogos.tiposFalta.map {
                    TipoFaltaEntity(id = it.id, codigo = it.codigoArticulo, descripcionCorta = it.descripcionCorta, descripcionPlantilla = it.descripcionPlantilla)
                }

                val listaVehiculos = catalogos.tiposVehiculo.map {
                    TipoVehiculoEntity(id = it.id, nombre = it.nombre)
                }
                val listaMarcas = catalogos.tipoMarcas.map {
                    TipoMarcaEntity(id = it.id, nombre = it.nombre)
                }
                val listaModelos = catalogos.tipoModelos.map {
                    TipoModeloEntity(id = it.id, nombre = it.nombre, marcaId = it.idMarca)
                }
                val listaPaises = catalogos.paises?.map {
                    PaisEntity(id = it.id, nombre = it.nombre)
                } ?: emptyList()

                val listaProvincias = catalogos.tipoProvincias.map {
                    TipoProvinciaEntity(id = it.id, nombre = it.nombre, paisId = it.idPais)
                }
                val listaPartidos = catalogos.tipoPartidos?.map {
                    TipoPartidoEntity(id = it.id, nombre = it.nombre, provinciaId = it.idProvincia)
                } ?: emptyList()

                val listaLocalidades = catalogos.tipoLocalidades.map {
                    TipoLocalidadEntity(id = it.id, nombre = it.nombre, provinciaId = it.idProvincia, partidoId = it.idPartido)
                }
                val listaCpostales = catalogos.tipoCpostal.map {
                    TipoCpostalEntity(id = it.id, codigo = it.codigo, localidadId = it.idLocalidad)
                }
                val listaActas = catalogos.tiposActa.map {
                    TipoActaEntity(id = it.id, nombre = it.nombre, requiereFaltas = it.requiereFaltas)
                }

                val listaQuincenas = catalogos.quincenas.map {
                    QuincenaEntity(
                        id = it.id,
                        diaInicio = it.diaInicio,
                        diaFin = it.diaFin,
                        idJuzgado = it.idJuzgado
                    )
                }

                val listaCategorias = catalogos.categoriasInspeccion?.map {
                    CategoriaEntity(id = it.id, nombre = it.nombre)
                } ?: emptyList()

                val listaCheckVehicular = catalogos.paramChecklistVehicular?.map {
                    CheckVehicularEntity(
                        id = it.id,
                        codigoClave = it.codigoClave,
                        etiquetaVisible = it.etiquetaVisible,
                        tipoDato = it.tipoDato,
                        opcionesLista = it.opcionesLista,
                        ordenUi = it.ordenUi,
                        sectorVehiculo = it.sectorVehiculo
                    )
                } ?: emptyList()

                val listaTipoVehiculoCheck = catalogos.tipoVehiculoChecklist?.map {
                    TipoVehiculoCheckEntity(
                        tipoVehiculoId = it.tipoVehiculoId,
                        paramChecklistId = it.paramChecklistId,
                        ordenUi = it.ordenUi,
                        esObligatorio = it.esObligatorio
                    )
                } ?: emptyList()

                val listaTipoRoles = catalogos.tipoRolesInvolucrado?.map {
                    TipoRolInvolucradoEntity(
                        id = it.id,
                        codigo = it.codigo,
                        requiereLicencia = it.requiereLicencia
                    )
                } ?: emptyList()

                val listaDepositos = catalogos.depositos?.map {
                    DepositoEntity(id = it.id, nombre = it.nombre)
                } ?: emptyList()

                // 4. Mandamos todo a Room bajo una transacción segura
                db.catalogoDao().actualizarCatalogoCompleto(
                    alcoholimetros = listaAlcoholimetros,
                    faltas = listaFaltas,
                    vehiculos = listaVehiculos,
                    marcas = listaMarcas,
                    modelos = listaModelos,
                    provincias = listaProvincias,
                    partidos = listaPartidos,
                    paises = listaPaises,
                    localidades = listaLocalidades,
                    cpostales = listaCpostales,
                    actas = listaActas,
                    quincenas = listaQuincenas,
                    categorias = listaCategorias,
                    checkvehicular = listaCheckVehicular,
                    tipovehicularcheck = listaTipoVehiculoCheck,
                    tipoRoles = listaTipoRoles,
                    depositos = listaDepositos,
                    inspectores = listaInspectores
                )

                // 🚀 5. PROCESAMIENTO INTELIGENTE DEL EJIDO URBANO
                catalogos.ejidoUrbano?.let { ejidoDto ->
                    val fechaLocal = db.catalogoDao().obtenerUltimaFechaEjido()
                    val fechaRemota = ejidoDto.updatedAt

                    // Solo guardamos o reemplazamos si no existe en Room o si cambió la fecha en Laravel
                    if (fechaLocal == null || fechaLocal != fechaRemota) {
                        db.catalogoDao().guardarEjidoUrbano(ejidoDto.toEntity())
                        Log.d("WORKER_CATALOGO", "✅ Ejido Urbano actualizado en Room.")
                    } else {
                        Log.d("WORKER_CATALOGO", "ℹ️ Ejido Urbano sin cambios. Se omite reescritura.")
                    }
                }

                Log.d("WORKER_CATALOGO", "¡Catálogos actualizados en Room de forma limpia y transparente!")
                Result.success()
            } else {
                Log.e("WORKER_CATALOGO", "Error en el servidor al traer catálogos: ${response.code()}")
                Result.retry() // Reintenta más tarde si es un problema del servidor
            }
        } catch (e: Exception) {
            Log.e("WORKER_CATALOGO", "Fallo de red o excepción al actualizar catálogos", e)
            Result.retry() // Si se cortó el internet, WorkManager lo vuelve a correr al recuperar señal
        }
    }
}
