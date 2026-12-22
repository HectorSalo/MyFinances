package com.skysam.hchirinos.myfinances.homeModule.interactor

import com.google.gson.stream.MalformedJsonException
import com.skysam.hchirinos.myfinances.common.model.constructores.ExchangeRateDto
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.EOFException
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Consulta el historial BCV por rango. El proveedor publica un archivo por año, por lo que
 * el rango se resuelve uniendo los años necesarios y filtrando localmente.
 */
internal class HistorialTasas(private val service: DolarVzlaRatesService) {

    suspend fun consultar(from: String, to: String): RatesHistoryResult {
        val desde: LocalDate
        val hasta: LocalDate
        try {
            desde = LocalDate.parse(from)
            hasta = LocalDate.parse(to)
        } catch (e: DateTimeParseException) {
            return RatesHistoryResult.Error("Las fechas seleccionadas no son válidas")
        }
        if (desde > hasta) {
            return RatesHistoryResult.Error("La fecha Desde no puede ser posterior a la fecha Hasta")
        }

        return try {
            // Solo se piden años con datos publicados: así, un 404 posterior siempre es un error real
            val items = getYearsPublicados()
                .filter { it in desde.year..hasta.year }
                .flatMap { getTasasDelYear(it) }
                .filter { LocalDate.parse(it.date) in desde..hasta }
                .distinctBy { it.date }
                .sortedByDescending { it.date }

            if (items.isEmpty()) RatesHistoryResult.Empty else RatesHistoryResult.Success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            RatesHistoryResult.Error("El servicio de tasas no está disponible (HTTP ${e.code()}). Intente más tarde", e.code())
        } catch (e: MalformedJsonException) {
            RatesHistoryResult.Error(RESPUESTA_INVALIDA)
        } catch (e: EOFException) {
            RatesHistoryResult.Error(RESPUESTA_INVALIDA)
        } catch (e: IOException) {
            RatesHistoryResult.Error("No se pudo conectar con el servicio de tasas. Revise su conexión e intente nuevamente")
        } catch (e: Exception) {
            RatesHistoryResult.Error(RESPUESTA_INVALIDA)
        }
    }

    private suspend fun getYearsPublicados(): List<Int> {
        val fechas = service.getAvailableDates()
        check(fechas.isNotEmpty()) { "El proveedor no informó fechas disponibles" }
        return fechas.map { LocalDate.parse(it).year }.distinct()
    }

    private suspend fun getTasasDelYear(year: Int): List<ExchangeRateDto> {
        val tasas = service.getBcvHistory(year)
        check(tasas.isNotEmpty() && tasas.all { LocalDate.parse(it.date).year == year && isValidRate(it.usd) && isValidRate(it.eur) }) {
            "El historial de $year está incompleto"
        }
        return tasas
    }

    private companion object {
        const val RESPUESTA_INVALIDA = "El servicio de tasas devolvió una respuesta inválida. Intente más tarde"
    }
}
