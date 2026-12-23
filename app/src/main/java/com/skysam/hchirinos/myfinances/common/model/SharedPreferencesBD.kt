package com.skysam.hchirinos.myfinances.common.model

import android.content.Context
import android.content.SharedPreferences
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth
import com.skysam.hchirinos.myfinances.common.utils.Constants

object SharedPreferencesBD {
    var sharedPreferences: SharedPreferences? = null

    fun getInstance(context: Context): SharedPreferences {
        if (sharedPreferences == null) {
           sharedPreferences = context.getSharedPreferences(Auth.getUser()!!.uid, Context.MODE_PRIVATE)
        }
        return sharedPreferences!!
    }

    fun reiniciar() {
        sharedPreferences = null
    }

    fun getTipoBloqueo(context: Context): String {
        val bloqueo = getInstance(context).getString(Constants.PREFERENCE_TIPO_BLOQUEO, Constants.PREFERENCE_SIN_BLOQUEO)
        return bloqueo!!
    }

    fun saveCotizacion(context: Context, valorBCV: Float, valorParalelo: Float, euro: Float) {
        val editor = getInstance(context).edit()
        editor.putFloat(Constants.VALOR_COTIZACION, valorBCV)
        editor.putFloat(Constants.VALOR_COTIZACION_PARALELO, valorParalelo)
        editor.putFloat(Constants.VALOR_COTIZACION_EURO, euro)
        editor.apply()
    }

    fun saveCotizacionEuro(context: Context, euro: Float) {
        getInstance(context).edit().putFloat(Constants.VALOR_COTIZACION_EURO, euro).apply()
    }

    fun getCotizacionEuro(context: Context): Float {
        return getInstance(context).getFloat(Constants.VALOR_COTIZACION_EURO, 0f)
    }

    fun getCotizacion(context: Context): Float {
        return getInstance(context).getFloat(Constants.VALOR_COTIZACION, 1f)
    }

    fun getCotizacionParalelo(context: Context): Float {
        return getInstance(context).getFloat(Constants.VALOR_COTIZACION_PARALELO, 1f)
    }

    fun saveAccount(context: Context, account: Int) {
        val editor = getInstance(context).edit()
        editor.putInt(Constants.USER, account)
        editor.apply()
    }

    fun getAccount(context: Context): Int {
        return getInstance(context).getInt(Constants.USER, 1)
    }

    fun getFirstSubscribeMainTopic(context: Context) : Boolean {
        return getInstance(context).getBoolean(Constants.SUBSCRIBE_FIRST_NOTIFICATION_MAIN_TOPIC,false)
    }

    fun subscribeFirstMainTopicNotification(context: Context) {
        val editor = getInstance(context).edit()
        editor.putBoolean(Constants.SUBSCRIBE_FIRST_NOTIFICATION_MAIN_TOPIC, true)
        editor.apply()
    }
}