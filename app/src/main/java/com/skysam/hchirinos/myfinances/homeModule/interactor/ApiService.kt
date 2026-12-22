package com.skysam.hchirinos.myfinances.homeModule.interactor

import com.skysam.hchirinos.myfinances.common.model.constructores.ExchangeRateDto
import retrofit2.Call
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * Created by Hector Chirinos on 19/11/2024.
 */

// rates.dolarvzla.com — CDN público, sin API key
interface DolarVzlaRatesService {
    @GET("bcv/current.json")
    fun getCurrentBcvRate(): Call<DolarVzlaExchangeRateResponse>

    @GET("bcv/available-dates.json")
    suspend fun getAvailableDates(): List<String> // "YYYY-MM-DD"

    @GET("bcv/{year}/list.json")
    suspend fun getBcvHistory(@Path("year") year: Int): List<ExchangeRateDto>
}

interface DolarApiVeService {
    @GET("v1/dolares/paralelo")
    fun getParalelo(): Call<DolarApiParaleloResponse>
}