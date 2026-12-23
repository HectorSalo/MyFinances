package com.skysam.hchirinos.myfinances.homeModule.interactor

import com.google.firebase.Timestamp
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.common.utils.TipoPresupuesto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Calendar
import java.util.Date

class CierreAnualTest {
    private val year = 2027

    private fun fecha(year: Int, month: Int, day: Int): Date =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, 10, 30, 0) }.time

    private fun partes(date: Any?): List<Int> = Calendar.getInstance().apply { time = date as Date }
        .let { listOf(it[Calendar.YEAR], it[Calendar.MONTH] + 1, it[Calendar.DAY_OF_MONTH]) }

    private fun recurrente(vararg cambios: Pair<String, Any?>): Map<String, Any?> = mapOf<String, Any?>(
        Constants.BD_CONCEPTO to "Alquiler",
        Constants.BD_MONTO to 150.75,
        Constants.BD_DOLAR to true,
        Constants.BD_FECHA_INCIAL to Timestamp(fecha(2026, 1, 15)),
        Constants.BD_FECHA_FINAL to Timestamp(fecha(2026, 12, 31)),
        Constants.BD_DURACION_FRECUENCIA to 1L,
        Constants.BD_TIPO_FRECUENCIA to "Meses",
        Constants.BD_MES_ACTIVO to true
    ) + cambios

    private fun fijo(dia: Int, vararg campos: Pair<String, Any?>): Map<String, Any?> = mapOf<String, Any?>(
        Constants.BD_CONCEPTO to "Registro",
        Constants.BD_MONTO to 99.99,
        Constants.BD_DOLAR to true,
        Constants.BD_FECHA_INGRESO to Timestamp(fecha(2026, 5, dia))
    ) + campos

    private fun plan(vararg docs: Map<String, Any?>, recurrente: Boolean, extra: Map<String, Any?> = emptyMap()) =
        CierreAnual.planificar(docs.mapIndexed { i, d -> "doc$i" to d }, recurrente, extra, year)

    @Test
    fun ahorrosPrestamosYDeudasSeCopianSinAlterarNingunCampo() {
        val ahorro = fijo(1, Constants.BD_CAPITAL to true, Constants.BD_ORIGEN to "Banco")
        val sinClasificar = fijo(2, Constants.BD_ORIGEN to null)
        val noCapital = fijo(3, Constants.BD_CAPITAL to false)
        val prestamo = fijo(4, Constants.BD_FECHA_HISTORIAL to listOf(Timestamp(fecha(2026, 6, 1))))
        val deuda = fijo(5, Constants.BD_PRESTAMISTA to "Ana", "campoDesconocido" to 7L)

        val resultado = plan(ahorro, sinClasificar, noCapital, prestamo, deuda, recurrente = false)

        assertEquals(listOf(ahorro, sinClasificar, noCapital, prestamo, deuda), resultado.registros.map { it.second })
        assertFalse(resultado.registros[1].second.containsKey(Constants.BD_CAPITAL))
        assertEquals(0, resultado.omitidos)
    }

    @Test
    fun recurrenteConservaTodoSalvoFechasYEstado() {
        val gasto = recurrente(
            Constants.BD_PAGADO to true,
            Constants.BD_TIPO_PRESUPUESTO to TipoPresupuesto.PAGO_DEUDA,
            "campoDesconocido" to "x"
        )
        val copia = plan(gasto, recurrente = true, extra = mapOf(Constants.BD_PAGADO to false)).registros.single().second

        val cambian = setOf(Constants.BD_FECHA_INCIAL, Constants.BD_FECHA_FINAL, Constants.BD_PAGADO)
        assertEquals(gasto - cambian, copia - cambian)
        assertEquals(false, copia[Constants.BD_PAGADO])
        assertEquals(listOf(2027, 1, 15), partes(copia[Constants.BD_FECHA_INCIAL]))
        assertEquals(listOf(2027, 12, 31), partes(copia[Constants.BD_FECHA_FINAL]))
    }

    @Test
    fun ingresoEnBolivaresConservaMonedaEImporte() {
        val copia = plan(recurrente(Constants.BD_DOLAR to false, Constants.BD_MONTO to 123456.78), recurrente = true)
            .registros.single().second
        assertEquals(false, copia[Constants.BD_DOLAR])
        assertEquals(123456.78, copia[Constants.BD_MONTO])
        assertFalse(copia.containsKey(Constants.BD_PAGADO))
    }

    @Test
    fun soloSeTrasladanRecurrentesVigentesHastaFinDeYear() {
        val vigente = recurrente()
        val sinFin = recurrente(Constants.BD_FECHA_FINAL to null)
        val inactivo = recurrente(Constants.BD_MES_ACTIVO to false)
        val soloDiciembre = recurrente(Constants.BD_TIPO_FRECUENCIA to null, Constants.BD_DURACION_FRECUENCIA to null)
        val terminado = recurrente(Constants.BD_FECHA_FINAL to Timestamp(fecha(2026, 12, 15)))

        assertTrue(CierreAnual.seTraslada(vigente))
        assertTrue(CierreAnual.seTraslada(sinFin))
        assertTrue(CierreAnual.seTraslada(vigente - Constants.BD_MES_ACTIVO))
        listOf(inactivo, soloDiciembre, terminado).forEach { assertFalse(CierreAnual.seTraslada(it)) }
        assertEquals(0, plan(inactivo, soloDiciembre, terminado, recurrente = true).omitidos)
    }

    @Test
    fun calculaPrimeraFechaDelNuevoYearRespetandoLaFrecuencia() {
        fun calcular(inicio: Date, tipo: String, cada: Int) =
            CierreAnual.calcularFechaInicial(inicio, tipo, cada, year)?.let { partes(it) }

        assertEquals(listOf(2027, 1, 1), calcular(fecha(2026, 12, 18), "Dias", 14))
        assertEquals(listOf(2027, 1, 8), calcular(fecha(2026, 12, 25), "Semanas", 2))
        assertEquals(listOf(2027, 2, 10), calcular(fecha(2026, 2, 10), "Meses", 3))
        assertEquals(listOf(2027, 2, 28), calcular(fecha(2026, 12, 31), "Meses", 2))
        assertEquals(listOf(2027, 3, 5), calcular(fecha(2024, 3, 5), "Meses", 12))
        assertEquals(listOf(2027, 4, 9), calcular(fecha(2027, 4, 9), "Meses", 1))
    }

    @Test
    fun recurrentesSinFechaPosibleEnElYearSeInforman() {
        val bienal = recurrente(Constants.BD_FECHA_INCIAL to Timestamp(fecha(2026, 6, 1)), Constants.BD_DURACION_FRECUENCIA to 24L)
        val duracionInvalida = recurrente(Constants.BD_DURACION_FRECUENCIA to 0L)
        val tipoInvalido = recurrente(Constants.BD_TIPO_FRECUENCIA to "Quincenas")
        val sinInicio = recurrente(Constants.BD_FECHA_INCIAL to null)

        val resultado = plan(bienal, duracionInvalida, tipoInvalido, sinInicio, recurrente(), recurrente = true)
        assertEquals(4, resultado.omitidos)
        assertEquals(1, resultado.registros.size)
        assertNull(CierreAnual.prepararRecurrente(sinInicio, year))
        assertNotNull(CierreAnual.prepararRecurrente(recurrente(), year))
    }

    @Test
    fun fechasCoincidentesNoSePisanEntreSi() {
        val a = fijo(1, Constants.BD_CONCEPTO to "A")
        val b = fijo(1, Constants.BD_CONCEPTO to "B")
        val sinFecha = fijo(1) - Constants.BD_FECHA_INGRESO

        val registros = plan(a, b, sinFecha, recurrente = false).registros
        assertEquals(3, registros.map { it.first }.toSet().size)
        assertEquals("doc2", registros[2].first)
    }

    private fun cerrar(bd: MutableMap<String, Map<String, Any?>>, perfil: String) {
        val origen = "gastos/$perfil/2026-11/"
        val documentos = bd.filterKeys { it.startsWith(origen) }.map { it.key.removePrefix(origen) to it.value }
        val plan = CierreAnual.planificar(documentos, true, mapOf(Constants.BD_PAGADO to false), year)
        val escrituras = plan.registros.flatMap { (id, datos) -> (0..11).map { "gastos/$perfil/$year-$it/$id" to datos } }
        val resultado = runBlocking {
            CierreAnual.escribirPorLotes(escrituras, plan.omitidos, year) { lote -> lote.forEach { bd[it.first] = it.second } }
        }
        assertTrue(resultado.completado)
    }

    @Test
    fun repetirElCierreSobrescribeSinDuplicarNiMezclarPerfiles() {
        val bd = mutableMapOf<String, Map<String, Any?>>(
            "gastos/ana/2026-11/1" to recurrente(),
            "gastos/ana/2026-11/2" to recurrente(Constants.BD_FECHA_INCIAL to Timestamp(fecha(2026, 3, 20))),
            "gastos/ana_2/2026-11/1" to recurrente(Constants.BD_CONCEPTO to "Oficina")
        )
        val originales = bd.toMap()

        cerrar(bd, "ana")
        assertEquals(3 + 2 * 12, bd.size)
        assertTrue(bd.keys.none { it.startsWith("gastos/ana_2/2027") })

        // Un cambio en diciembre y otro en el destino: el segundo cierre vuelve a dejar los datos de diciembre
        val copia = bd.keys.first { it.startsWith("gastos/ana/2027-4/") }
        bd[copia] = mapOf(Constants.BD_CONCEPTO to "editado")
        bd["gastos/ana/2026-11/1"] = recurrente(Constants.BD_MONTO to 200.0)
        cerrar(bd, "ana")
        assertEquals(3 + 2 * 12, bd.size)
        assertEquals(12, bd.count { it.key.startsWith("gastos/ana/2027") && it.value[Constants.BD_MONTO] == 200.0 })
        assertTrue(bd.values.none { it[Constants.BD_CONCEPTO] == "editado" })

        cerrar(bd, "ana_2")
        val empresa = bd.filterKeys { it.startsWith("gastos/ana_2/2027") }
        assertEquals((0..11).map { "gastos/ana_2/2027-$it" }.toSet(), empresa.keys.map { it.substringBeforeLast('/') }.toSet())
        assertTrue(empresa.values.all { it[Constants.BD_CONCEPTO] == "Oficina" })
        assertEquals(originales["gastos/ana/2026-11/2"], bd["gastos/ana/2026-11/2"])
    }

    @Test
    fun divideEnLotesSinPerderNiRepetirEscrituras() {
        val lotes = mutableListOf<List<Int>>()
        val resultado = runBlocking { CierreAnual.escribirPorLotes((1..1001).toList(), 0, year) { lotes.add(it) } }
        assertTrue(resultado.completado)
        assertEquals(listOf(400, 400, 201), lotes.map { it.size })
        assertEquals((1..1001).toList(), lotes.flatten())
    }

    @Test
    fun unFalloParcialSeInformaYDetieneLosLotesSiguientes() {
        var intentos = 0
        fun ejecutar(falla: Int) = runBlocking {
            intentos = 0
            CierreAnual.escribirPorLotes((1..1000).toList(), 0, year) { if (++intentos == falla) throw IOException("sin red") }
        }

        val parcial = ejecutar(2)
        assertFalse(parcial.completado)
        assertTrue(parcial.mensaje, parcial.mensaje.contains("1 de 3 lotes"))
        assertEquals(2, intentos)

        val inicial = ejecutar(1)
        assertFalse(inicial.completado)
        assertTrue(inicial.mensaje, inicial.mensaje.startsWith("No se pudo copiar"))
    }

    @Test
    fun informaOmitidosYDiciembreVacio() {
        fun mensaje(escrituras: List<Int>, omitidos: Int) =
            runBlocking { CierreAnual.escribirPorLotes(escrituras, omitidos, year) {} }.also { assertTrue(it.completado) }.mensaje

        assertTrue(mensaje(emptyList(), 0).startsWith("No hay elementos"))
        assertTrue(mensaje(listOf(1), 2).contains("2 registro(s)"))
        assertEquals("Elementos copiados exitosamente", mensaje(listOf(1), 0))
    }
}
