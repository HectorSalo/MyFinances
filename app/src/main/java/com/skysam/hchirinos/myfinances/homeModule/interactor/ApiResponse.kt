package com.skysam.hchirinos.myfinances.homeModule.interactor

/**
 * Created by Hector Chirinos in the home office on 7 ene. 2026
 */
// api.dolarvzla.com/public/exchange-rate (usado solo para historial)
data class DolarVzlaExchangeRateResponse(
    val current: DolarVzlaSnapshot,
    val previous: DolarVzlaSnapshot,
    val changePercentage: DolarVzlaChangePercentage? = null
)

data class DolarVzlaSnapshot(
    val usd: Double,
    val eur: Double,
    val date: String // "2026-01-07"
)

data class DolarVzlaChangePercentage(
    val usd: Double,
    val eur: Double
)

// ve.dolarapi.com — usado para getDolares() y getEuroOficial()
data class CurrencyRateDto(
    val moneda: String?,
    val fuente: String?,
    val nombre: String?,
    val compra: Double?,
    val venta: Double?,
    val promedio: Double?,
    val fechaActualizacion: String?
)
