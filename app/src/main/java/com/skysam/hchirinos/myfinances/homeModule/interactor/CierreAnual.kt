package com.skysam.hchirinos.myfinances.homeModule.interactor

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Source
import com.skysam.hchirinos.myfinances.common.model.firebase.FirebaseFirestore
import com.skysam.hchirinos.myfinances.common.utils.Constants
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.Calendar
import java.util.Date

/**
 * Copia los registros de diciembre a los doce meses del año siguiente.
 * Volver a ejecutarlo sobrescribe los registros de destino; es el comportamiento esperado.
 */
internal object CierreAnual {
    private const val TAG = "CierreAnual"
    private const val DICIEMBRE = 11
    private const val MAX_ESCRITURAS_POR_LOTE = 400
    private const val TIEMPO_MAXIMO_MS = 60_000L

    data class Resultado(val completado: Boolean, val mensaje: String)

    private class Coleccion(
        val origen: CollectionReference,
        val destinos: List<CollectionReference>,
        val recurrente: Boolean,
        val camposExtra: Map<String, Any?>
    )

    suspend fun ejecutar(year: Int): Resultado {
        val yearDestino = year + 1
        val escrituras = mutableListOf<Pair<DocumentReference, Map<String, Any?>>>()
        var omitidos = 0

        try {
            // Las referencias se resuelven antes de suspender para no cambiar de perfil a mitad del cierre
            val colecciones = getColecciones(year)
            val lecturas = withTimeout(TIEMPO_MAXIMO_MS) {
                colecciones.first().origen.firestore.waitForPendingWrites().await()
                colecciones.map { it to it.origen.get(Source.SERVER).await().documents }
            }

            for ((coleccion, documentos) in lecturas) {
                val plan = planificar(
                    documentos.mapNotNull { documento -> documento.data?.let { documento.id to it } },
                    coleccion.recurrente, coleccion.camposExtra, yearDestino
                )
                omitidos += plan.omitidos
                plan.registros.forEach { (id, datos) ->
                    coleccion.destinos.forEach { escrituras.add(it.document(id) to datos) }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error al leer los datos de origen", e)
            return Resultado(false, "No se pudo leer la información de diciembre desde el servidor. No se copió ningún dato. Revise su conexión e intente nuevamente")
        }

        return escribirPorLotes(escrituras, omitidos, yearDestino) { lote ->
            val batch = lote.first().first.firestore.batch()
            lote.forEach { (referencia, datos) -> batch.set(referencia, datos) }
            withTimeout(TIEMPO_MAXIMO_MS) { batch.commit().await() }
        }
    }

    suspend fun <T> escribirPorLotes(
        escrituras: List<T>,
        omitidos: Int,
        yearDestino: Int,
        confirmar: suspend (List<T>) -> Unit
    ): Resultado {
        val lotes = escrituras.chunked(MAX_ESCRITURAS_POR_LOTE)
        lotes.forEachIndexed { confirmados, lote ->
            try {
                confirmar(lote)
            } catch (e: Exception) {
                Log.e(TAG, "Error en el lote ${confirmados + 1} de ${lotes.size}", e)
                val detalle = when {
                    confirmados > 0 -> "El cierre quedó incompleto ($confirmados de ${lotes.size} lotes confirmados)"
                    e is TimeoutCancellationException -> "El servidor no confirmó la copia y pudo quedar incompleta"
                    else -> "No se pudo copiar la información"
                }
                return Resultado(false, "$detalle. Ejecute nuevamente el cierre")
            }
        }

        val mensaje = when {
            omitidos > 0 -> "Cierre completado. $omitidos registro(s) recurrente(s) no se copiaron: sin fecha en $yearDestino o con frecuencia inválida"
            escrituras.isEmpty() -> "No hay elementos en diciembre para copiar"
            else -> "Elementos copiados exitosamente"
        }
        return Resultado(true, mensaje)
    }

    private fun getColecciones(year: Int): List<Coleccion> {
        fun crear(
            referencia: (Int, Int) -> CollectionReference,
            recurrente: Boolean = false,
            camposExtra: Map<String, Any?> = emptyMap()
        ) = Coleccion(referencia(year, DICIEMBRE), (0..11).map { referencia(year + 1, it) }, recurrente, camposExtra)

        return listOf(
            crear(FirebaseFirestore::getIngresosReference, recurrente = true),
            crear(FirebaseFirestore::getAhorrosReference),
            crear(FirebaseFirestore::getPrestamosReference),
            crear(FirebaseFirestore::getGastosReference, recurrente = true, camposExtra = mapOf(Constants.BD_PAGADO to false)),
            crear(FirebaseFirestore::getDeudasReference)
        )
    }

    data class Plan(val registros: List<Pair<String, Map<String, Any?>>>, val omitidos: Int)

    // Decide qué documentos se copian, con qué id y con qué contenido
    fun planificar(
        documentos: List<Pair<String, Map<String, Any?>>>,
        recurrente: Boolean,
        camposExtra: Map<String, Any?>,
        yearDestino: Int
    ): Plan {
        val idsUsados = mutableSetOf<String>()
        val registros = mutableListOf<Pair<String, Map<String, Any?>>>()
        var omitidos = 0
        for ((idOrigen, origen) in documentos) {
            if (recurrente && !seTraslada(origen)) continue

            val datos = if (recurrente) prepararRecurrente(origen, yearDestino)?.plus(camposExtra) else origen
            if (datos == null) {
                omitidos++
                continue
            }

            val campoFecha = if (recurrente) Constants.BD_FECHA_INCIAL else Constants.BD_FECHA_INGRESO
            val idBase = getDate(datos[campoFecha])?.time?.toString() ?: idOrigen
            val id = if (idsUsados.add(idBase)) idBase else "$idBase-$idOrigen"
            registros.add(id to datos)
        }
        return Plan(registros, omitidos)
    }

    fun seTraslada(datos: Map<String, Any?>): Boolean {
        if (datos[Constants.BD_MES_ACTIVO] == false || datos[Constants.BD_TIPO_FRECUENCIA] == null) return false
        val fechaFinal = getDate(datos[Constants.BD_FECHA_FINAL]) ?: return true
        val calendar = Calendar.getInstance().apply { time = fechaFinal }
        return calendar[Calendar.MONTH] == Calendar.DECEMBER && calendar[Calendar.DAY_OF_MONTH] == 31
    }

    fun prepararRecurrente(datos: Map<String, Any?>, yearDestino: Int): Map<String, Any?>? {
        val fechaInicial = calcularFechaInicial(
            getDate(datos[Constants.BD_FECHA_INCIAL]) ?: return null,
            datos[Constants.BD_TIPO_FRECUENCIA] as? String ?: return null,
            (datos[Constants.BD_DURACION_FRECUENCIA] as? Number)?.toInt() ?: return null,
            yearDestino
        ) ?: return null
        val fechaFinal = Calendar.getInstance().apply { set(yearDestino, Calendar.DECEMBER, 31) }.time

        return datos + mapOf(
            Constants.BD_FECHA_INCIAL to fechaInicial,
            Constants.BD_FECHA_FINAL to fechaFinal,
            Constants.BD_MES_ACTIVO to true
        )
    }

    fun calcularFechaInicial(fechaInicial: Date, tipoFrecuencia: String, duracion: Int, yearDestino: Int): Date? {
        if (duracion <= 0) return null
        val calendar = Calendar.getInstance().apply { time = fechaInicial }
        while (calendar[Calendar.YEAR] < yearDestino) {
            when (tipoFrecuencia) {
                "Dias" -> calendar.add(Calendar.DAY_OF_YEAR, duracion)
                "Semanas" -> calendar.add(Calendar.DAY_OF_YEAR, duracion * 7)
                "Meses" -> calendar.add(Calendar.MONTH, duracion)
                else -> return null
            }
        }
        return calendar.time.takeIf { calendar[Calendar.YEAR] == yearDestino }
    }

    private fun getDate(valor: Any?): Date? = when (valor) {
        is Timestamp -> valor.toDate()
        is Date -> valor
        else -> null
    }
}
