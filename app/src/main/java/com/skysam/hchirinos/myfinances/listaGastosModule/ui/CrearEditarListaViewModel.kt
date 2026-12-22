package com.skysam.hchirinos.myfinances.listaGastosModule.ui

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.constraintlayout.widget.Constraints
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.FirebaseFirestore
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.MyFinancesApp
import com.skysam.hchirinos.myfinances.common.model.constructores.ImagenesListasConstructor
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel
import com.skysam.hchirinos.myfinances.listaGastosModule.presenter.CrearEditarListaPresenter
import com.skysam.hchirinos.myfinances.listaGastosModule.presenter.CrearEditarListaPresenterClass
import java.util.*

class CrearEditarListaViewModel : ViewModel(), CrearEditarListaView {
    private val presenter: CrearEditarListaPresenter = CrearEditarListaPresenterClass(this)
    private val guardado = GuardadoViewModel()
    val estado: LiveData<GuardadoViewModel.Estado> = guardado.estado

    private val _imagenes = MutableLiveData<MutableList<ImagenesListasConstructor>>()
    val imagenes: LiveData<MutableList<ImagenesListasConstructor>> = _imagenes
    private val _progreso = MutableLiveData(0)
    val progreso: LiveData<Int> = _progreso

    var imagen: String? = null
    var imagenVieja: String? = null
        private set
    var uriLocal: String? = null
    var nombre = ""
        private set
    var idCreado: String? = null
        private set
    var subiendo = false
        private set
    var cerrarTrasError = false
        private set

    private var idLista: String? = null
    private var iniciado = false
    private var galeriaPendiente = false
    private var cancelado = false

    init {
        presenter.getImages()
    }

    fun iniciar(idLista: String?, imagenOriginal: String?, imagenSeleccionada: String?, uri: String?, restaurado: Boolean) {
        if (iniciado) return
        iniciado = true
        this.idLista = idLista
        imagenVieja = imagenOriginal
        imagen = imagenSeleccionada
        uriLocal = uri
        galeriaPendiente = !restaurado
        _imagenes.value?.let { marcarSeleccion(it) }
    }

    // Solo la primera vez: después la opción elegida la restaura el propio diálogo
    fun consumirGaleriaPendiente(): Boolean {
        val pendiente = galeriaPendiente
        galeriaPendiente = false
        return pendiente
    }

    fun guardar(nombre: String, desdeGaleria: Boolean) {
        val tipo = estado.value?.tipo
        if (tipo == GuardadoViewModel.Tipo.GUARDANDO || tipo == GuardadoViewModel.Tipo.COMPLETADO) return
        this.nombre = nombre
        cerrarTrasError = false
        subiendo = desdeGaleria
        _progreso.value = 0
        guardado.iniciar()
        if (desdeGaleria) presenter.uploadImage(Uri.parse(uriLocal)) else escribir()
    }

    fun errorMostrado() = guardado.errorMostrado()

    private fun escribir() {
        val context = MyFinancesApp.MyFinancesAppObject.getContext()
        val coleccion = FirebaseFirestore.getInstance().collection(Constants.BD_LISTA_GASTOS)
                .document(Auth.uidCurrentUser()).collection(Constants.BD_TODAS_LISTAS)
        val id = idLista

        if (id == null) {
            Toast.makeText(context, "Guardando...", Toast.LENGTH_SHORT).show()
            val docData: MutableMap<String, Any?> = HashMap()
            docData[Constants.BD_NOMBRE] = nombre
            docData[Constants.BD_CANTIDAD_ITEMS] = 0
            docData[Constants.BD_FECHA_INGRESO] = Calendar.getInstance().time
            docData[Constants.BD_IMAGEN] = imagen

            coleccion.add(docData)
                    .addOnSuccessListener { document ->
                        idCreado = document.id
                        Log.d(Constraints.TAG, "DocumentSnapshot written succesfully")
                        guardado.completar()
                    }
                    .addOnFailureListener { e ->
                        Log.w(Constraints.TAG, "Error adding document", e)
                        subiendo = false
                        cerrarTrasError = true
                        guardado.fallar(context.getString(R.string.error_guardar_data))
                    }
        } else {
            Toast.makeText(context, "Actualizando...", Toast.LENGTH_SHORT).show()
            coleccion.document(id)
                    .update(Constants.BD_NOMBRE, nombre, Constants.BD_IMAGEN, imagen)
                    .addOnSuccessListener {
                        borrarImagenAnterior()
                        guardado.completar()
                    }
                    .addOnFailureListener {
                        subiendo = false
                        guardado.fallar(context.getString(R.string.error_guardar_data))
                    }
        }
    }

    private fun borrarImagenAnterior() {
        // Sin la lista de predefinidas no se sabe si la imagen es compartida
        val predefinidas = _imagenes.value ?: return
        if (imagenVieja != imagen && predefinidas.none { it.photoUrl == imagenVieja }) {
            presenter.deleteOldImage(imagenVieja)
        }
    }

    private fun marcarSeleccion(lista: MutableList<ImagenesListasConstructor>) {
        val seleccionada = imagen ?: return
        lista.forEach { it.isImageSelected = it.photoUrl == seleccionada }
    }

    override fun cargarImagenes(imagenes: MutableList<ImagenesListasConstructor>) {
        if (iniciado) marcarSeleccion(imagenes)
        _imagenes.value = imagenes
    }

    override fun progressUploadImage(progress: Double) {
        _progreso.value = progress.toInt()
    }

    override fun resultUploadImage(statusOk: Boolean, data: String) {
        if (cancelado) return
        if (statusOk) {
            imagen = data
            escribir()
        } else {
            subiendo = false
            guardado.fallar(data)
        }
    }

    override fun onCleared() {
        cancelado = true
    }
}
