package com.skysam.hchirinos.myfinances.graficosModule.ui

import android.content.res.Resources
import android.os.Bundle
import android.util.TypedValue
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.utils.ClassesCommon
import com.skysam.hchirinos.myfinances.common.utils.YearsUtils
import com.skysam.hchirinos.myfinances.databinding.FragmentPrestamosGraphBinding
import com.skysam.hchirinos.myfinances.graficosModule.presenter.PrestamosGraphPresenter
import com.skysam.hchirinos.myfinances.graficosModule.presenter.PrestamosGraphPresenterClass
import java.util.*

class PrestamosGraphFragment : Fragment(), PrestamosGraphView {

    private var _binding: FragmentPrestamosGraphBinding? = null
    private val binding get() = _binding!!
    private var primaryColor = 0
    private var yearSelected = 0
    private var montoEnero = 0f
    private var montoFebrero = 0f
    private var montoMarzo = 0f
    private var montoAbril = 0f
    private var montoMayo = 0f
    private var montoJunio = 0f
    private var montoJulio = 0f
    private var montoAgosto = 0f
    private var montoSeptiembre = 0f
    private var montoOctubre = 0f
    private var montoNoviembre = 0f
    private var montoDiciembre = 0f
    private var monthCurrent = 0
    private lateinit var prestamosGraphPresenter: PrestamosGraphPresenter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        _binding = FragmentPrestamosGraphBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        prestamosGraphPresenter = PrestamosGraphPresenterClass(this)

        val typedValue = TypedValue()
        val theme: Resources.Theme = requireContext().theme
        theme.resolveAttribute(android.R.attr.textColorPrimary, typedValue, true)
        primaryColor = ContextCompat.getColor(requireContext(), typedValue.resourceId)

        val calendar = Calendar.getInstance()
        yearSelected = calendar[Calendar.YEAR]
        monthCurrent = calendar[Calendar.MONTH]

        val listaYears = YearsUtils.getYears()
        val adapterYears = ArrayAdapter(requireContext(), R.layout.layout_spinner, listaYears)
        binding.spYear.adapter = adapterYears

        binding.spYear.setSelection(YearsUtils.getPosition(listaYears, yearSelected))

        binding.spYear.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, position: Int, p3: Long) {
                montoEnero = 0f
                montoFebrero = 0f
                montoMarzo = 0f
                montoAbril = 0f
                montoMayo = 0f
                montoJunio = 0f
                montoJulio = 0f
                montoAgosto = 0f
                montoSeptiembre = 0f
                montoOctubre = 0f
                montoNoviembre = 0f
                montoDiciembre = 0f
                binding.progressBar.visibility = View.VISIBLE
                yearSelected = YearsUtils.getYear(listaYears, position, yearSelected)
                val yearCurrent = calendar[Calendar.YEAR]
                monthCurrent = if (yearCurrent == yearSelected) calendar[Calendar.MONTH] else 11
                prestamosGraphPresenter.getMes(yearSelected, 0)
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {
            }
        }

        cargarGraficos()
    }

    private fun cargarGraficos() {
        val datos = arrayListOf(*resources.getStringArray(R.array.meses))

        val barEntries = ArrayList<BarEntry>()
        barEntries.add(BarEntry(0.0f, montoEnero))
        barEntries.add(BarEntry(1.0f, montoFebrero))
        barEntries.add(BarEntry(2.0f, montoMarzo))
        barEntries.add(BarEntry(3.0f, montoAbril))
        barEntries.add(BarEntry(4.0f, montoMayo))
        barEntries.add(BarEntry(5.0f, montoJunio))
        barEntries.add(BarEntry(6.0f, montoJulio))
        barEntries.add(BarEntry(7.0f, montoAgosto))
        barEntries.add(BarEntry(8.0f, montoSeptiembre))
        barEntries.add(BarEntry(9.0f, montoOctubre))
        barEntries.add(BarEntry(10.0f, montoNoviembre))
        barEntries.add(BarEntry(11.0f, montoDiciembre))

        val barDataSet = BarDataSet(barEntries, getString(R.string.menu_prestamos) + " ($)")
        barDataSet.color = ContextCompat.getColor(requireContext(), R.color.design_default_color_secondary)
        barDataSet.valueTextColor = primaryColor
        barDataSet.valueTextSize = 14f

        val barData = BarData(barDataSet)

        val xAxis: XAxis = binding.barCharts.xAxis
        xAxis.valueFormatter = IndexAxisValueFormatter(datos)
        xAxis.position = XAxis.XAxisPosition.TOP
        xAxis.setDrawAxisLine(false)
        xAxis.setDrawGridLines(false)
        xAxis.granularity = 1f
        xAxis.labelRotationAngle = 315f
        xAxis.textSize = 8f
        xAxis.labelCount = 12

        binding.barCharts.axisLeft.axisMinimum = 0f
        binding.barCharts.axisRight.axisMinimum = 0f
        binding.barCharts.axisLeft.textColor = primaryColor
        binding.barCharts.xAxis.textColor = primaryColor
        binding.barCharts.axisRight.textColor = primaryColor
        binding.barCharts.legend.textColor = primaryColor
        binding.barCharts.animateY(3000)
        binding.barCharts.description = null
        binding.barCharts.data = barData

        var amountTotal = 0.0
        for (i in 0..monthCurrent) {
            amountTotal += barEntries[i].y
        }
        val prom = amountTotal / (monthCurrent + 1)
        binding.tvProm.text = getString(R.string.text_prom_graphs,
                ClassesCommon.convertDoubleToString(prom))

        actualizarResumenAnual(barEntries)
    }

    private fun actualizarResumenAnual(barEntries: ArrayList<BarEntry>) {
        val mesesConsiderados = monthCurrent + 1
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val isCurrentYear = yearSelected == currentYear

        // Saldo: el último mes considerado es el saldo actual
        val saldoActual = barEntries[mesesConsiderados - 1].y.toDouble()
        val saldoInicial = barEntries[0].y.toDouble()
        val variacion = saldoActual - saldoInicial

        var mayorSaldo = 0.0
        var sumaSaldos = 0.0
        for (i in 0 until mesesConsiderados) {
            val v = barEntries[i].y.toDouble()
            sumaSaldos += v
            if (v > mayorSaldo) mayorSaldo = v
        }
        val promedio = sumaSaldos / mesesConsiderados

        val mesesRestantes = 12 - mesesConsiderados
        val tendenciaPromedio = (saldoActual - saldoInicial) / maxOf(1, mesesConsiderados - 1).toDouble()
        val tendenciaCierre = saldoActual + (tendenciaPromedio * mesesRestantes)

        val r = binding.resumenAnual

        r.tvResumenTitulo.text = getString(
            if (isCurrentYear) R.string.resumen_anual_titulo_actual
            else R.string.resumen_anual_titulo_historico
        )

        // Saldo actual / al cierre del año
        r.tvAcumulado.text = if (isCurrentYear) {
            getString(R.string.resumen_anual_prestamo_actual, ClassesCommon.convertDoubleToString(saldoActual))
        } else {
            getString(R.string.resumen_anual_prestamo_cierre, ClassesCommon.convertDoubleToString(saldoActual))
        }

        // Promedio de saldo mensual
        r.tvPromedio.text = getString(R.string.resumen_anual_promedio_saldo,
            ClassesCommon.convertDoubleToString(promedio))

        // Tendencia al cierre (solo año actual)
        if (isCurrentYear) {
            r.tvProyeccion.visibility = View.VISIBLE
            r.tvProyeccion.text = getString(R.string.resumen_anual_tendencia_cierre,
                ClassesCommon.convertDoubleToString(tendenciaCierre))
        } else {
            r.tvProyeccion.visibility = View.GONE
        }

        // Variación del año
        r.tvMesAlto.text = when {
            variacion > 0.0 -> getString(R.string.resumen_anual_variacion_positiva,
                ClassesCommon.convertDoubleToString(variacion))
            variacion < 0.0 -> getString(R.string.resumen_anual_variacion_negativa,
                ClassesCommon.convertDoubleToString(-variacion))
            else -> getString(R.string.resumen_anual_sin_variacion)
        }

        // Mayor saldo registrado
        r.tvMesesRegistro.text = getString(R.string.resumen_anual_mayor_saldo,
            ClassesCommon.convertDoubleToString(mayorSaldo))

        r.tvInsight.text = when {
            !isCurrentYear -> getString(R.string.resumen_anual_insight_historico)
            saldoActual > 0.0 -> getString(R.string.resumen_anual_insight_prestamos_tendencia,
                ClassesCommon.convertDoubleToString(tendenciaCierre))
            else -> getString(R.string.resumen_anual_insight_prestamos_vacio)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun statusMes(month: Int, statusOk: Boolean, monto: Float, message: String) {
        if (_binding != null) {
            if (month == 11) {
                if (statusOk) {
                    montoDiciembre = monto
                } else {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                }
                binding.progressBar.visibility = View.GONE
                cargarGraficos()
            } else {
                if (statusOk) {
                    when(month) {
                        0 -> montoEnero = monto
                        1 -> montoFebrero = monto
                        2 -> montoMarzo = monto
                        3 -> montoAbril = monto
                        4 -> montoMayo = monto
                        5 -> montoJunio = monto
                        6 -> montoJulio = monto
                        7 -> montoAgosto = monto
                        8 -> montoSeptiembre = monto
                        9 -> montoOctubre = monto
                        10 -> montoNoviembre = monto
                    }
                    if (month < monthCurrent) {
                        prestamosGraphPresenter.getMes(yearSelected, (month + 1))
                    } else {
                        binding.progressBar.visibility = View.GONE
                        cargarGraficos()
                    }
                } else {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                    binding.progressBar.visibility = View.GONE
                    cargarGraficos()
                }
            }
        }
    }
}