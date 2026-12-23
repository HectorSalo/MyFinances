package com.skysam.hchirinos.myfinances.homeModule.interactor

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.skysam.hchirinos.myfinances.common.model.SharedPreferencesBD
import com.skysam.hchirinos.myfinances.common.utils.ClassesCommon
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.homeModule.presenter.HomePresenter
import kotlinx.coroutines.*
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.util.*
import kotlin.coroutines.CoroutineContext

class HomeInteractorClass(private val homePresenter: HomePresenter, val context: Context): HomeInteractor, CoroutineScope {

    private var job: Job = Job()
    private var historialJob: Job? = null
    override val coroutineContext: CoroutineContext
        get() = Dispatchers.Main + job

    override fun obtenerCotizacionWeb() {
        getStatusNotification()

        // 1) BCV + EURO (rates.dolarvzla, CDN público)
        RetrofitClientDolarVzlaRates.service.getCurrentBcvRate()
            .enqueue(object : Callback<DolarVzlaExchangeRateResponse> {

                override fun onResponse(
                    call: Call<DolarVzlaExchangeRateResponse>,
                    response: Response<DolarVzlaExchangeRateResponse>
                ) {
                    Log.i("Rates", "DolarVzla code=${response.code()} ok=${response.isSuccessful}")

                    if (!response.isSuccessful) {
                        val err = try { response.errorBody()?.string() } catch (e: Exception) { "errorBody-exception=$e" }
                        Log.e("Rates", "DolarVzla errorBody=$err")
                        fallbackAll()
                        return
                    }

                    val body = response.body()
                    Log.i("Rates", "DolarVzla body=$body")

                    if (body == null) {
                        Log.e("Rates", "DolarVzla body == null (posible parse/converter)")
                        fallbackAll()
                        return
                    }

                    val tasas = body.toTasasBcv()
                    if (tasas == null) {
                        Log.e("Rates", "DolarVzla respuesta sin tasas válidas")
                        fallbackAll()
                        return
                    }

                    val (bcvCurrent, bcvPrev, eurCurrent, eurPrev, dateBcv) = tasas

                    // Guardar Euro actual YA (y opcionalmente BCV aquí si quieres)
                    SharedPreferencesBD.saveCotizacionEuro(context, eurCurrent)

                    // 2) Paralelo (ve.dolarapi)
                    val paraleloOld = SharedPreferencesBD.getCotizacionParalelo(context)

                    RetrofitClientDolarApiVe.service.getParalelo()
                        .enqueue(object : Callback<DolarApiParaleloResponse> {

                            override fun onResponse(
                                call: Call<DolarApiParaleloResponse>,
                                response: Response<DolarApiParaleloResponse>
                            ) {
                                val pBody = response.body()
                                Log.i("Rates", "Paralelo code=${response.code()} ok=${response.isSuccessful}")
                                Log.i("Rates", "Paralelo body=$pBody")

                                // --- Caso 1: Paralelo OK ---
                                if (response.isSuccessful && pBody != null) {
                                    val paraleloCurrent = pBody.promedio.toFloat()
                                    val dateParalelo = pBody.fechaActualizacion

                                    homePresenter.valorCotizacionWebOk(
                                        bcvCurrent, bcvPrev,
                                        paraleloCurrent, paraleloOld,
                                        eurCurrent, eurPrev,
                                        dateBcv,
                                        dateParalelo
                                    )

                                    // Guardar SIEMPRE nuevos (BCV + Paralelo + Euro)
                                    homePresenter.guardarCotizacionShared(bcvCurrent, paraleloCurrent, eurCurrent)
                                    return
                                }

                                // --- Caso 2: Paralelo falla => parcial con paralelo guardado ---
                                val err = try { response.errorBody()?.string() } catch (e: Exception) { "errorBody-exception=$e" }
                                Log.e("Rates", "Paralelo errorBody=$err")

                                val paraleloSaved = paraleloOld

                                homePresenter.valorCotizacionWebOk(
                                    bcvCurrent, bcvPrev,
                                    paraleloSaved, paraleloOld, // delta 0
                                    eurCurrent, eurPrev,
                                    dateBcv,
                                    "" // sin fecha del paralelo
                                )

                                // Guardar BCV + paralelo (guardado) + Euro (actual)
                                homePresenter.guardarCotizacionShared(bcvCurrent, paraleloSaved, eurCurrent)
                            }

                            override fun onFailure(call: Call<DolarApiParaleloResponse>, t: Throwable) {
                                Log.e("Rates", "Paralelo onFailure", t)

                                // Parcial: BCV/EUR de red + Paralelo desde prefs
                                val paraleloSaved = paraleloOld

                                homePresenter.valorCotizacionWebOk(
                                    bcvCurrent, bcvPrev,
                                    paraleloSaved, paraleloOld,
                                    eurCurrent, eurPrev,
                                    dateBcv,
                                    ""
                                )

                                homePresenter.guardarCotizacionShared(bcvCurrent, paraleloSaved, eurCurrent)
                            }
                        })
                }

                override fun onFailure(call: Call<DolarVzlaExchangeRateResponse>, t: Throwable) {
                    Log.e("Rates", "DolarVzla onFailure", t)
                    fallbackAll()
                }
            })
    }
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
        launch {
            val resultado = CierreAnual.ejecutar(year)
            homePresenter.statusMoveNextYear(resultado.completado, resultado.mensaje)
        }
    }

    override fun obtenerHistorialTasas(from: String, to: String) {
        historialJob?.cancel()
        historialJob = launch {
            val resultado = HistorialTasas(RetrofitClientDolarVzlaRates.service).consultar(from, to)
            if (resultado is RatesHistoryResult.Error) Log.e("RatesHistory", resultado.message)
            homePresenter.historialTasasResult(resultado)
        }
    }
}
