package com.skysam.hchirinos.myfinances.common.utils

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

object InsetsUtils {

    @JvmStatic
    @JvmOverloads
    fun aplicar(activity: Activity, vista: View? = null, conTeclado: Boolean = false, iconosOscuros: Boolean? = null) {
        val objetivo = vista ?: activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val izquierda = objetivo.paddingLeft
        val arriba = objetivo.paddingTop
        val derecha = objetivo.paddingRight
        val abajo = objetivo.paddingBottom

        var tipos = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        if (conTeclado) tipos = tipos or WindowInsetsCompat.Type.ime()

        ViewCompat.setOnApplyWindowInsetsListener(objetivo) { view, insets ->
            val margen = insets.getInsets(tipos)
            view.setPadding(izquierda + margen.left, arriba + margen.top,
                    derecha + margen.right, abajo + margen.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(objetivo)

        if (iconosOscuros != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.isAppearanceLightStatusBars = iconosOscuros
            controller.isAppearanceLightNavigationBars = iconosOscuros
        }
    }
}
