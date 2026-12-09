package com.chivilcoyactas

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.liveData
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.workDataOf
import com.chivilcoyactas.net.RetrofitClient
import com.chivilcoyactas.net.SincronizacionWorker
import com.chivilcoyactas.utils.FileDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class TipoFormulario { TRANSITO, INSPECCION }

data class Infraccion(val id: Int = 0, val codigo: String, val nombre: String)

data class FotoItem(
    val bitmap: Bitmap,
    var rutaLocal: String? = null,
    var urlRemota: String? = null
)

data class PersonaVinculada(
    var nombre: String = "",
    var dni: String = "",
    var tieneLicencia: Boolean = false,
    var nroLicencia: String = "",
    var calle: String = "",
    var altura: String = "",
    var provincia: String = "BUENOS AIRES",
    var partido: String = "CHIVILCOY",
    var localidad: String = "CHIVILCOY",
    var cp: String = "6620",
    var pais: String = "ARGENTINA",
    var idCalle: Int? = null,
    var idProvincia: Int? = null,
    var idPartido: Int? = null,
    var idLocalidad: Int? = null,
    var idPais: Int? = 32,
    var tipoVinculo: String? = null,
    var firmaPath: String? = null,
    var firmaUrlRemota: String? = null
)

class ActaViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val catalogoDao = db.catalogoDao()

    private val _listaFotos = MutableLiveData<List<FotoItem>>(emptyList())
    val listaFotos: LiveData<List<FotoItem>> get() = _listaFotos

    var modoSecuestroDerivado: Boolean = false
    var firmaInfractorPath: String? = null
    var firmaInfractorUrlRemota: String? = null
    var firmaInspectorPath: String? = null
    var firmaInspectorUrlRemota: String? = null
    var firmaInspectorBase64: String? = null
    var firmaPeritoPath: String? = null
    var firmaPeritoBase64: String? = null
    var firmaPeritoUrlRemota: String? = null
    var infractorSeNiegaAFirmar: Boolean = false
    val refreshFirmas = MutableLiveData<Boolean>()
    var procTipoInmueble: String = ""
    var idActaLocal: Long = 0L
    var idServer: Long? = null
    var currentActaId: Long? = 0L // 🚀 Agregado para compatibilidad con HojaRutaFragment

    var tipoFormulario: TipoFormulario = TipoFormulario.TRANSITO

    // 🚀 CATÁLOGOS OPTIMIZADOS (Listas de Strings ya procesadas)
    private val _faltasStrings = MutableLiveData<List<String>>()
    val faltasStrings: LiveData<List<String>> get() = _faltasStrings

    private val _callesStrings = MutableLiveData<List<String>>()
    val callesStrings: LiveData<List<String>> get() = _callesStrings

    private val _paisesStrings = MutableLiveData<List<String>>()
    val paisesStrings: LiveData<List<String>> get() = _paisesStrings

    private val _provinciasStrings = MutableLiveData<List<String>>()
    val provinciasStrings: LiveData<List<String>> get() = _provinciasStrings

    private val _partidosStrings = MutableLiveData<List<String>>()
    val partidosStrings: LiveData<List<String>> get() = _partidosStrings

    private val _localidadesStrings = MutableLiveData<List<String>>()
    val localidadesStrings: LiveData<List<String>> get() = _localidadesStrings

    private val _tiposVehiculoStrings = MutableLiveData<List<String>>()
    val tiposVehiculoStrings: LiveData<List<String>> get() = _tiposVehiculoStrings

    private val _marcasStrings = MutableLiveData<List<String>>()
    val marcasStrings: LiveData<List<String>> get() = _marcasStrings

    private val _todasLasFaltas = MutableLiveData<List<TipoFaltaEntity>>()
    val todasLasFaltas: LiveData<List<TipoFaltaEntity>> get() = _todasLasFaltas

    private val _todosLosTiposVehiculo = MutableLiveData<List<TipoVehiculoEntity>>()
    val todosLosTiposVehiculo: LiveData<List<TipoVehiculoEntity>> get() = _todosLosTiposVehiculo

    private val _todasLasMarcas = MutableLiveData<List<TipoMarcaEntity>>()
    val todasLasMarcas: LiveData<List<TipoMarcaEntity>> get() = _todasLasMarcas

    private val _todosLosPaises = MutableLiveData<List<PaisEntity>>()
    val todosLosPaises: LiveData<List<PaisEntity>> get() = _todosLosPaises

    private val _todasLasProvincias = MutableLiveData<List<TipoProvinciaEntity>>()
    val todasLasProvincias: LiveData<List<TipoProvinciaEntity>> get() = _todasLasProvincias

    private val _todosLosPartidos = MutableLiveData<List<TipoPartidoEntity>>()
    val todosLosPartidos: LiveData<List<TipoPartidoEntity>> get() = _todosLosPartidos

    private val _todasLasLocalidades = MutableLiveData<List<TipoLocalidadEntity>>()
    val todasLasLocalidades: LiveData<List<TipoLocalidadEntity>> get() = _todasLasLocalidades

    private val _todosLosRolesInvolucrado = MutableLiveData<List<TipoRolInvolucradoEntity>>()
    val todosLosRolesInvolucrado: LiveData<List<TipoRolInvolucradoEntity>> get() = _todosLosRolesInvolucrado

    fun precargarListasPesadas(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_faltasStrings.value.isNullOrEmpty()) {
                val lista = catalogoDao.obtenerListaFaltasDirecta()
                _todasLasFaltas.postValue(lista)
                _faltasStrings.postValue(lista.map { "${it.codigo} - ${it.descripcionCorta}" })
            }
            if (_callesStrings.value.isNullOrEmpty()) {
                val calles = context.resources.getStringArray(R.array.calles_chivilcoy_list).toList()
                _callesStrings.postValue(calles)
            }
            if (_paisesStrings.value.isNullOrEmpty()) {
                val entities = catalogoDao.obtenerPaises()
                _todosLosPaises.postValue(entities)
                _paisesStrings.postValue(entities.map { it.nombre.uppercase() })
            }
            if (_provinciasStrings.value.isNullOrEmpty()) {
                val entities = catalogoDao.obtenerProvincias()
                _todasLasProvincias.postValue(entities)
                _provinciasStrings.postValue(entities.map { it.nombre.uppercase() })
            }
            if (_partidosStrings.value.isNullOrEmpty()) {
                val provId = idProvincia ?: 1
                val entities = catalogoDao.obtenerPartidosPorProvincia(provId)
                _todosLosPartidos.postValue(entities)
                _partidosStrings.postValue(entities.map { it.nombre.uppercase() })
            }
            if (_localidadesStrings.value.isNullOrEmpty()) {
                val partId = idPartido ?: 1
                val entities = catalogoDao.obtenerLocalidadesPorPartido(partId)
                _todasLasLocalidades.postValue(entities)
                _localidadesStrings.postValue(entities.map { it.nombre.uppercase() })
            }
            if (_tiposVehiculoStrings.value.isNullOrEmpty()) {
                val entities = catalogoDao.obtenerTiposVehiculos()
                _todosLosTiposVehiculo.postValue(entities)
                _tiposVehiculoStrings.postValue(entities.map { it.nombre.uppercase() })
            }
            if (_marcasStrings.value.isNullOrEmpty()) {
                val entities = catalogoDao.obtenerTodasLasMarcas()
                _todasLasMarcas.postValue(entities)
                _marcasStrings.postValue(entities.map { it.nombre.uppercase() })
            }
            if (_todosLosRolesInvolucrado.value.isNullOrEmpty()) {
                _todosLosRolesInvolucrado.postValue(catalogoDao.obtenerTodosLosRolesInvolucrado())
            }
        }
    }

    /**
     * 🚀 BARRIDO DE SEGURIDAD: Encola todos los trabajadores de sincronización 
     * para actas que hayan quedado en estado PENDIENTE en la base de datos local.
     */
    fun sincronizarPendientes() {
        // 🚀 Aprovechamos para limpiar archivos huérfanos al inicio
        viewModelScope.launch {
            com.chivilcoyactas.utils.GestionArchivosHelper.ejecutarLimpiezaProfunda(getApplication(), db)
        }

        val req = OneTimeWorkRequestBuilder<SincronizacionWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            // No pasamos ID para que el Worker ejecute el barrido general
            .build()
        WorkManager.getInstance(getApplication()).enqueueUniqueWork(
            "barrido_sincro_inicial",
            ExistingWorkPolicy.KEEP,
            req
        )
    }

    var listaReparticiones: List<ReparticionDto> = emptyList()
    var idReparticionSeleccionada: Int? = null
    var idTipoActaSeleccionada: Int? = null

    var fecha: String = ""
    var hora: String = ""
    var catalogoCategorias: List<CategoriaEntity> = emptyList()
    var categoriasSeleccionadas = mutableListOf<String>()
    var reparticionActual: String = ""
    var listaTiposActaDisponibles: List<TipoActaDto> = emptyList()
    var tipoActa: Int? = null
    var listaTiposBienesDisponibles: List<TipoBienDto> = emptyList()
    var idTipoBienSeleccionado: Int? = null
    var bienesSeleccionadosIds: MutableSet<Int> = mutableSetOf()
    var nroActa: String = ""
    var idSistema: String = ""
    var codigoValidacion: String = ""
    var idHojaRuta: Int? = null
    var nro: String = ""
    var nombreInfractor: String = ""
    var esNuevaActa: Boolean = false

    var secuenciaActual: Int = 0
    var androidId: String = ""
    var serie: String = "E"
    var anio: Int = Calendar.getInstance().get(Calendar.YEAR)
    var puntoEmisionId: Int = 0

    var esOperativo: Boolean = false
    var ejidoUrbano: Int = -1
    var idProvincia: Int? = 1 // Chivilcoy/BA suele ser 1 en tu log
    var provincia: String = "BUENOS AIRES"
    var idPartido: Int? = 1
    var partido: String = "CHIVILCOY"
    var idLocalidad: Int? = 1
    var localidad: String = "CHIVILCOY"
    var calle: String = ""
    var altura: Int? = null
    var ubTieneDetalleAdicional: Boolean = false
    var ubDepto: String = ""
    var ubReferencia: String = ""
    var latitud: Double = 0.0
    var longitud: Double = 0.0

    var listaFaltasSeleccionadas: MutableList<Infraccion> = mutableListOf()
    var ftRetencion: Boolean = false
    var ftObservaciones: String = ""

    var procAccion: String = ""
    var procCheckComercio: Boolean = false
    var procCheckInmueble: Boolean = false
    var procCheckVehiculo: Boolean = false
    var procRefActa: String = ""
    var comNombreFantasia: String = ""
    var procMotivo: String = ""
    var procPresenteEn: String = ""
    var procAtendidoPor: String = ""
    var procDniAtendido: String = ""
    var procCarácter: String = ""
    var comHabNumero: String = ""
    var comRubro: String = ""

    // 🚀 AGREGADOS PARA RESTAURACIÓN
    var procCausa: String = ""
    var catCirc: String = ""
    var catSeccion: String = ""
    var catChacraNro: String = ""
    var catChacraLet: String = ""
    var catQuintaNro: String = ""
    var catQuintaLet: String = ""
    var catFraccionNro: String = ""
    var catFraccionLet: String = ""
    var catManzanaNro: String = ""
    var catManzanaLet: String = ""
    var catParcelaNro: String = ""
    var catParcelaLet: String = ""
    var catSubparcelaNro: String = ""
    var catSubparcelaLet: String = ""
    var catUF: String = ""
    var catPartidaMunicipal: String = ""

    var niegaDatos: Int = -1
    var motivoDatos: String = ""
    var ApellidoNombreInfractor: String = ""
    var dniInfractor: String = ""
    var tieneLicencia: Boolean = false
    var nroLicencia: String = ""
    var calleInfractor: String = ""
    var alturaInfractor: String = ""
    var provinciaInfractor: String = "BUENOS AIRES"
    var partidoInfractor: String = "CHIVILCOY"
    var localidadInfractor: String = "CHIVILCOY"
    var cpInfractor: String = "6620"
    var paisInfractor: String = "ARGENTINA"
    var idCalleInfractor: Int? = null
    var idProvinciaInfractor: Int? = 1
    var idPartidoInfractor: Int? = 1
    var idLocalidadInfractor: Int? = 1
    var idPaisInfractor: Int? = 32
    var vinculoLugar: String = ""

    var datosPersonasVinculadas: MutableMap<String, PersonaVinculada> = mutableMapOf()

    val listaInfractores: List<PersonaVinculada>
        get() {
            val mapa = mutableMapOf<String, PersonaVinculada>()
            val rolesPorClave = mutableMapOf<String, MutableSet<String>>()

            fun obtenerClave(dni: String, nombre: String): String {
                val d = dni.replace(".", "").replace("-", "").trim()
                return if (d.isNotEmpty()) d else nombre.trim().lowercase()
            }

            fun agregarRoles(clave: String, rolesString: String?) {
                if (rolesString.isNullOrBlank()) return
                val set = rolesPorClave.getOrPut(clave) { mutableSetOf() }
                rolesString.split(",").forEach {
                    val r = it.trim()
                    if (r.isNotEmpty()) set.add(r)
                }
            }

            if (ApellidoNombreInfractor.isNotBlank() || dniInfractor.isNotBlank()) {
                val clave = obtenerClave(dniInfractor, ApellidoNombreInfractor)
                val rol = if (tipoFormulario == TipoFormulario.TRANSITO) "Conductor" else vinculoLugar
                agregarRoles(clave, if (rol.isNullOrBlank()) "Infractor" else rol)

                mapa[clave] = PersonaVinculada(
                    nombre = ApellidoNombreInfractor,
                    dni = dniInfractor,
                    tieneLicencia = tieneLicencia,
                    nroLicencia = nroLicencia,
                    calle = calleInfractor,
                    altura = alturaInfractor,
                    provincia = provinciaInfractor,
                    partido = partidoInfractor,
                    localidad = localidadInfractor,
                    cp = cpInfractor,
                    pais = paisInfractor,
                    idProvincia = idProvinciaInfractor,
                    idPartido = idPartidoInfractor,
                    idLocalidad = idLocalidadInfractor,
                    idCalle = idCalleInfractor,
                    idPais = idPaisInfractor,
                    tipoVinculo = "",
                    firmaPath = firmaInfractorPath,
                    firmaUrlRemota = firmaInfractorUrlRemota
                )
            }

            datosPersonasVinculadas.forEach { (rol, p) ->
                val clave = obtenerClave(p.dni, p.nombre)
                agregarRoles(clave, rol)
                if (!mapa.containsKey(clave)) {
                    mapa[clave] = p.copy()
                } else {
                    if (mapa[clave]?.firmaPath == null) mapa[clave]?.firmaPath = p.firmaPath
                    if (mapa[clave]?.firmaUrlRemota == null) mapa[clave]?.firmaUrlRemota = p.firmaUrlRemota
                }
            }

            mapa.forEach { (clave, persona) ->
                val roles = rolesPorClave[clave] ?: mutableSetOf()
                if (roles.isEmpty()) roles.add("Infractor")
                val prioritario = when {
                    roles.contains("Propietario") -> "Propietario"
                    roles.contains("Conductor") -> "Conductor"
                    roles.contains("Encargado") -> "Encargado"
                    else -> roles.filter { it != "Infractor" }.firstOrNull() ?: (if (tipoFormulario == TipoFormulario.TRANSITO) "Conductor" else "Infractor")
                }
                persona.tipoVinculo = prioritario
            }
            return mapa.values.toList()
        }

    var tipoVehiculo: String = ""
    var idTipoVehiculoSeleccionado: Int? = null
    var dominio: String = ""
    var marca: String = ""
    var idMarcaSeleccionada: Int? = null
    var modelo: String = ""
    var idModeloSeleccionado: Int? = null
    var esPropietario: Boolean = true
    var procedimientoVeh: String = ""

    var hacerTestAlcoholemia: Boolean = false
    var alcoholimetroId: Int? = null
    var alcoMarca: String? = ""
    var alcoModelo: String? = ""
    var alcoSerie: String? = ""
    var alcoAprobacion: String? = ""
    var ftResultado: Double = 0.0
    var seNegoControl: Boolean = false
    var retencionVehiculo: Boolean = false
    var retencionLicencia: Boolean = false
    var retencionAnimal: Boolean = false
    var idDepositoSeleccionado: Int? = null
    var nombreDepositoSeleccionado: String? = null
    var peritoVerificador: String? = null
    var peritoLegajo: String? = null
    var peritoNombreManual: String? = null
    var idPeritoVerificador: Int? = null
    var observacionesPericia: String? = null
    val bienesDescripciones = mutableMapOf<Int, String>()
    val inventarioDinamico = mutableMapOf<String, String>()
    var inventarioSecuestro = mutableMapOf<String, String>()
    var incluyoInterior: Boolean = false

    var Testigo1Pais: String = "ARGENTINA"
    var Testigo1Provincia: String = "BUENOS AIRES"
    var Testigo1Partido: String = "CHIVILCOY"
    var Testigo2Pais: String = "ARGENTINA"
    var Testigo2Provincia: String = "BUENOS AIRES"
    var Testigo2Partido: String = "CHIVILCOY"
    var Testigo1Dni: String = ""
    var Testigo1Nombre: String = ""
    var Testigo1Calle: String = ""
    var Testigo1CalleNro: String = ""
    var Testigo1Localidad: String = "CHIVILCOY"
    var Testigo1Cp: String = ""
    var Testigo1IdProvincia: Int? = null
    var Testigo1IdPartido: Int? = null
    var Testigo1IdLocalidad: Int? = null
    var Testigo1IdPais: Int? = null
    var Testigo1IdCalle: Int? = null
    var Testigo1FirmaPath: String? = null
    var Testigo1FirmaUrlRemota: String? = null
    var Testigo2Dni: String = ""
    var Testigo2Nombre: String = ""
    var Testigo2Calle: String = ""
    var Testigo2CalleNro: String = ""
    var Testigo2Localidad: String = "CHIVILCOY"
    var Testigo2Cp: String = ""
    var Testigo2IdProvincia: Int? = null
    var Testigo2IdPartido: Int? = null
    var Testigo2IdLocalidad: Int? = null
    var Testigo2IdPais: Int? = null
    var Testigo2IdCalle: Int? = null
    var Testigo2FirmaPath: String? = null
    var Testigo2FirmaUrlRemota: String? = null

    var procedimiento: String = ""
    var seNiegaAFirmar: Boolean = false
    var observaciones: String = ""

    suspend fun procesarYGuardarBorradores(borradores: List<ActaBorradorDto>) = withContext(Dispatchers.IO) {
        val todosLosTiposActa = catalogoDao.obtenerTodosLosTiposActa()

        // Determinamos el tipo de formulario que estamos sincronizando basándonos en los borradores que llegan
        // Si no hay borradores, usamos el tipo de formulario actual del ViewModel.
        val tipoSincronizado = if (borradores.isNotEmpty()) {
            val d = borradores.first()
            if (d.vehiculo?.isNotEmpty() == true || d.esSecuestroDerivado == true) "TRANSITO" else "INSPECCION"
        } else {
            tipoFormulario.name
        }

        // 1. Obtener los IDs de servidor que tenemos actualmente guardados localmente PARA ESTE TIPO
        val idsLocalesConServer = if (tipoSincronizado == "TRANSITO") {
            db.actaDao().obtenerIdsServerTransito()
        } else {
            db.actaDao().obtenerIdsServerInspeccion()
        }

        val idsNuevos = borradores.map { it.idServer.toLong() }.toSet()

        // 2. Eliminar los que ya no vienen en la respuesta (fueron resueltos o eliminados en el backend)
        for (idServ in idsLocalesConServer) {
            if (!idsNuevos.contains(idServ)) {
                val idLocal = db.actaDao().buscarIdLocalPorServer(idServ)
                if (idLocal != null) {
                    db.actaDao().eliminarActaLocalCompletaConArchivos(idLocal)
                }
            }
        }

        // 3. Procesar e insertar/actualizar los que vienen
        borradores.forEach { dto ->
            val idServ = dto.idServer.toLong()
            val existingIdLocal = db.actaDao().buscarIdLocalPorServer(idServ)

            val actaCab = ActaEntity(
                idLocal = existingIdLocal ?: 0L,
                idServer = idServ,
                nroActa = dto.nroActa ?: "PENDIENTE",
                idReparticion = dto.idReparticion,
                tipoActa = dto.tipoActa,
                fecha = dto.fecha,
                hora = dto.hora,
                latitud = dto.latitud?.toDoubleOrNull() ?: 0.0,
                longitud = dto.longitud?.toDoubleOrNull() ?: 0.0,
                idProvincia = dto.idProvincia,
                idPartido = dto.idPartido,
                idLocalidad = dto.idLocalidad,
                nombreCalle = dto.nombreCalle ?: "",
                alturaCalle = dto.alturaCalle?.toIntOrNull(),
                detalleReferencia = dto.detalleReferencia,
                detalleFalta = dto.detalleFalta,
                observaciones = dto.observaciones,
                procTipoInmueble = dto.procTipoInmueble?.toString(),
                serie = dto.serie ?: "E",
                puntoEmisionId = dto.puntoEmisionId ?: 0, // 🚀 RECUPERAR PUNTO DE EMISIÓN ORIGINAL
                anio = dto.anio ?: Calendar.getInstance().get(Calendar.YEAR),
                secuencia = dto.secuencia ?: 0,
                // 🚀 Usamos el estado real del servidor (ENVIADA para tránsito, BORRADOR para inspección)
                estadoEnvio = dto.estado ?: "BORRADOR",
                idInspector = getApplication<Application>().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE).getInt("INSPECTOR_ID", -1),
                ejidoUrbano = -1
            )

            val idLocal = db.actaDao().insertarCabecera(actaCab)

            // Limpiar datos previos si el acta ya existía localmente para evitar duplicados en las tablas hijas
            if (existingIdLocal != null) {
                db.actaDao().eliminarInfractoresPorActa(idLocal)
                db.actaDao().eliminarFaltasPorActa(idLocal)
                db.actaDao().eliminarVehiculoPorActa(idLocal)
                db.actaDao().eliminarAlcoholemiaPorActa(idLocal)
                db.actaDao().eliminarMedidasPreventivasPorActa(idLocal)
                db.actaDao().eliminarBienesRetenidosPorActa(idLocal)
                db.actaDao().eliminarSecuestrosPorActa(idLocal)
                db.actaDao().eliminarTestigosPorActa(idLocal)
                db.actaDao().eliminarProcedimientoPorActa(idLocal)
                db.actaDao().eliminarComercioPorActa(idLocal)
                db.actaDao().eliminarCatastroPorActa(idLocal)
                db.actaDao().eliminarMediaPorActaId(idLocal)
            }

            db.actaDao().insertarFaltas(dto.faltas.map { cod ->
                val desc = todasLasFaltas.value?.find { it.codigo == cod }?.descripcionCorta ?: "Falta $cod"
                ActaFaltasEntity(actaId = idLocal, codigoFalta = cod, descripcion = desc)
            })

            db.actaDao().insertarInfractores(dto.vinculados.map { v ->
                ActaInfractorEntity(
                    actaId = idLocal,
                    nombreCompleto = v.nombre ?: "",
                    dni = v.dni ?: "",
                    calle = v.calle ?: "",
                    altura = v.altura ?: "",
                    provincia = v.provincia ?: "BUENOS AIRES",
                    partido = v.partido ?: "CHIVILCOY",
                    localidad = v.localidad ?: "CHIVILCOY",
                    cp = v.cp ?: "6620",
                    nroLicencia = v.nro_licencia,
                    vinculoLugar = v.rol_codigo ?: "INFRACTOR",
                    firmaUrlRemota = v.rutaFirma,
                    niegaDatos = 0
                )
            })

            dto.testigos?.let { lista ->
                db.actaDao().insertarTestigos(lista.map { t ->
                    ActaTestigoEntity(
                        actaId = idLocal,
                        nombreOriginal = "${t.nombre ?: ""} ${t.apellido ?: ""}".trim(),
                        dniOriginal = t.dni ?: "",
                        domicilioOriginal = t.domicilio ?: "",
                        calleOriginal = t.domicilio ?: "", // 🚀 AGREGADO: Mapeo de calle para la UI
                        alturaCalle = t.altura ?: "",
                        provinciaOriginal = t.provincia ?: "BUENOS AIRES",
                        partidoOriginal = t.partido ?: "CHIVILCOY",
                        localidadOriginal = t.localidad ?: "CHIVILCOY",
                        cpOriginal = t.cp ?: "",
                        firmaUrlRemota = t.rutaFirma
                    )
                })
            }

            dto.fotos?.let { lista ->
                db.actaDao().insertarMedia(lista.map { f ->
                    ActaMediaEntity(
                        actaId = idLocal,
                        tipoMedia = f.tipo,
                        rutaArchivo = "",
                        urlRemota = f.ruta
                    )
                })
            }

            // 🚀 Manejamos la lista de vehículos (tomamos el primero si existe)
            dto.vehiculo?.firstOrNull()?.let { v ->
                db.actaDao().insertarVehiculo(
                    ActaVehiculoEntity(
                        actaId = idLocal,
                        dominio = v.dominio ?: "",
                        marca = v.marca ?: "",
                        idMarca = v.idMarca,
                        modelo = v.modelo ?: "",
                        idModelo = v.idModelo,
                        tipoVehiculo = v.tipoVehiculo ?: "",
                        idTipoVehiculo = v.idTipoVehiculo,
                        color = v.color
                    )
                )
            }

            dto.alcoholemia?.let { a ->
                db.actaDao().insertarAlcoholemia(
                    ActaAlcoholemiaEntity(
                        actaId = idLocal,
                        resultadoAlcoholemia = a.resultado ?: 0.0,
                        marcaAlcoholimetro = a.marca ?: "S/M",
                        modeloAlcoholimetro = a.modelo ?: "S/M",
                        nroSerieAlcoholimetro = a.serie ?: "S/N",
                        codAprobacionAlcoholimetro = a.codAprobacion ?: "S/C",
                        seNegoControl = a.seNego ?: false
                    )
                )
            }

            // 🚀 Persistencia del Secuestro Derivado (Criterio estricto)
            val esDerivada = dto.esSecuestroDerivado == true && dto.estado == "ENVIADA"
            
            if (esDerivada) {
                val m = dto.medidaPreventiva
                db.actaDao().insertarMedidasPreventivas(
                    ActaMedidaPreventivaEntity(
                        actaId = idLocal,
                        retencionVehiculo = m?.retencionVehiculo ?: true,
                        retencionLicencia = m?.retencionLicencia ?: false,
                        idDeposito = m?.idDeposito,
                        nombreDeposito = m?.nombreDeposito,
                        esSecuestroDerivado = true,
                        observacionesMedida = m?.observaciones
                    )
                )
            } else {
                dto.medidaPreventiva?.let { m ->
                    db.actaDao().insertarMedidasPreventivas(
                        ActaMedidaPreventivaEntity(
                            actaId = idLocal,
                            retencionVehiculo = m.retencionVehiculo ?: false,
                            retencionLicencia = m.retencionLicencia ?: false,
                            idDeposito = m.idDeposito,
                            nombreDeposito = m.nombreDeposito,
                            esSecuestroDerivado = false,
                            observacionesMedida = m.observaciones
                        )
                    )
                }
            }

            // 🚀 Persistencia del Inventario Dinámico (Secuestro)
            dto.medidaPreventiva?.inventario?.let { lista ->
                db.actaDao().insertarSecuestro(lista.map { item ->
                    ActaSecuestroEntity(
                        actaId = idLocal,
                        codigoClave = item.codigo,
                        valor = item.valor
                    )
                })
            }

            dto.comercio?.let { c ->
                db.actaDao().insertarComercio(
                    ActaComercioEntity(
                        actaId = idLocal,
                        nombreComercio = c.nombreComercio ?: "",
                        nroHabilitacionMunicipal = c.nroHabilitacion,
                        rubroComercio = c.rubro ?: ""
                    )
                )
            }

            dto.catastro?.let { cat ->
                db.actaDao().insertarCatastro(
                    ActaCatastroEntity(
                        actaId = idLocal,
                        ctCirc = cat.circ,
                        ctSecc = cat.secc,
                        ctChaqNro = cat.chNro,
                        ctChaqLet = cat.chLet,
                        ctQuinNro = cat.quinNro,
                        ctQuinLet = cat.quinLet,
                        ctFracNro = cat.fracNro,
                        ctFracLetra = cat.fracLetra,
                        ctMzNro = cat.mzNro,
                        ctMzLet = cat.mzLet,
                        ctParcNro = cat.parcNro,
                        ctParcLet = cat.parcLet,
                        ctSubParc = cat.subParc,
                        ctUf = cat.uf,
                        partidaMunicipal = cat.partidaMunicipal
                    )
                )
            }

            // 🚀 PERSISTENCIA DE PROCEDIMIENTO PARA BORRADORES DE INSPECCIÓN
            if (tipoSincronizado == "INSPECCION") {
                val nombreAccion = todosLosTiposActa.find { it.id == dto.tipoActa }?.nombre ?: ""
                db.actaDao().insertarProcedimiento(
                    ActaProcedimientoEntity(
                        actaId = idLocal,
                        tipoInspeccion = "Inspección Gral",
                        nroReferenciaActa = dto.detalleReferencia ?: "",
                        seProcedeA = nombreAccion
                    )
                )
            }
        }
    }

    suspend fun guardarActaLocal(estadoActa: String): Long = withContext(Dispatchers.IO) {
        val ahora = Date()
        if (fecha.isBlank()) fecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(ahora)
        if (hora.isBlank()) hora = SimpleDateFormat("HH:mm", Locale.getDefault()).format(ahora)

        val calendar = Calendar.getInstance().apply { time = ahora }
        val diaDelMes = calendar.get(Calendar.DAY_OF_MONTH)
        val juzgadoAsignado = db.catalogoDao().obtenerJuzgadoPorDia(diaDelMes) ?: 1

        val prefs = getApplication<Application>().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
        val idInspectorLogueado = prefs.getInt("INSPECTOR_ID", -1)
        val puntoEmisionIdLogueado = prefs.getInt("PUNTO_EMISION_ID", 0)
        val puntoCodigoLogueado = prefs.getInt("PUNTO_EMISION_CODIGO", 0)
        val androidIdLogueado = prefs.getString("DEVICE_ID", "") ?: ""
        val idReparticionSesion = prefs.getInt("REPARTICION_ID", -1)
        
        val idTipoActa = idTipoActaSeleccionada ?: throw IllegalStateException("No se seleccionó un tipo de acta válido")

        var serieActa = serie
        var anioActa = if (anio > 0) anio else calendar.get(Calendar.YEAR)
        var secuenciaActa = secuenciaActual
        val puntoCodigoActa = puntoCodigoLogueado // Se asume el del inspector actual para la serie del dispositivo

        if (secuenciaActa <= 0) {
            val sec = obtenerYSumaSecuencia(db.puntoSecuenciaDao(), androidIdLogueado, puntoCodigoLogueado)
            serieActa = sec.serie
            anioActa = sec.anio
            secuenciaActa = sec.ultimaSecuencia
            serie = serieActa
            anio = anioActa
            secuenciaActual = secuenciaActa
        }

        // Si el acta ya tiene un NroActa (porque vino del servidor), respetamos sus componentes
        // para el re-cálculo o guardado si fuera necesario.
        val nroActaGen = if (nroActa.isNotBlank() && !esNuevaActa) {
             nroActa 
        } else {
             CalculadorActaHelper.generarNroActa(serieActa, puntoCodigoActa, anioActa, secuenciaActa)
        }
        
        nroActa = nroActaGen
        // Mantenemos el puntoEmisionId original si ya existía (importado de otro dispositivo)
        if (puntoEmisionId <= 0) {
            puntoEmisionId = puntoEmisionIdLogueado
        }

        if (codigoValidacion.isBlank()) codigoValidacion = CalculadorActaHelper.generarTokenSeguridad(nroActaGen)

        val firmaInspectorPerfil = prefs.getString("INSPECTOR_FIRMA_BASE64", null)

        val nuevaActa = ActaEntity(
            idLocal = if (idActaLocal > 0) idActaLocal else 0,
            nroActa = nroActaGen,
            tipoActa = idTipoActa,
            idInspector = idInspectorLogueado,
            fecha = fecha,
            hora = hora,
            latitud = latitud,
            longitud = longitud,
            estadoEnvio = estadoActa,
            idHojaRuta = idHojaRuta,
            firmaInspectorBase64 = firmaInspectorPerfil,
            esOperativo = esOperativo,
            ejidoUrbano = ejidoUrbano,
            idProvincia = idProvincia,
            idPartido = idPartido,
            idLocalidad = idLocalidad,
            nombreCalle = calle,
            alturaCalle = altura,
            detallePiso = ubDepto,
            detalleReferencia = ubReferencia,
            idJuzgado = juzgadoAsignado,
            idReparticion = idReparticionSeleccionada ?: idReparticionSesion,
            detalleFalta = ftObservaciones.trim().ifEmpty { null },
            observaciones = observaciones.trim().ifEmpty { null },
            procTipoInmueble = procTipoInmueble.trim().ifEmpty { null },
            serie = serieActa,
            puntoEmisionId = puntoEmisionIdLogueado,
            anio = anioActa,
            secuencia = secuenciaActa,
            codigoValidacion = codigoValidacion,
            firmaInspectorPath = firmaInspectorPath,
            idServer = idServer
        )

        val idLocal = db.actaDao().insertarCabecera(nuevaActa)
        idActaLocal = idLocal

        db.actaDao().eliminarInfractoresPorActa(idLocal)
        db.actaDao().eliminarFaltasPorActa(idLocal)
        db.actaDao().eliminarVehiculoPorActa(idLocal)
        db.actaDao().eliminarAlcoholemiaPorActa(idLocal)
        db.actaDao().eliminarMedidasPreventivasPorActa(idLocal)
        db.actaDao().eliminarBienesRetenidosPorActa(idLocal)
        db.actaDao().eliminarSecuestrosPorActa(idLocal)
        db.actaDao().eliminarTestigosPorActa(idLocal)
        db.actaDao().eliminarProcedimientoPorActa(idLocal)
        db.actaDao().eliminarComercioPorActa(idLocal)
        db.actaDao().eliminarCatastroPorActa(idLocal)

        val listaInf = mutableListOf<ActaInfractorEntity>()
        if (niegaDatos == 0) {
            listaInfractores.forEach { p ->
                listaInf.add(ActaInfractorEntity(
                    actaId = idLocal, nombreCompleto = p.nombre, dni = p.dni, pais = p.pais, provincia = p.provincia, partido = p.partido, localidad = p.localidad, cp = p.cp,
                    idPais = p.idPais ?: 32, idProvincia = p.idProvincia, idPartido = p.idPartido, idLocalidad = p.idLocalidad, idCalle = p.idCalle, calle = p.calle, altura = p.altura,
                    niegaDatos = 0, tieneLicencia = if (p.tieneLicencia) 1 else 0, nroLicencia = p.nroLicencia, vinculoLugar = p.tipoVinculo ?: "Infractor", firmaPath = p.firmaPath
                ))
            }
        } else {
            listaInf.add(ActaInfractorEntity(
                actaId = idLocal, nombreCompleto = "", dni = "", pais = paisInfractor, provincia = provinciaInfractor, partido = partidoInfractor, localidad = localidadInfractor, cp = cpInfractor,
                idPais = idPaisInfractor ?: 32, idProvincia = idProvinciaInfractor, idPartido = idPartidoInfractor, idLocalidad = idLocalidadInfractor, calle = "", altura = "",
                niegaDatos = if (niegaDatos != -1) niegaDatos else 1, vinculoLugar = if (tipoFormulario == TipoFormulario.TRANSITO) "INFRACTOR" else "DESCONOCIDO", motivoNiega = motivoDatos.trim().ifEmpty { null }
            ))
        }
        db.actaDao().insertarInfractores(listaInf)

        db.actaDao().insertarFaltas(listaFaltasSeleccionadas.map { ActaFaltasEntity(actaId = idLocal, codigoFalta = it.codigo, descripcion = it.nombre) })

        when (tipoFormulario) {
            TipoFormulario.TRANSITO -> {
                db.actaDao().insertarVehiculo(ActaVehiculoEntity(actaId = idLocal, dominio = dominio, marca = marca, idMarca = idMarcaSeleccionada, modelo = modelo, idModelo = idModeloSeleccionado, tipoVehiculo = tipoVehiculo, idTipoVehiculo = idTipoVehiculoSeleccionado))
                if (hacerTestAlcoholemia) {
                    db.actaDao().insertarAlcoholemia(
                        ActaAlcoholemiaEntity(
                            actaId = idLocal,
                            resultadoAlcoholemia = ftResultado,
                            marcaAlcoholimetro = alcoMarca ?: "S/M",
                            modeloAlcoholimetro = alcoModelo ?: "S/M",
                            nroSerieAlcoholimetro = alcoSerie ?: "S/N",
                            codAprobacionAlcoholimetro = alcoAprobacion ?: "S/C",
                            alcoholimetroId = alcoholimetroId,
                            seNegoControl = seNegoControl
                        )
                    )
                }
                db.actaDao().insertarMedidasPreventivas(
                    ActaMedidaPreventivaEntity(
                        actaId = idLocal,
                        retencionVehiculo = retencionVehiculo,
                        retencionLicencia = retencionLicencia,
                        idDeposito = idDepositoSeleccionado,
                        nombreDeposito = nombreDepositoSeleccionado,
                        peritoVerificador = if (idPeritoVerificador == null && !peritoNombreManual.isNullOrBlank()) {
                            if (!peritoLegajo.isNullOrBlank()) "Leg: $peritoLegajo - $peritoNombreManual" else peritoNombreManual
                        } else {
                            peritoVerificador
                        },
                        idPeritoVerificador = idPeritoVerificador,
                        observacionesPericia = observacionesPericia,
                        esSecuestroDerivado = modoSecuestroDerivado,
                        firmaPeritoPath = firmaPeritoPath,
                        firmaPeritoBase64 = firmaPeritoBase64
                    )
                )
                db.actaDao().insertarBienesRetenidos(bienesSeleccionadosIds.map { ActaBienRetenidoEntity(actaId = idLocal, tipoBienId = it, observacion = bienesDescripciones[it]) })
                db.actaDao().insertarSecuestro(inventarioDinamico.map { ActaSecuestroEntity(actaId = idLocal, codigoClave = it.key, valor = it.value) })
            }
            TipoFormulario.INSPECCION -> {
                db.actaDao().insertarProcedimiento(
                    ActaProcedimientoEntity(
                        actaId = idLocal,
                        tipoInspeccion = "Inspección Gral",
                        nroReferenciaActa = procRefActa,
                        seProcedeA = procAccion
                    )
                )
                if (comNombreFantasia.isNotBlank() || comRubro.isNotBlank()) {
                    db.actaDao().insertarComercio(ActaComercioEntity(actaId = idLocal, nombreComercio = comNombreFantasia, nroHabilitacionMunicipal = comHabNumero, rubroComercio = comRubro))
                }
                val cat = ActaCatastroEntity(actaId = idLocal, ctCirc = catCirc, ctSecc = catSeccion, ctChaqNro = catChacraNro, ctChaqLet = catChacraLet, ctQuinNro = catQuintaNro, ctQuinLet = catQuintaLet, ctFracNro = catFraccionNro, ctFracLetra = catFraccionLet, ctMzNro = catManzanaNro, ctMzLet = catManzanaLet, ctParcNro = catParcelaNro, ctParcLet = catParcelaLet, ctSubParc = "${catSubparcelaNro} ${catSubparcelaLet}".trim(), ctUf = catUF, partidaMunicipal = catPartidaMunicipal)
                if (!cat.esVacio()) db.actaDao().insertarCatastro(cat)

                // 🚀 AGREGADO: Si es una derivación pero el formulario base es Inspección, 
                // persistimos los datos de secuestro de todas formas.
                if (modoSecuestroDerivado || inventarioDinamico.isNotEmpty()) {
                    db.actaDao().insertarMedidasPreventivas(
                        ActaMedidaPreventivaEntity(
                            actaId = idLocal,
                            retencionVehiculo = retencionVehiculo,
                            esSecuestroDerivado = true,
                            idDeposito = idDepositoSeleccionado
                        )
                    )
                    db.actaDao().insertarSecuestro(inventarioDinamico.map { ActaSecuestroEntity(actaId = idLocal, codigoClave = it.key, valor = it.value) })
                }
            }
        }

        val listaTest = mutableListOf<ActaTestigoEntity>()
        if (Testigo1Dni.isNotBlank() || Testigo1Nombre.isNotBlank()) {
            listaTest.add(ActaTestigoEntity(
                actaId = idLocal, 
                dniOriginal = Testigo1Dni, 
                nombreOriginal = Testigo1Nombre, 
                paisOriginal = Testigo1Pais, 
                provinciaOriginal = Testigo1Provincia, 
                partidoOriginal = Testigo1Partido,
                domicilioOriginal = "${Testigo1Calle} ${Testigo1CalleNro}".trim(), 
                localidadOriginal = Testigo1Localidad, 
                idPaisOriginal = Testigo1IdPais ?: 32, 
                idProvinciaOriginal = Testigo1IdProvincia, 
                idPartidoOriginal = Testigo1IdPartido,
                idLocalidadOriginal = Testigo1IdLocalidad, 
                idCalleOriginal = Testigo1IdCalle, 
                calleOriginal = Testigo1Calle, 
                alturaCalle = Testigo1CalleNro, 
                cpOriginal = Testigo1Cp, 
                firmaPath = Testigo1FirmaPath
            ))
        }
        if (Testigo2Dni.isNotBlank() || Testigo2Nombre.isNotBlank()) {
            listaTest.add(ActaTestigoEntity(
                actaId = idLocal, 
                dniOriginal = Testigo2Dni, 
                nombreOriginal = Testigo2Nombre, 
                paisOriginal = Testigo2Pais, 
                provinciaOriginal = Testigo2Provincia, 
                partidoOriginal = Testigo2Partido,
                domicilioOriginal = "${Testigo2Calle} ${Testigo2CalleNro}".trim(), 
                localidadOriginal = Testigo2Localidad, 
                idPaisOriginal = Testigo2IdPais ?: 32, 
                idProvinciaOriginal = Testigo2IdProvincia, 
                idPartidoOriginal = Testigo2IdPartido,
                idLocalidadOriginal = Testigo2IdLocalidad, 
                idCalleOriginal = Testigo2IdCalle, 
                calleOriginal = Testigo2Calle, 
                alturaCalle = Testigo2CalleNro, 
                cpOriginal = Testigo2Cp, 
                firmaPath = Testigo2FirmaPath
            ))
        }
        if (listaTest.isNotEmpty()) db.actaDao().insertarTestigos(listaTest)

        // 🚀 Lógica de Preservación de Media (Fotos)
        db.actaDao().eliminarMediaPorActaId(idLocal)
        _listaFotos.value?.let { fotos ->
            db.actaDao().insertarMedia(fotos.mapIndexed { i, item ->
                var r = item.rutaLocal
                // Solo guardamos el bitmap a disco si NO tenemos una ruta local válida
                // Y si el bitmap no es el placeholder de 1x1 (fotos bajando)
                if (r.isNullOrEmpty() || !File(r).exists()) {
                    if (item.bitmap.width > 1 && item.bitmap.height > 1) {
                        r = guardarBitmapEnAlmacenamiento(item.bitmap, "acta_${idLocal}_foto_${i + 1}.jpg")
                    } else {
                        // Es un placeholder, mantenemos ruta local nula para que el descargador intente de nuevo
                        r = null
                    }
                }

                ActaMediaEntity(
                    actaId = idLocal, 
                    tipoMedia = "FOTO_${i + 1}", 
                    rutaArchivo = r ?: "",
                    urlRemota = item.urlRemota // 👈 Preservamos el vínculo con el servidor
                )
            })
        }

        if (estadoActa != "BORRADOR_AUTO") {
            val inputData = workDataOf("ACTA_ID_LOCAL" to idLocal)
            val req = OneTimeWorkRequestBuilder<SincronizacionWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(inputData)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(getApplication()).enqueueUniqueWork("sincro_acta_$idLocal", ExistingWorkPolicy.KEEP, req)
        }
        idLocal
    }

    private fun guardarBitmapEnAlmacenamiento(bitmap: Bitmap, nombre: String): String {
        val folder = File(getApplication<Application>().filesDir, "fotos_actas").apply { if (!exists()) mkdirs() }
        val file = File(folder, if (nombre.endsWith(".jpg")) nombre else "$nombre.jpg")
        try { FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) } } catch (e: Exception) { }
        return file.absolutePath
    }

    private suspend fun obtenerYSumaSecuencia(dao: PuntoSecuenciaDao, androidId: String, puntoCodigo: Int): PuntoSecuenciaEntity {
        val anioAct = Calendar.getInstance().get(Calendar.YEAR)
        var st = dao.obtenerSecuenciaActual(androidId, anioAct) ?: PuntoSecuenciaEntity(androidId, "E", puntoCodigo, anioAct, 0)
        if (st.anio != anioAct) st = st.copy(anio = anioAct, ultimaSecuencia = 0)
        val next = st.ultimaSecuencia + 1
        dao.insertarOActualizar(st.copy(ultimaSecuencia = next))
        return st.copy(ultimaSecuencia = next)
    }

    object CalculadorActaHelper {
        fun calcularDigitoVerificador(punto: Int, anio: Int, sec: Int): String {
            val c = "${punto.toString().padStart(4, '0')}${anio.toString().padStart(4, '0')}${sec.toString().padStart(8, '0')}"
            var f = 2
            var s = 0
            for (i in c.length - 1 downTo 0) {
                s += c[i].digitToInt() * f
                f = if (f >= 7) 2 else f + 1
            }
            val dv = 11 - (s % 11)
            return if (dv >= 10) "0" else dv.toString()
        }

        fun generarNroActa(serie: String, punto: Int, anio: Int, sec: Int) =
            "${serie.uppercase()}-${punto.toString().padStart(4, '0')}-${anio.toString().padStart(4, '0')}-${sec.toString().padStart(8, '0')}-${calcularDigitoVerificador(punto, anio, sec)}"

        fun generarTokenSeguridad(nro: String): String {
            val digest = java.security.MessageDigest.getInstance("SHA-1").digest((nro + System.currentTimeMillis()).toByteArray())
            return digest.joinToString("") { "%02x".format(it) }.take(8).uppercase()
        }
    }

    fun setListaFotos(fotos: List<Bitmap>) {
        _listaFotos.value = fotos.map { FotoItem(it) }
    }

    fun setListaFotosCompletas(items: List<FotoItem>) {
        _listaFotos.value = items
    }

    suspend fun sincronizarActaRemota(idServer: Long): Boolean {
        // Como 'obtenerActasPendientes' ya descargó y guardó todo en la DB local
        // solo verificamos que el acta exista localmente.
        return withContext(Dispatchers.IO) {
            val acta = db.actaDao().buscarIdLocalPorServer(idServer)
            acta != null
        }
    }

    suspend fun obtenerBorradoresRemotos(): List<ActaBorradorDto> {
        return withContext(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
                val idInspector = prefs.getInt("INSPECTOR_ID", -1)
                val idReparticion = prefs.getInt("REPARTICION_ID", -1)
                
                if (idInspector == -1 || idReparticion == -1) return@withContext emptyList<ActaBorradorDto>()

                val response = RetrofitClient.apiService.obtenerActasPendientes(
                    idInspector = idInspector,
                    idReparticion = idReparticion,
                    tipoFormulario = tipoFormulario.name
                )

                if (response.isSuccessful) {
                    val lista = response.body() ?: emptyList()
                    procesarYGuardarBorradores(lista) // 🚀 Actualiza la DB local
                    lista
                } else {
                    emptyList()
                }
            } catch (e: Exception) {
                Log.e("ActaViewModel", "Error al obtener borradores: ${e.message}")
                emptyList()
            }
        }
    }

    fun eliminarFoto(index: Int) {
        val currentList = _listaFotos.value ?: return
        if (index in currentList.indices) {
            val newList = currentList.toMutableList()
            newList.removeAt(index)
            _listaFotos.value = newList
        }
    }

    fun agregarFotoDesdeUri(context: Context, uri: android.net.Uri) {
        try {
            val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            if (bitmap != null) {
                val currentList = _listaFotos.value ?: emptyList()
                val newList = currentList.toMutableList()
                newList.add(FotoItem(bitmap))
                _listaFotos.value = newList
            }
        } catch (e: Exception) { }
    }

    fun descargarArchivosSiFaltan(actaId: Long) {
        android.util.Log.d("ActaViewModel", "Iniciando descarga de archivos para acta local: $actaId")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val acta = db.actaDao().obtenerActaCompleta(actaId) ?: run {
                    android.util.Log.e("ActaViewModel", "No se encontró el acta $actaId en la DB local")
                    return@launch
                }
                
                // 1. Descarga de Fotos/Media de la Inspección
                android.util.Log.d("ActaViewModel", "Fotos a procesar: ${acta.media.size}")
                acta.media.forEach { m ->
                    if (!m.urlRemota.isNullOrBlank() && (m.rutaArchivo.isNullOrBlank() || !File(m.rutaArchivo).exists())) {
                        android.util.Log.d("ActaViewModel", "Descargando foto: ${m.urlRemota}")
                        FileDownloader.descargarYGuardar(getApplication(), m.urlRemota, "actas")?.let { rutaLocal ->
                            android.util.Log.d("ActaViewModel", "Foto descargada en: $rutaLocal")
                            db.actaDao().actualizarRutaLocalMedia(m.id, rutaLocal)
                            
                            if (actaId == idActaLocal) {
                                BitmapFactory.decodeFile(rutaLocal)?.let { b ->
                                    withContext(Dispatchers.Main) {
                                        val list = _listaFotos.value?.toMutableList() ?: mutableListOf()
                                        val existingIndex = list.indexOfFirst { it.urlRemota == m.urlRemota }
                                        if (existingIndex != -1) {
                                            android.util.Log.d("ActaViewModel", "Actualizando bitmap en LiveData para ${m.urlRemota}")
                                            list[existingIndex] = list[existingIndex].copy(rutaLocal = rutaLocal, bitmap = b)
                                        } else {
                                            list.add(FotoItem(b, rutaLocal, m.urlRemota))
                                        }
                                        _listaFotos.value = list
                                    }
                                }
                            }
                        }
                    } else {
                        android.util.Log.d("ActaViewModel", "Foto omitida (ya existe o sin URL): ${m.rutaArchivo}")
                    }
                }

                // 🚀 NUEVO: Descarga de Firma de Inspector
                if (!acta.cabecera.firmaInspectorUrlRemota.isNullOrBlank() && (acta.cabecera.firmaInspectorPath == null || !File(acta.cabecera.firmaInspectorPath!!).exists())) {
                    FileDownloader.descargarYGuardar(getApplication(), acta.cabecera.firmaInspectorUrlRemota, "firmas")?.let { rutaInspector ->
                        db.actaDao().actualizarRutaFirmaInspector(actaId, rutaInspector)
                        if (actaId == idActaLocal) withContext(Dispatchers.Main) {
                            firmaInspectorPath = rutaInspector
                            refreshFirmas.value = true
                        }
                    }
                }

                // 2. Descarga de Firmas de Infractores/Vinculados
                val sortedInfs = acta.infractores.sortedBy { it.id }
                sortedInfs.forEachIndexed { index, inf ->
                    if (!inf.firmaUrlRemota.isNullOrBlank() && (inf.firmaPath == null || !File(inf.firmaPath!!).exists())) {
                        FileDownloader.descargarYGuardar(getApplication(), inf.firmaUrlRemota, "firmas")?.let { rutaFirma ->
                            db.actaDao().actualizarRutaFirmaInfractor(inf.id, rutaFirma)
                            
                            if (actaId == idActaLocal) withContext(Dispatchers.Main) {
                                // 🚀 EMPAREJAMIENTO POR ÍNDICE (Según el orden del servidor y listaInfractores)
                                val vinculadosVM = listaInfractores
                                if (index < vinculadosVM.size) {
                                    val target = vinculadosVM[index]
                                    val dniT = target.dni.replace(".", "").replace("-", "").trim()
                                    val nomT = target.nombre.trim().lowercase()

                                    // A. Actualizar firma principal si coincide con el target en esa posición
                                    val dniVM = dniInfractor.replace(".", "").replace("-", "").trim()
                                    val nomVM = ApellidoNombreInfractor.trim().lowercase()
                                    if ((dniT.isNotEmpty() && dniT == dniVM) || (nomT.isNotEmpty() && nomT == nomVM)) {
                                        firmaInfractorPath = rutaFirma
                                    }

                                    // B. Actualizar en el mapa de vinculados
                                    for (entry in datosPersonasVinculadas) {
                                        val p = entry.value
                                        val dniP = p.dni.replace(".", "").replace("-", "").trim()
                                        val nomP = p.nombre.trim().lowercase()
                                        if ((dniT.isNotEmpty() && dniT == dniP) || (nomT.isNotEmpty() && nomT == nomP)) {
                                            p.firmaPath = rutaFirma
                                        }
                                    }
                                    
                                    // C. Fallback por rol si el DNI/Nombre falló
                                    val rol = inf.vinculoLugar ?: ""
                                    if (rol.isNotEmpty()) {
                                        datosPersonasVinculadas[rol]?.firmaPath = rutaFirma
                                        
                                        // 🚀 REFUERZO: En inspección, si es el primer vínculo y no hay firma principal, asignarla
                                        if (firmaInfractorPath == null) {
                                            firmaInfractorPath = rutaFirma
                                        }
                                    }

                                    refreshFirmas.value = true
                                }
                            }
                        }
                    }
                }

                // 3. Descarga de Firmas de Testigos
                acta.testigos.forEach { t ->
                    if (!t.firmaUrlRemota.isNullOrBlank() && (t.firmaPath == null || !File(t.firmaPath!!).exists())) {
                        FileDownloader.descargarYGuardar(getApplication(), t.firmaUrlRemota, "firmas")?.let { rutaTestigo ->
                            db.actaDao().actualizarRutaFirmaTestigo(t.id, rutaTestigo)
                            
                            if (actaId == idActaLocal) withContext(Dispatchers.Main) {
                                val dniLimpioT = t.dniOriginal.replace(".", "").replace("-", "").trim()
                                val dniLimpioT1 = Testigo1Dni.replace(".", "").replace("-", "").trim()
                                val dniLimpioT2 = Testigo2Dni.replace(".", "").replace("-", "").trim()

                                val nomLimpioT = t.nombreOriginal.trim().lowercase()
                                val nomLimpioT1 = Testigo1Nombre.trim().lowercase()
                                val nomLimpioT2 = Testigo2Nombre.trim().lowercase()

                                val matchT1 = (dniLimpioT.isNotEmpty() && dniLimpioT == dniLimpioT1) || 
                                              (dniLimpioT.isEmpty() && nomLimpioT.isNotEmpty() && nomLimpioT == nomLimpioT1)
                                
                                val matchT2 = (dniLimpioT.isNotEmpty() && dniLimpioT == dniLimpioT2) || 
                                              (dniLimpioT.isEmpty() && nomLimpioT.isNotEmpty() && nomLimpioT == nomLimpioT2)

                                if (matchT1) {
                                    Testigo1FirmaPath = rutaTestigo
                                    refreshFirmas.value = true
                                }
                                if (matchT2) {
                                    Testigo2FirmaPath = rutaTestigo
                                    refreshFirmas.value = true
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                // Error silencioso: si falla la red, el inspector sigue con el acta
                android.util.Log.e("ActaViewModel", "Error en descarga de archivos: ${e.message}")
            }
        }
    }

    fun obtenerAlcoholimetros(context: Context, callback: (List<AlcoholimetrosEntity>) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val lista = db.catalogoDao().obtenerAlcoholimetros()
            withContext(Dispatchers.Main) { callback(lista) }
        }
    }

    fun obtenerInspectoresPorReparticion(context: Context, callback: (List<InspectorEntity>) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            // 1. Buscamos qué repartición tiene asignada este acta
            val idSesion = context.getSharedPreferences("SesionInspector", Context.MODE_PRIVATE).getInt("REPARTICION_ID", -1)
            val reparticionIdParaFiltrar = idReparticionSeleccionada ?: idSesion

            // 2. Filtramos en la base local
            val lista = if (reparticionIdParaFiltrar != -1) {
                db.catalogoDao().obtenerInspectoresPorReparticion(reparticionIdParaFiltrar)
            } else {
                emptyList()
            }
            withContext(Dispatchers.Main) { callback(lista) }
        }
    }

    suspend fun liberarBloqueo(): Boolean {
        val idServ = idServer ?: return true
        val prefs = getApplication<Application>().getSharedPreferences("SesionInspector", Context.MODE_PRIVATE)
        val idInspector = prefs.getInt("INSPECTOR_ID", -1)
        if (idInspector == -1) return false

        return withContext(Dispatchers.IO) {
            try {
                val response = RetrofitClient.apiService.desbloquearActa(idServ, idInspector)
                response.isSuccessful && response.body()?.success == true
            } catch (e: Exception) {
                Log.e("ActaViewModel", "Error al liberar bloqueo: ${e.message}")
                false
            }
        }
    }

    fun cargarPartidos(idProv: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val entities = catalogoDao.obtenerPartidosPorProvincia(idProv)
            _todosLosPartidos.postValue(entities)
            _partidosStrings.postValue(entities.map { it.nombre.uppercase() })
        }
    }

    fun cargarLocalidades(idPart: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val entities = catalogoDao.obtenerLocalidadesPorPartido(idPart)
            _todasLasLocalidades.postValue(entities)
            _localidadesStrings.postValue(entities.map { it.nombre.uppercase() })
        }
    }

    fun resetearActa() {
        idActaLocal = 0L
        idServer = null
        secuenciaActual = 0
        serie = "E"
        anio = Calendar.getInstance().get(Calendar.YEAR)
        nroActa = ""
        idSistema = ""
        codigoValidacion = ""
        fecha = ""
        hora = ""
        modoSecuestroDerivado = false
        firmaInfractorPath = null
        firmaInspectorPath = null
        firmaInspectorBase64 = null
        firmaPeritoPath = null
        firmaPeritoBase64 = null
        firmaPeritoUrlRemota = null
        infractorSeNiegaAFirmar = false
        procTipoInmueble = ""
        idProvincia = 2
        provincia = "BUENOS AIRES"
        idPartido = 1
        partido = "CHIVILCOY"
        idLocalidad = 1
        localidad = "CHIVILCOY"
        if (!esOperativo) {
            calle = ""
            altura = null
            ubTieneDetalleAdicional = false
            ubDepto = ""
            ubReferencia = ""
            latitud = 0.0
            longitud = 0.0
        }
        listaFaltasSeleccionadas.clear()
        ftRetencion = false
        ftObservaciones = ""
        procAccion = ""
        procCheckComercio = false
        procCheckInmueble = false
        procCheckVehiculo = false
        comNombreFantasia = ""
        comHabNumero = ""
        comRubro = ""
        catCirc = ""
        catSeccion = ""
        catChacraNro = ""
        catChacraLet = ""
        catQuintaNro = ""
        catQuintaLet = ""
        catFraccionNro = ""
        catFraccionLet = ""
        catManzanaNro = ""
        catManzanaLet = ""
        catParcelaNro = ""
        catParcelaLet = ""
        catSubparcelaNro = ""
        catSubparcelaLet = ""
        catUF = ""
        catPartidaMunicipal = ""
        procRefActa = ""
        niegaDatos = -1
        motivoDatos = ""
        ApellidoNombreInfractor = ""
        dniInfractor = ""
        tieneLicencia = false
        nroLicencia = ""
        provinciaInfractor = "BUENOS AIRES"
        partidoInfractor = "CHIVILCOY"
        localidadInfractor = "CHIVILCOY"
        cpInfractor = "6620"
        idProvinciaInfractor = null
        idPartidoInfractor = null
        idLocalidadInfractor = null
        idPaisInfractor = null
        paisInfractor = "ARGENTINA"
        idCalleInfractor = null
        calleInfractor = ""
        alturaInfractor = ""
        vinculoLugar = ""
        datosPersonasVinculadas.clear()
        tipoVehiculo = ""
        idTipoVehiculoSeleccionado = null
        dominio = ""
        marca = ""
        modelo = ""
        esPropietario = true
        procedimientoVeh = ""
        procedimiento = ""
        hacerTestAlcoholemia = false
        alcoMarca = ""
        alcoModelo = ""
        alcoSerie = ""
        alcoAprobacion = ""
        ftResultado = 0.0
        seNegoControl = false
        retencionVehiculo = false
        retencionLicencia = false
        retencionAnimal = false
        idDepositoSeleccionado = null
        nombreDepositoSeleccionado = null
        peritoVerificador = null
        peritoLegajo = null
        peritoNombreManual = null
        idPeritoVerificador = null
        observacionesPericia = null
        inventarioDinamico.clear()
        inventarioSecuestro.clear()
        incluyoInterior = false
        Testigo1Dni = ""
        Testigo1Nombre = ""
        Testigo1Calle = ""
        Testigo1CalleNro = ""
        Testigo1Localidad = ""
        Testigo1Cp = ""
        Testigo1IdProvincia = null
        Testigo1IdLocalidad = null
        Testigo1IdPais = 32
        Testigo1Pais = "ARGENTINA"
        Testigo1IdCalle = null
        Testigo1FirmaPath = null
        Testigo1FirmaUrlRemota = null
        Testigo2Dni = ""
        Testigo2Nombre = ""
        Testigo2Calle = ""
        Testigo2CalleNro = ""
        Testigo2Localidad = ""
        Testigo2Cp = ""
        Testigo2IdProvincia = null
        Testigo2IdLocalidad = null
        Testigo2IdPais = 32
        Testigo2Pais = "ARGENTINA"
        Testigo2IdCalle = null
        Testigo2FirmaPath = null
        Testigo2FirmaUrlRemota = null
        seNiegaAFirmar = false
        observaciones = ""
        _listaFotos.value = emptyList()
    }
}