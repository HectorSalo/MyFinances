package com.skysam.hchirinos.myfinances.homeModule.interactor

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.skysam.hchirinos.myfinances.common.model.SharedPreferencesBD
import com.skysam.hchirinos.myfinances.common.model.constructores.ExchangeRateListResponse
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth
import com.skysam.hchirinos.myfinances.common.model.firebase.FirebaseFirestore
import com.skysam.hchirinos.myfinances.common.utils.ClassesCommon
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.homeModule.presenter.HomePresenter
import kotlinx.coroutines.*
import org.jsoup.Jsoup
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.security.KeyManagementException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.*
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.CoroutineContext

class HomeInteractorClass(private val homePresenter: HomePresenter, val context: Context): HomeInteractor, CoroutineScope {

    private var job: Job = Job()
    override val coroutineContext: CoroutineContext
        get() = Dispatchers.Main + job

    override fun obtenerCotizacionWeb() {
        getStatusNotification()

        val bcvOld      = SharedPreferencesBD.getCotizacion(context)
        val paraleloOld = SharedPreferencesBD.getCotizacionParalelo(context)
        val euroOld     = SharedPreferencesBD.getCotizacionEuro(context)

        launch {
            val dollarsResult: DollarsResult
            val euroResult: EuroResult

            supervisorScope {
                val dDeferred = async { fetchDollars() }
                val eDeferred = async { fetchEuro() }
                dollarsResult = dDeferred.await()
                euroResult    = eDeferred.await()
            }

            if (dollarsResult is DollarsResult.Fail && euroResult is EuroResult.Fail) {
                Log.e("Rates", "Rates ambas consultas fallaron → fallbackAll")
                fallbackAll()
                return@launch
            }

            val bcvCurrent: Float
            val paraleloCurrent: Float
            val dateBcv: String
            val dateParalelo: String
            val dollarSource: String

            when (dollarsResult) {
                is DollarsResult.Ok -> {
                    bcvCurrent      = dollarsResult.bcv
                    paraleloCurrent = dollarsResult.paralelo
                    dateBcv         = dollarsResult.dateBcv
                    dateParalelo    = dollarsResult.dateParalelo
                    dollarSource    = "network"
                }
                is DollarsResult.Fail -> {
                    bcvCurrent      = bcvOld
                    paraleloCurrent = paraleloOld
                    dateBcv         = ""
                    dateParalelo    = ""
                    dollarSource    = "cache"
                }
            }

            val euroCurrent: Float
            val euroSource: String

            when (euroResult) {
                is EuroResult.Ok   -> { euroCurrent = euroResult.euro; euroSource = "network" }
                is EuroResult.Fail -> { euroCurrent = euroOld;         euroSource = "cache"   }
            }

            Log.i(
                "Rates",
                "Rates resolved official=$bcvCurrent parallel=$paraleloCurrent euro=$euroCurrent" +
                " | officialSource=$dollarSource parallelSource=$dollarSource euroSource=$euroSource"
            )

            // Si la tasa vino de red su "prev" es el valor guardado (muestra delta real).
            // Si vino de caché prev == current (evita delta falso).
            val bcvPrev      = if (dollarsResult is DollarsResult.Ok) bcvOld      else bcvCurrent
            val paraleloPrev = if (dollarsResult is DollarsResult.Ok) paraleloOld else paraleloCurrent
            val euroPrev     = if (euroResult    is EuroResult.Ok)    euroOld      else euroCurrent

            homePresenter.valorCotizacionWebOk(
                bcvCurrent, bcvPrev,
                paraleloCurrent, paraleloPrev,
                euroCurrent, euroPrev,
                dateBcv,
                dateParalelo
            )
            homePresenter.guardarCotizacionShared(bcvCurrent, paraleloCurrent, euroCurrent)
        }
    }

    private suspend fun fetchDollars(): DollarsResult = withContext(Dispatchers.IO) {
        try {
            val response = RetrofitClientDolarApiVe.service.getDolares().execute()
            Log.i("Rates", "DolarAPI dollars code=${response.code()} ok=${response.isSuccessful}")

            if (!response.isSuccessful) {
                val err = try { response.errorBody()?.string() } catch (e: Exception) { "errorBody-exception=$e" }
                Log.e("Rates", "DolarAPI dollars errorBody=$err")
                return@withContext DollarsResult.Fail
            }

            val rates = response.body()
            if (rates.isNullOrEmpty()) {
                Log.e("Rates", "DolarAPI dollars body null o vacío")
                return@withContext DollarsResult.Fail
            }

            Log.i("Rates", "DolarAPI dollars elementos=${rates.size} fuentes=${rates.mapNotNull { it.fuente }}")

            val officialEntry = rates.firstOrNull {
                it.moneda?.trim().equals("USD", ignoreCase = true) &&
                    it.fuente?.trim().equals("oficial", ignoreCase = true)
            }
            val parallelEntry = rates.firstOrNull {
                it.moneda?.trim().equals("USD", ignoreCase = true) &&
                    it.fuente?.trim().equals("paralelo", ignoreCase = true)
            }

            val officialValue = officialEntry?.promedio
            val parallelValue = parallelEntry?.promedio

            if (!isValidRate(officialValue) || !isValidRate(parallelValue)) {
                Log.e("Rates", "DolarAPI dollars tasa inválida official=$officialValue parallel=$parallelValue")
                return@withContext DollarsResult.Fail
            }

            DollarsResult.Ok(
                bcv          = officialValue!!.toFloat(),
                paralelo     = parallelValue!!.toFloat(),
                dateBcv      = officialEntry?.fechaActualizacion ?: "",
                dateParalelo = parallelEntry?.fechaActualizacion ?: ""
            )
        } catch (e: Exception) {
            Log.e("Rates", "DolarAPI dollars excepción: ${e.message}")
            DollarsResult.Fail
        }
    }

    private suspend fun fetchEuro(): EuroResult = withContext(Dispatchers.IO) {
        try {
            val response = RetrofitClientDolarApiVe.service.getEuroOficial().execute()
            Log.i("Rates", "DolarAPI euro code=${response.code()} ok=${response.isSuccessful}")

            if (!response.isSuccessful) {
                val err = try { response.errorBody()?.string() } catch (e: Exception) { "errorBody-exception=$e" }
                Log.e("Rates", "DolarAPI euro errorBody=$err")
                return@withContext EuroResult.Fail
            }

            val entry = response.body()
            if (entry == null) {
                Log.e("Rates", "DolarAPI euro body null")
                return@withContext EuroResult.Fail
            }

            val isEuroOfficial = entry.moneda?.trim().equals("EUR", ignoreCase = true) &&
                entry.fuente?.trim().equals("oficial", ignoreCase = true)

            if (!isEuroOfficial) {
                Log.e("Rates", "DolarAPI euro contrato inválido moneda=${entry.moneda} fuente=${entry.fuente}")
                return@withContext EuroResult.Fail
            }

            if (!isValidRate(entry.promedio)) {
                Log.e("Rates", "DolarAPI euro promedio inválido: ${entry.promedio}")
                return@withContext EuroResult.Fail
            }

            EuroResult.Ok(entry.promedio!!.toFloat())
        } catch (e: Exception) {
            Log.e("Rates", "DolarAPI euro excepción: ${e.message}")
            EuroResult.Fail
        }
    }

    private fun isValidRate(value: Double?): Boolean =
        value != null && value > 0.0 && !value.isNaN() && !value.isInfinite()
    private fun fallbackAll() {
        val bcv = SharedPreferencesBD.getCotizacion(context)
        val paralelo = SharedPreferencesBD.getCotizacionParalelo(context)
        val euro = SharedPreferencesBD.getCotizacionEuro(context)
        homePresenter.valorCotizacionWebError(bcv, paralelo, euro)
    }

    private fun getStatusNotification() {
        val notificationStatus = SharedPreferencesBD.getFirstSubscribeMainTopic(context)
        if (!notificationStatus) {
            FirebaseMessaging.getInstance().subscribeToTopic(Constants.PREFERENCE_NOTIFICATION_MAIN_TOPIC)
                    .addOnSuccessListener {
                        SharedPreferencesBD.subscribeFirstMainTopicNotification(context)
                    }
        }
    }

    override fun guardarCotizacionShared(valorBCV: Float, valorParalelo: Float, valorEuro: Float) {
        SharedPreferencesBD.saveCotizacion(context, valorBCV, valorParalelo, valorEuro)
    }

    override fun moveDataNextYear(year: Int) {
        val user = Auth.uidCurrentUser()
        FirebaseFirestore.getIngresosReference(year, 11)
                .get()
                .addOnCompleteListener { task->
                    if (task.isSuccessful) {
                        for (doc in task.result!!) {
                            val activo = doc.getBoolean(Constants.BD_MES_ACTIVO)
                            val tipoFrecuencia = doc.getString(Constants.BD_TIPO_FRECUENCIA)
                            if (activo == null || activo) {
                                if (tipoFrecuencia != null) {
                                    var mesC = 0
                                    var dayC = 0
                                    val calendar = Calendar.getInstance()
                                    val fechaFinal = doc.getDate(Constants.BD_FECHA_FINAL)
                                    if (fechaFinal != null) {
                                        calendar.time = fechaFinal
                                        mesC = calendar.get(Calendar.MONTH)
                                        dayC = calendar.get(Calendar.DAY_OF_MONTH)
                                    }

                                    if (fechaFinal == null || (mesC == 11 && dayC == 31)) {
                                        val calendarFinal = Calendar.getInstance()
                                        calendarFinal.set(year+1, 11, 31)
                                        var fechaInicial: Date? = null

                                        var mesInicial: Int
                                        var yearInicial: Int
                                        val calendarInicial = Calendar.getInstance()
                                        calendarInicial.time = doc.getDate(Constants.BD_FECHA_INCIAL)!!
                                        val duracionFrecuencia = doc.getDouble(Constants.BD_DURACION_FRECUENCIA)!!
                                        val duracionFrecuenciaInt = duracionFrecuencia.toInt()

                                        mesInicial = calendarInicial[Calendar.MONTH]
                                        yearInicial = calendarInicial[Calendar.YEAR]

                                        while (mesInicial <= 11 && yearInicial <= (year+1)) {
                                            if (yearInicial == (year+1)) {
                                                fechaInicial = calendarInicial.time
                                            }

                                            when(tipoFrecuencia) {
                                                "Dias" -> {
                                                    calendarInicial.add(Calendar.DAY_OF_YEAR, duracionFrecuenciaInt)
                                                }
                                                "Semanas" -> {
                                                    calendarInicial.add(Calendar.DAY_OF_YEAR, duracionFrecuenciaInt * 7)
                                                }
                                                "Meses" -> {
                                                    calendarInicial.add(Calendar.MONTH, duracionFrecuenciaInt)
                                                }
                                            }
                                            if (yearInicial != (year+1)) {
                                                mesInicial = calendarInicial[Calendar.MONTH]
                                                yearInicial = calendarInicial[Calendar.YEAR]
                                            } else {
                                                mesInicial = 13
                                            }
                                        }


                                        val docData: MutableMap<String, Any?> = HashMap()
                                        docData[Constants.BD_CONCEPTO] = doc.getString(Constants.BD_CONCEPTO)
                                        docData[Constants.BD_MONTO] = doc.getDouble(Constants.BD_MONTO)
                                        docData[Constants.BD_DOLAR] = doc.getBoolean(Constants.BD_DOLAR)
                                        docData[Constants.BD_DURACION_FRECUENCIA] = doc.getDouble(Constants.BD_DURACION_FRECUENCIA)
                                        docData[Constants.BD_TIPO_FRECUENCIA] = doc.getString(Constants.BD_TIPO_FRECUENCIA)
                                        docData[Constants.BD_MES_ACTIVO] = true
                                        docData[Constants.BD_FECHA_FINAL] = calendarFinal.time
                                        docData[Constants.BD_FECHA_INCIAL] = fechaInicial

                                        for (j in 0..11) {
                                            FirebaseFirestore.getIngresosReference((year + 1), j).document(fechaInicial!!.time.toString())
                                                    .set(docData)
                                                    .addOnSuccessListener {  }
                                                    .addOnFailureListener {
                                                        homePresenter.statusMoveNextYear(false, "Error al copiar los Ingresos. Intente más tarde")
                                                    }
                                        }
                                    }
                                }
                            }
                        }
                        moveAhorros(user, year)
                    } else {
                        homePresenter.statusMoveNextYear(false, "Error al copiar los Ingresos. Intente más tarde")
                    }
                }
    }

    override fun obtenerHistorialTasas(from: String, to: String) {
        RetrofitClientDolarVzla.service.getExchangeRateHistory(from, to)
            .enqueue(object : Callback<ExchangeRateListResponse> {

                override fun onResponse(
                    call: Call<ExchangeRateListResponse>,
                    response: Response<ExchangeRateListResponse>
                ) {
                    Log.i("RatesHistory", "code=${response.code()} ok=${response.isSuccessful}")

                    if (!response.isSuccessful) {
                        val err = try { response.errorBody()?.string() }
                        catch (e: Exception) { "errorBody-exception=$e" }

                        Log.e("RatesHistory", "errorBody=$err")
                        homePresenter.historialTasasResult(
                            RatesHistoryResult.Error("HTTP ${response.code()}", response.code())
                        )
                        return
                    }

                    val body = response.body()
                    if (body == null) {
                        Log.e("RatesHistory", "body == null (posible parse/converter)")
                        homePresenter.historialTasasResult(RatesHistoryResult.Error("Respuesta vacía"))
                        return
                    }

                    val items = body.rates
                        .filter { it.date.isNotBlank() }
                        .sortedByDescending { it.date } // ISO "YYYY-MM-DD" ordena bien

                    if (items.isEmpty()) {
                        homePresenter.historialTasasResult(RatesHistoryResult.Empty)
                    } else {
                        homePresenter.historialTasasResult(RatesHistoryResult.Success(items))
                    }
                }

                override fun onFailure(call: Call<ExchangeRateListResponse>, t: Throwable) {
                    Log.e("RatesHistory", "onFailure", t)
                    homePresenter.historialTasasResult(
                        RatesHistoryResult.Error(t.message ?: "Error de conexión")
                    )
                }
            })
    }

    private fun moveAhorros(user: String, year: Int) {
        FirebaseFirestore.getAhorrosReference(year, 11)
                .get()
                .addOnCompleteListener { task->
                    if (task.isSuccessful) {
                        for (doc in task.result!!) {
                                val docData: MutableMap<String, Any?> = HashMap()
                                docData[Constants.BD_CONCEPTO] = doc.getString(Constants.BD_CONCEPTO)
                                docData[Constants.BD_MONTO] = doc.getDouble(Constants.BD_MONTO)
                                val fechaIngreso = doc.getDate(Constants.BD_FECHA_INGRESO)
                                docData[Constants.BD_FECHA_INGRESO] = fechaIngreso
                                docData[Constants.BD_DOLAR] = doc.getBoolean(Constants.BD_DOLAR)
                                docData[Constants.BD_ORIGEN] = doc.getString(Constants.BD_ORIGEN)

                                for (j in 0..11) {
                                    FirebaseFirestore.getAhorrosReference((year + 1), j).document(fechaIngreso!!.time.toString())
                                            .set(docData)
                                            .addOnSuccessListener {  }
                                            .addOnFailureListener {
                                                homePresenter.statusMoveNextYear(false, "Error al copiar los Ahorros. Intente más tarde")
                                            }
                                }

                        }
                        movePrestamos(user, year)
                    } else {
                        homePresenter.statusMoveNextYear(false, "Error al copiar los Ahorros. Intente más tarde")
                    }
                }

    }

    private fun movePrestamos(user: String, year: Int) {
        FirebaseFirestore.getPrestamosReference(year, 11)
                .get()
                .addOnCompleteListener { task->
                    if (task.isSuccessful) {
                        for (doc in task.result!!) {
                                val docData: MutableMap<String, Any?> = HashMap()
                                docData[Constants.BD_CONCEPTO] = doc.getString(Constants.BD_CONCEPTO)
                                docData[Constants.BD_MONTO] = doc.getDouble(Constants.BD_MONTO)
                                val fechaIngreso = doc.getDate(Constants.BD_FECHA_INGRESO)
                                docData[Constants.BD_FECHA_INGRESO] = fechaIngreso
                                docData[Constants.BD_DOLAR] = doc.getBoolean(Constants.BD_DOLAR)


                                for (j in 0..11) {
                                    FirebaseFirestore.getPrestamosReference((year + 1), j).document(fechaIngreso!!.time.toString())
                                            .set(docData)
                                            .addOnSuccessListener {  }
                                            .addOnFailureListener {
                                                homePresenter.statusMoveNextYear(false, "Error al copiar los Préstamos. Intente más tarde")
                                            }
                                }

                        }
                        moveGastos(user, year)
                    } else {
                        homePresenter.statusMoveNextYear(false, "Error al copiar los Préstamos. Intente más tarde")
                    }
                }
    }

    private fun moveGastos(user: String, year: Int) {
        FirebaseFirestore.getGastosReference(year, 11)
                .get()
                .addOnCompleteListener { task->
                    if (task.isSuccessful) {
                        for (doc in task.result!!) {
                            val activo = doc.getBoolean(Constants.BD_MES_ACTIVO)
                            val tipoFrecuencia = doc.getString(Constants.BD_TIPO_FRECUENCIA)
                            if (activo == null || activo) {
                                if (tipoFrecuencia != null) {
                                    var mesC = 0
                                    var dayC = 0
                                    val calendar = Calendar.getInstance()
                                    val fechaFinal = doc.getDate(Constants.BD_FECHA_FINAL)
                                    if (fechaFinal != null) {
                                        calendar.time = fechaFinal
                                        mesC = calendar.get(Calendar.MONTH)
                                        dayC = calendar.get(Calendar.DAY_OF_MONTH)
                                    }


                                    if (fechaFinal == null || (mesC == 11 && dayC == 31)) {
                                        val calendarFinal = Calendar.getInstance()
                                        calendarFinal.set(year+1, 11, 31)
                                        var fechaInicial: Date? = null

                                        var mesInicial: Int
                                        var yearInicial: Int
                                        val calendarInicial = Calendar.getInstance()
                                        calendarInicial.time = doc.getDate(Constants.BD_FECHA_INCIAL)!!
                                        val duracionFrecuencia = doc.getDouble(Constants.BD_DURACION_FRECUENCIA)!!
                                        val duracionFrecuenciaInt = duracionFrecuencia.toInt()

                                        mesInicial = calendarInicial[Calendar.MONTH]
                                        yearInicial = calendarInicial[Calendar.YEAR]

                                        while (mesInicial <= 11 && yearInicial <= (year+1)) {
                                            if (yearInicial == (year+1)) {
                                                fechaInicial = calendarInicial.time
                                            }

                                            when(tipoFrecuencia) {
                                                "Dias" -> {
                                                    calendarInicial.add(Calendar.DAY_OF_YEAR, duracionFrecuenciaInt)
                                                }
                                                "Semanas" -> {
                                                    calendarInicial.add(Calendar.DAY_OF_YEAR, duracionFrecuenciaInt * 7)
                                                }
                                                "Meses" -> {
                                                    calendarInicial.add(Calendar.MONTH, duracionFrecuenciaInt)
                                                }
                                            }
                                            if (yearInicial != (year+1)) {
                                                mesInicial = calendarInicial[Calendar.MONTH]
                                                yearInicial = calendarInicial[Calendar.YEAR]
                                            } else {
                                                mesInicial = 13
                                            }
                                        }


                                        val docData: MutableMap<String, Any?> = HashMap()
                                        docData[Constants.BD_CONCEPTO] = doc.getString(Constants.BD_CONCEPTO)
                                        docData[Constants.BD_MONTO] = doc.getDouble(Constants.BD_MONTO)
                                        docData[Constants.BD_DOLAR] = doc.getBoolean(Constants.BD_DOLAR)
                                        docData[Constants.BD_DURACION_FRECUENCIA] = doc.getDouble(Constants.BD_DURACION_FRECUENCIA)
                                        docData[Constants.BD_TIPO_FRECUENCIA] = doc.getString(Constants.BD_TIPO_FRECUENCIA)
                                        docData[Constants.BD_MES_ACTIVO] = true
                                        docData[Constants.BD_PAGADO] = false
                                        docData[Constants.BD_FECHA_FINAL] = calendarFinal.time
                                        docData[Constants.BD_FECHA_INCIAL] = fechaInicial

                                        for (j in 0..11) {
                                            FirebaseFirestore.getGastosReference((year + 1), j).document(fechaInicial!!.time.toString())
                                                    .set(docData)
                                                    .addOnSuccessListener {  }
                                                    .addOnFailureListener {
                                                        homePresenter.statusMoveNextYear(false, "Error al copiar los Ingresos. Intente más tarde")
                                                    }
                                        }
                                    }
                                }
                            }
                        }
                        moveDeudas(user, year)
                    } else {
                        homePresenter.statusMoveNextYear(false, "Error al copiar los Gastos. Intente más tarde")
                    }
                }
    }

    private fun moveDeudas(user: String, year: Int) {
        FirebaseFirestore.getDeudasReference(year, 11)
                .get()
                .addOnCompleteListener { task->
                    if (task.isSuccessful) {
                        for (doc in task.result!!) {
                                    val docData: MutableMap<String, Any?> = HashMap()
                                    docData[Constants.BD_PRESTAMISTA] = doc.getString(Constants.BD_PRESTAMISTA)
                                    docData[Constants.BD_CONCEPTO] = doc.getString(Constants.BD_CONCEPTO)
                                    docData[Constants.BD_MONTO] = doc.getDouble(Constants.BD_MONTO)
                                    val fechaIngreso = doc.getDate(Constants.BD_FECHA_INGRESO)
                                    docData[Constants.BD_FECHA_INGRESO] = fechaIngreso
                                    docData[Constants.BD_DOLAR] = doc.getBoolean(Constants.BD_DOLAR)

                                    for (j in 0..11) {
                                        FirebaseFirestore.getDeudasReference((year + 1), j).document(fechaIngreso!!.time.toString())
                                                .set(docData)
                                                .addOnSuccessListener {  }
                                                .addOnFailureListener {
                                                    homePresenter.statusMoveNextYear(false, "Error al copiar los Deudas. Intente más tarde")
                                                }
                                    }

                        }
                      homePresenter.statusMoveNextYear(true, "Elementos copiados exitosamente")
                    } else {
                        homePresenter.statusMoveNextYear(false, "Error al copiar los Deudas. Intente más tarde")
                    }
                }
    }

}

private sealed class DollarsResult {
    data class Ok(
        val bcv: Float,
        val paralelo: Float,
        val dateBcv: String,
        val dateParalelo: String
    ) : DollarsResult()
    object Fail : DollarsResult()
}

private sealed class EuroResult {
    data class Ok(val euro: Float) : EuroResult()
    object Fail : EuroResult()
}