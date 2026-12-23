package com.skysam.hchirinos.myfinances.common.utils

import java.util.Calendar

object YearsUtils {
    private const val FIRST_YEAR = 2020

    @JvmStatic
    fun getYears(): List<String> {
        val lastYear = Calendar.getInstance()[Calendar.YEAR].coerceAtLeast(FIRST_YEAR) + 1
        return (FIRST_YEAR..lastYear).map { it.toString() }
    }

    @JvmStatic
    fun getPosition(years: List<String>, year: Int): Int = years.indexOf(year.toString()).coerceAtLeast(0)

    @JvmStatic
    fun getYear(years: List<String>, position: Int, defaultYear: Int): Int =
        years.getOrNull(position)?.toIntOrNull() ?: defaultYear
}
