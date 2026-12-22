package com.skysam.hchirinos.myfinances.homeModule.interactor

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * Created by Hector Chirinos on 19/11/2024.
 */

// CDN público de DolarVZLA para tasas BCV
object RetrofitClientDolarVzlaRates {
    private val retrofit = Retrofit.Builder()
        .baseUrl("https://rates.dolarvzla.com/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val service: DolarVzlaRatesService = retrofit.create(DolarVzlaRatesService::class.java)
}

object RetrofitClientDolarApiVe {
    private val retrofit = Retrofit.Builder()
        .baseUrl("https://ve.dolarapi.com/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val service: DolarApiVeService = retrofit.create(DolarApiVeService::class.java)
}