package com.chivilcoyactas.net

import com.chivilcoyactas.db.ActaCompletaDb
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

// Función auxiliar para recuperar el Map<Int, String>
private fun deserializarInventario(jsonString: String?): Map<String, String> {
    if (jsonString.isNullOrEmpty()) return emptyMap()
    return try {
        val type = object : TypeToken<Map<String, String>>() {}.type
        Gson().fromJson(jsonString, type) ?: emptyMap()
    } catch (e: Exception) {
        emptyMap()
    }
}

object ActaMapeador {

    fun transformarAEnviarDto(dbData: ActaCompletaDb): ActaEnviarDto {
        val acta = dbData.cabecera

        val esDerivada = dbData.medidasPreventivas?.esSecuestroDerivado == true
        val tieneSecuestro = dbData.secuestro.isNotEmpty()

        // 🚀 CRITERIO UNIFICADO: Si tiene cualquier dato de tránsito, el formulario es TRANSITO
        val esTransito = dbData.vehiculo != null || dbData.alcoholemia != null || 
                         dbData.bienesRetenidos.isNotEmpty() || esDerivada || tieneSecuestro

        val tipoFormularioCalculado = if (esTransito) "TRANSITO" else "INSPECCION"

        // 1. Mapeamos la Cabecera
        val cabeceraDto = CabeceraDto(
            idLocal = acta.idLocal,
            idServer = acta.idServer,
            id = acta.idServer, // 🚀 ALIAS para que Laravel lo reconozca como 'id'
            nroActa = acta.nroActa,
            tipoActa = acta.tipoActa,
            tipoFormulario = tipoFormularioCalculado, //
            idInspector = acta.idInspector,
            fecha = acta.fecha,
            hora = acta.hora,
            latitud = acta.latitud,
            longitud = acta.longitud,
            idHojaRuta = acta.idHojaRuta,
            // 🚀 Si hay firma física nueva, la convertimos. Si no, usamos la que ya tenía (del perfil)
            firmaInspectorBase64 = dbData.cabecera.firmaInspectorPath?.let { convertirArchivoABase64(it) } 
                                   ?: dbData.cabecera.firmaInspectorBase64,
            esOperativo = acta.esOperativo,

            ejidoUrbano = acta.ejidoUrbano,
            idProvincia = acta.idProvincia ?: 1,
            idPartido = acta.idPartido ?: 1,
            partidoId = acta.idPartido ?: 1, // 🚀 Mapeado duplicado para asegurar recepción en backend
            idLocalidad = acta.idLocalidad,
            idCalle = acta.idCalle, // 🚀 NUEVO: ID de Catálogo
            nombreCalle = acta.nombreCalle,
            alturaCalle = acta.alturaCalle,
            detallePiso = acta.detallePiso,
            detalleReferencia = acta.detalleReferencia,
            idJuzgado = acta.idJuzgado,
            idReparticion = acta.idReparticion,
            detalleFalta = acta.detalleFalta,
            observaciones = acta.observaciones, // 🚀 Mapeado
            tipoInmueble = acta.procTipoInmueble, // 🚀 Mapeado (Categorías unidas por coma)
            estadoEnvio = acta.estadoEnvio,      // 🚀 AGREGADO
            serie = acta.serie,
            puntoEmisionId = acta.puntoEmisionId,
            anio = acta.anio,
            secuencia = acta.secuencia,
            codigoValidacion = acta.codigoValidacion
        )

        // 2. Mapeamos los Infractores / Personas Vinculadas
        val todosLosInfractores = dbData.infractores.map {
            InfractorDto(
                nombreCompleto = it.nombreCompleto,
                dni = it.dni,
                pais = it.idPais?.toString() ?: it.pais ?: "ARGENTINA", // 🚀 AGREGADO
                provincia = it.idProvincia?.toString() ?: it.provincia,
                partido = it.idPartido?.toString() ?: it.partido, // 🚀 AGREGADO
                localidad = it.idLocalidad?.toString() ?: it.localidad,
                partidoSnap = it.partido, // 🚀 Mapeado
                idPartido = it.idPartido ?: (if (it.partido?.uppercase() == "CHIVILCOY") 1 else null), // 🚀 Fallback de seguridad
                cp = it.cp,
                calle = it.idCalle?.toString() ?: it.calle,
                altura = it.altura,
                niegaDatos = it.niegaDatos,
                vinculoLugar = it.vinculoLugar,
                nroLicencia = it.nroLicencia, // 🚀 AGREGADO
                firmaBase64 = it.firmaPath?.let { path -> convertirArchivoABase64(path) },
                motivoNiega = it.motivoNiega
            )
        }

        // El primer infractor (o el único en Tránsito) se envía en el campo 'infractor' para compatibilidad
        val infractorPrincipal = todosLosInfractores.firstOrNull()

        // 3. Mapeamos las Faltas
        val faltasDto = dbData.faltas.map {
            FaltaDto(codigoArticulo = it.codigoFalta, descripcion = it.descripcion)
        }

        // 4. Mapeamos los Testigos (Agregado: provinciaOriginal y alturaCalle)
        val testigosDto = dbData.testigos.map {
            TestigoDto(
                dniOriginal = it.dniOriginal,
                nombreOriginal = it.nombreOriginal,
                paisOriginal = it.idPaisOriginal?.toString() ?: it.paisOriginal ?: "ARGENTINA", // 🚀 AGREGADO
                domicilioOriginal = it.idCalleOriginal?.toString() ?: it.domicilioOriginal,
                snapPartido = it.partidoOriginal, // 🚀 Mapeado
                idPartidoOriginal = it.idPartidoOriginal ?: (if (it.partidoOriginal?.uppercase() == "CHIVILCOY") 1 else null),
                provinciaOriginal = it.idProvinciaOriginal?.toString() ?: it.provinciaOriginal, // 🚀 AGREGADO
                partidoOriginal = it.idPartidoOriginal?.toString() ?: it.partidoOriginal ?: "CHIVILCOY", // 🚀 AGREGADO
                localidadOriginal = it.idLocalidadOriginal?.toString() ?: it.localidadOriginal,
                calleOriginal = it.calleOriginal,
                alturaCalle = it.alturaCalle, // 🚀 NUEVO
                cpOriginal = it.cpOriginal,
                firmaBase64 = it.firmaPath?.let { path -> convertirArchivoABase64(path) }
            )
        }

        // 5. Rama Condicional: TRANSITO
        val datosTransitoDto = if (esTransito) {

            val vehiculoDto = dbData.vehiculo?.let {
                VehiculoDto(
                    dominioPatente = it.dominio,
                    // 🚀 Enviamos el ID como string si existe, para que Laravel lo resuelva con is_numeric
                    marca = it.idMarca?.toString() ?: it.marca,
                    modelo = it.idModelo?.toString() ?: it.modelo,
                    tipoVehiculo = it.idTipoVehiculo?.toString() ?: it.tipoVehiculo
                )
            }

            val alcoholemiaDto = dbData.alcoholemia?.let {
                AlcoholemiaDto(
                    resultadoAlcoholemia = it.resultadoAlcoholemia,
                    marcaAlcoholimetro = it.marcaAlcoholimetro,
                    modeloAlcoholimetro = it.modeloAlcoholimetro,
                    nroSerieAlcoholimetro = it.nroSerieAlcoholimetro,
                    codAprobacionAlcoholimetro = it.codAprobacionAlcoholimetro,
                    alcoholimetroId = it.alcoholimetroId,
                    seNegoControl = it.seNegoControl
                )
            }

            // 1. Mapeamos la lista de Room al DTO desglosando los valores del inventario dinámico
            val itemsChecklist = dbData.secuestro.map { item ->
                val valorRaw = item.valor
                if (valorRaw.contains("|")) {
                    val partes = valorRaw.split("|")
                    SecuestroChecklistDto(
                        codigoClave = item.codigoClave,
                        valorBooleano = partes.getOrNull(0) == "S",
                        valorTexto = partes.getOrNull(2)
                    )
                } else {
                    // Fallback para tipos de datos simples (S/N o Números)
                    val esBooleano = valorRaw == "S" || valorRaw == "N"
                    SecuestroChecklistDto(
                        codigoClave = item.codigoClave,
                        valorBooleano = if (esBooleano) valorRaw == "S" else null,
                        valorTexto = if (!esBooleano) valorRaw else null
                    )
                }
            }

            // 2. Mapeamos la lista de bienes retenidos a sus IDs correspondientes
            val listaBienesDto = dbData.bienesRetenidos.map { bien ->
                BienRetenidoDto(
                    tipoBienId = bien.tipoBienId,
                    observacion = bien.observacion
                )
            }.toMutableList()

            // 🚀 INYECCIÓN AUTOMÁTICA: Si hay retención de vehículo y no está en la lista, 
            // lo agregamos con ID 1 para que Laravel active la lógica de secuestro vehicular.
            if (dbData.medidasPreventivas?.retencionVehiculo == true && listaBienesDto.none { it.tipoBienId == 1 }) {
                listaBienesDto.add(BienRetenidoDto(tipoBienId = 1, observacion = "Vehículo retenido por acta"))
            }
            
            
            // 3. Si hay ítems, retención de vehículo o es derivado, creamos el DTO de secuestro
            val secuestroDto = if (itemsChecklist.isNotEmpty() || dbData.medidasPreventivas?.retencionVehiculo == true || esDerivada) {
                SecuestroDto(
                    esSecuestroDerivado = esDerivada || (itemsChecklist.isNotEmpty() && dbData.vehiculo == null),
                    items = itemsChecklist
                )
            } else null

            DatosTransitoDto(
                vehiculo = vehiculoDto,
                retencionLicencia = dbData.medidasPreventivas?.retencionLicencia ?: false,
                retencionVehiculo = dbData.medidasPreventivas?.retencionVehiculo ?: false,
                idDeposito = dbData.medidasPreventivas?.idDeposito,
                peritoVerificador = dbData.medidasPreventivas?.idPeritoVerificador?.toString() ?: dbData.medidasPreventivas?.peritoVerificador,
                observacionesPericia = dbData.medidasPreventivas?.observacionesPericia,
                firmaPerito = dbData.medidasPreventivas?.firmaPeritoPath?.let { convertirArchivoABase64(it) } 
                              ?: dbData.medidasPreventivas?.firmaPeritoBase64,
                alcoholemia = alcoholemiaDto,
                secuestro = secuestroDto,
                bienesRetenidos = listaBienesDto
            )

            //secuestroInventario = dbData.secuestro?.inventarioSerializado,
        } else null

        // 6. Rama Condicional: INSPECCION
        val datosInspeccionDto = if (!esTransito) {
            dbData.procedimiento?.let { proc ->

                // 🔹 Si com.esVacio() es true, devuelve null y NO genera ComercioDto
                val comercioDto = dbData.comercio?.takeIf { !it.esVacio() }?.let { com ->
                    ComercioDto(
                        nombreComercio = com.nombreComercio,
                        nroHabilitacion = com.nroHabilitacionMunicipal,
                        rubro = com.rubroComercio
                    )
                }

                // 🔹 Si cat.esVacio() es true, devuelve null y NO genera CatastroDto
                val catastroDto = dbData.catastro?.takeIf { !it.esVacio() }?.let { cat ->
                    CatastroDto(
                        circ = cat.ctCirc, secc = cat.ctSecc, chNro = cat.ctChaqNro, chLet = cat.ctChaqLet,
                        quinNro = cat.ctQuinNro, quinLet = cat.ctQuinLet, fracNro = cat.ctFracNro, fracLetra = cat.ctFracLetra,
                        mzNro = cat.ctMzNro, mzLet = cat.ctMzLet, parcNro = cat.ctParcNro, parcLet = cat.ctParcLet,
                        subParc = cat.ctSubParc, uf = cat.ctUf,
                        partidaMunicipal = cat.partidaMunicipal
                    )
                }

                DatosInspeccionDto(
                    tipoInspeccion = proc.tipoInspeccion,
                    nroReferenciaActa = proc.nroReferenciaActa?.takeIf { it.isNotBlank() },
                    seProcedeA = proc.seProcedeA,
                    comercio = comercioDto,
                    catastro = catastroDto
                )
            }
        } else null

        // 7. 📸 Mapeamos las Fotos leyendo el archivo físico y pasándolo a Base64
        val fotosDto = dbData.media.map { mediaEntity ->
            val stringBase64 = convertirArchivoABase64(mediaEntity.rutaArchivo)
            FotoDto(
                tipoMedia = mediaEntity.tipoMedia,
                fotoBase64 = stringBase64
            )
        }


        return ActaEnviarDto(
            cabecera = cabeceraDto,
            infractor = infractorPrincipal,
            personasVinculadas = todosLosInfractores,
            faltas = faltasDto,
            testigos = testigosDto,
            datosTransito = datosTransitoDto,
            datosInspeccion = datosInspeccionDto,
            fotos = fotosDto
        )
    }

    private fun convertirArchivoABase64(rutaArchivo: String): String {
        return try {
            val archivo = java.io.File(rutaArchivo)
            if (archivo.exists()) {
                val bytes = archivo.readBytes()
                android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            } else {
                ""
            }
        } catch (e: Exception) {
            android.util.Log.e("MAPEADOR_MEDIA", "Error al convertir foto a Base64: ${e.message}")
            ""
        }
    }
}