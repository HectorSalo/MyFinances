package com.skysam.hchirinos.myfinances.common.utils

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import java.util.Date

class GuardadoViewModel : ViewModel() {

    enum class Tipo { INACTIVO, GUARDANDO, COMPLETADO, ERROR }

    data class Estado(val tipo: Tipo, val mensaje: String? = null)

    private val _estado = MutableLiveData(Estado(Tipo.INACTIVO))
    val estado: LiveData<Estado> = _estado

    // Se conserva entre reintentos para reutilizar el mismo id de documento
    val fechaIngreso: Date by lazy { Date() }

    fun iniciar(): Boolean {
        val tipo = _estado.value?.tipo
        if (tipo == Tipo.GUARDANDO || tipo == Tipo.COMPLETADO) return false
        _estado.value = Estado(Tipo.GUARDANDO)
        return true
    }

    @JvmOverloads
    fun completar(mensaje: String? = null) {
        if (_estado.value?.tipo == Tipo.COMPLETADO) return
        _estado.value = Estado(Tipo.COMPLETADO, mensaje)
    }

    fun fallar(mensaje: String?) {
        if (_estado.value?.tipo == Tipo.COMPLETADO) return
        _estado.value = Estado(Tipo.ERROR, mensaje)
    }

    fun errorMostrado() {
        _estado.value = Estado(Tipo.INACTIVO)
    }
}
