package com.skysam.hchirinos.myfinances.homeModule.interactor

/**
 * Created by Hector Chirinos in the home office on 7 ene. 2026
 */
// rates.dolarvzla.com/bcv/current.json
data class DolarVzlaExchangeRateResponse(
    val current: DolarVzlaSnapshot? = null,
    val previous: DolarVzlaSnapshot? = null,
    val changePercentage: DolarVzlaChangePercentage? = null
)

data class DolarVzlaSnapshot(
    val usd: Double,
    val eur: Double,
    val date: String? = null // "2026-01-07"
)

data class DolarVzlaChangePercentage(
    val usd: Double,
    val eur: Double
)

data class TasasBcv(
    val usd: Float,
    val usdPrev: Float,
    val eur: Float,
    val eurPrev: Float,
    val fecha: String
)

internal fun isValidRate(value: Double): Boolean = value > 0.0 && !value.isInfinite()

// null si la tasa actual no es utilizable; una tasa anterior ausente se informa como 0 (sin variación)
internal fun DolarVzlaExchangeRateResponse.toTasasBcv(): TasasBcv? {
    val fecha = current?.date
    if (fecha.isNullOrBlank() || !isValidRate(current.usd) || !isValidRate(current.eur)) return null
    fun anterior(value: Double?) = value?.takeIf { isValidRate(it) }?.toFloat() ?: 0f
    return TasasBcv(
        usd = current.usd.toFloat(),
        usdPrev = anterior(previous?.usd),
        eur = current.eur.toFloat(),
        eurPrev = anterior(previous?.eur),
        fecha = fecha
    )
}

// ve.dolarapi.com/v1/dolares/paralelo
data class DolarApiParaleloResponse(
    val fuente: String? = null,
    val nombre: String? = null,
    val compra: Double? = null,
    val venta: Double? = null,
    val promedio: Double,
    val fechaActualizacion: String // ISO
)
