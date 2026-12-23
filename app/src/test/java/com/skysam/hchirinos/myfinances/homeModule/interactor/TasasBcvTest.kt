package com.skysam.hchirinos.myfinances.homeModule.interactor

import com.google.gson.Gson
import com.skysam.hchirinos.myfinances.common.model.constructores.ExchangeRateDto
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class TasasBcvTest {
    private val rutas = mutableListOf<String>()
    private val headers = mutableListOf<String>()

    private val fechas = """["2026-12-22","2026-10-30","2026-10-01","2026-01-08","2025-12-30","2025-12-19"]"""
    private val year2026 = """[{"date":"2026-12-22","usd":948.4638,"eur":1015.2071976},{"date":"2026-10-30","usd":889.2553,"eur":992.8},
        {"date":"2026-10-01","usd":870.5,"eur":980.1},{"date":"2026-01-08","usd":320.5,"eur":370.1}]"""
    private val year2025 = """[{"date":"2025-12-30","usd":298.1431,"eur":351.24},{"date":"2025-12-19","usd":282.5128,"eur":331.18}]"""

    private fun historial(vararg respuestas: Pair<String, Any>): HistorialTasas {
        val mapa = mapOf<String, Any>(
            "/bcv/available-dates.json" to fechas,
            "/bcv/2026/list.json" to year2026,
            "/bcv/2025/list.json" to year2025
        ) + respuestas
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val ruta = chain.request().url.encodedPath
            rutas.add(ruta)
            headers.addAll(chain.request().headers.names())
            val respuesta = mapa[ruta] ?: 404
            if (respuesta is IOException) throw respuesta
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("test")
                .code(respuesta as? Int ?: 200)
                .body((respuesta as? String ?: "<html></html>").toResponseBody())
                .build()
        }.build()
        val service = Retrofit.Builder().baseUrl("https://rates.dolarvzla.com/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(DolarVzlaRatesService::class.java)
        return HistorialTasas(service)
    }

    private fun HistorialTasas.pedir(from: String, to: String) = runBlocking { consultar(from, to) }
    private fun RatesHistoryResult.fechas() = (this as RatesHistoryResult.Success).items.map { it.date }
    private fun error(vararg respuestas: Pair<String, Any>, from: String = "2025-12-01") =
        historial(*respuestas).pedir(from, "2026-12-31") as RatesHistoryResult.Error

    @Test
    fun rangoDeUnMesIncluyeExtremosYOrdenDescendente() {
        val resultado = historial().pedir("2026-10-01", "2026-10-30")
        assertEquals(listOf("2026-10-30", "2026-10-01"), resultado.fechas())
        assertEquals(ExchangeRateDto("2026-10-30", 889.2553, 992.8), (resultado as RatesHistoryResult.Success).items.first())
        assertEquals(listOf("/bcv/available-dates.json", "/bcv/2026/list.json"), rutas)
        assertTrue(headers.none { it.equals("x-dolarvzla-key", ignoreCase = true) })
    }

    @Test
    fun rangoEntreDosYears() {
        assertEquals(listOf("2026-01-08", "2025-12-30"), historial().pedir("2025-12-20", "2026-01-10").fechas())
        assertTrue(rutas.containsAll(listOf("/bcv/2025/list.json", "/bcv/2026/list.json")))
    }

    @Test
    fun rangoSinPublicacionesEsVacio() {
        assertEquals(RatesHistoryResult.Empty, historial().pedir("2026-12-19", "2026-12-20"))
    }

    @Test
    fun yearFuturoOAnteriorNoSePideYEsVacio() {
        assertEquals(RatesHistoryResult.Empty, historial().pedir("2027-01-01", "2027-12-31"))
        assertEquals(RatesHistoryResult.Empty, historial().pedir("2019-01-01", "2020-12-31"))
        assertEquals(listOf("2026-12-22"), historial().pedir("2026-12-01", "2027-01-31").fechas())
        assertTrue(rutas.none { it.contains("2027") || it.contains("2019") || it.contains("2020") })
    }

    @Test
    fun falloDeUnYearPublicadoNoDevuelveHistorialParcial() {
        assertEquals(404, error("/bcv/2025/list.json" to 404).code)
        assertEquals(500, error("/bcv/2025/list.json" to 500).code)
        assertEquals(503, error("/bcv/available-dates.json" to 503).code)
    }

    @Test
    fun erroresDeConexionSonComprensibles() {
        listOf(UnknownHostException(), SocketTimeoutException(), SSLHandshakeException("tls")).forEach {
            assertTrue(error("/bcv/2026/list.json" to it).message.startsWith("No se pudo conectar"))
        }
    }

    @Test
    fun respuestasInvalidasSonError() {
        listOf(
            "<html></html>", "", "null", "[", "{}", "[]", "[null]",
            """[{"date":"2026-10-01","usd":870.5}]""",
            """[{"usd":870.5,"eur":980.1}]""",
            """[{"date":null,"usd":870.5,"eur":980.1}]""",
            """[{"date":"01/10/2026","usd":870.5,"eur":980.1}]""",
            """[{"date":"2026-10-01","usd":0,"eur":980.1}]""",
            """[{"date":"2026-10-01","usd":-1,"eur":980.1}]"""
        ).forEach {
            assertTrue(it, error("/bcv/2026/list.json" to it).message.contains("respuesta inválida"))
        }
        listOf("[]", "null", "{}").forEach {
            assertTrue(it, error("/bcv/available-dates.json" to it).message.contains("respuesta inválida"))
        }
    }

    @Test
    fun eliminaFechasDuplicadasYOrdena() {
        val desordenado = """[{"date":"2026-10-01","usd":870.5,"eur":980.1},{"date":"2026-10-30","usd":889.2,"eur":992.8},
            {"date":"2026-10-01","usd":870.5,"eur":980.1}]"""
        assertEquals(
            listOf("2026-10-30", "2026-10-01"),
            historial("/bcv/2026/list.json" to desordenado).pedir("2026-10-01", "2026-10-31").fechas()
        )
    }

    @Test
    fun rangoInvalidoNoConsulta() {
        assertTrue(historial().pedir("2026-10-31", "2026-10-01") is RatesHistoryResult.Error)
        assertTrue(historial().pedir("", "2026-10-01") is RatesHistoryResult.Error)
        assertTrue(rutas.isEmpty())
    }

    private fun tasas(json: String) = Gson().fromJson(json, DolarVzlaExchangeRateResponse::class.java).toTasasBcv()

    @Test
    fun tasaActualValida() {
        val json = """{"current":{"date":"2026-12-22","usd":948.4638,"eur":1015.2071976},
            "previous":{"date":"2026-12-21","usd":947.4028,"eur":1011.44722928},
            "changePercentage":{"usd":0.11199038043797585,"eur":0.37174142270146143}}"""
        val tasas = tasas(json)!!
        assertEquals(TasasBcv(948.4638f, 947.4028f, 1015.2071976f, 1011.44722928f, "2026-12-22"), tasas)
        assertEquals(0.11199f, (tasas.usd - tasas.usdPrev) / tasas.usdPrev * 100f, 0.001f)
        assertEquals(0.37174f, (tasas.eur - tasas.eurPrev) / tasas.eurPrev * 100f, 0.001f)
    }

    @Test
    fun tasaActualIncompletaOInvalidaSeDescarta() {
        listOf(
            "{}",
            """{"previous":{"date":"2026-12-21","usd":947.4,"eur":1011.4}}""",
            """{"current":{"date":"2026-12-22","usd":948.4}}""",
            """{"current":{"usd":948.4,"eur":1015.2}}""",
            """{"current":{"date":"2026-12-22","usd":0,"eur":1015.2}}""",
            """{"current":{"date":"2026-12-22","usd":948.4,"eur":-1}}"""
        ).forEach { assertNull(it, tasas(it)) }
    }

    @Test
    fun sinTasaAnteriorConservaLaActual() {
        assertEquals(
            TasasBcv(948.5f, 0f, 1015.5f, 0f, "2026-12-22"),
            tasas("""{"current":{"date":"2026-12-22","usd":948.5,"eur":1015.5}}""")
        )
    }
}
