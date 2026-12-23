package com.skysam.hchirinos.myfinances.listaGastosModule.ui

import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.constraintlayout.widget.Constraints
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.ViewModelProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.common.utils.ClassesCommon
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel
import com.skysam.hchirinos.myfinances.common.utils.OnClickDatePicker
import com.skysam.hchirinos.myfinances.databinding.DialogCrearEditarItemBinding
import java.text.SimpleDateFormat
import java.util.*

class CrearEditarItemDialog : DialogFragment(), OnClickDatePicker {

    private var _binding : DialogCrearEditarItemBinding? = null
    private val binding get() = _binding!!
    private val db = FirebaseFirestore.getInstance()
    private var dialog : AlertDialog? = null
    private lateinit var guardado: GuardadoViewModel
    private var fechaSelec: Date? = null
    private var fechaIngreso: Date = Date()
    private var conceptoViejo: String? = null
    private var montoViejo: Double? = null
    private var fechaViejaAproximada: Date? = null
    private var cargado = false

    private val idLista get() = requireArguments().getString(ARG_ID_LISTA)!!
    private val idItem get() = requireArguments().getString(ARG_ID_ITEM)
    private val twoPane get() = requireArguments().getBoolean(ARG_TWO_PANE)


    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogCrearEditarItemBinding.inflate(layoutInflater)
        guardado = ViewModelProvider(this)[GuardadoViewModel::class.java]
        savedInstanceState?.let { restaurar(it) }

        binding.imageButton.setOnClickListener { ClassesCommon.selectDate(requireActivity().supportFragmentManager, this) }
        ClassesCommon.restaurarSelectorFecha(requireActivity().supportFragmentManager, this)

        val builder = AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.btn_nuevo_item))
                .setView(binding.root)
                .setPositiveButton(getString(R.string.btn_guardar), null)
                .setNegativeButton(getString(R.string.btn_cancelar), null)

        dialog = builder.create()
        dialog?.show()
        dialog?.getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            binding.outlinedConcepto.error = null
            binding.outlinedMonto.error = null
            validarLista()
        }
        (fechaSelec ?: fechaViejaAproximada)?.let { mostrarFecha(it) }
        if (idItem != null && !cargado) cargarItem()

        guardado.estado.observe(this) { mostrarEstado(it) }
        return dialog as AlertDialog
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putSerializable(KEY_FECHA_SELEC, fechaSelec)
        outState.putSerializable(KEY_FECHA_INGRESO, fechaIngreso)
        outState.putString(KEY_CONCEPTO_VIEJO, conceptoViejo)
        montoViejo?.let { outState.putDouble(KEY_MONTO_VIEJO, it) }
        outState.putSerializable(KEY_FECHA_VIEJA, fechaViejaAproximada)
        outState.putBoolean(KEY_CARGADO, cargado)
    }

    private fun restaurar(state: Bundle) {
        fechaSelec = state.getSerializable(KEY_FECHA_SELEC) as Date?
        fechaIngreso = state.getSerializable(KEY_FECHA_INGRESO) as Date? ?: fechaIngreso
        conceptoViejo = state.getString(KEY_CONCEPTO_VIEJO)
        montoViejo = if (state.containsKey(KEY_MONTO_VIEJO)) state.getDouble(KEY_MONTO_VIEJO) else null
        fechaViejaAproximada = state.getSerializable(KEY_FECHA_VIEJA) as Date?
        cargado = state.getBoolean(KEY_CARGADO)
    }

    private fun mostrarEstado(estado: GuardadoViewModel.Estado) {
        when (estado.tipo) {
            GuardadoViewModel.Tipo.ERROR -> {
                Toast.makeText(context, estado.mensaje, Toast.LENGTH_SHORT).show()
                guardado.errorMostrado()
                if (idItem == null) dismiss()
            }
            GuardadoViewModel.Tipo.COMPLETADO -> finalizar(estado.mensaje)
            else -> {}
        }
    }

    private fun finalizar(mensaje: String?) {
        val activity = requireActivity()
        mensaje?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        activity.supportFragmentManager.setFragmentResult(RESULTADO_GUARDADO, Bundle())

        // Sin mensaje: el ítem se guardó pero falló el contador, solo se cierra
        if (mensaje != null && idItem == null && twoPane) {
            activity.finish()
            activity.startActivity(Intent(activity, ListaPendientesListActivity::class.java))
            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            dismiss()
        }
    }

    private fun validarLista() {
        val concepto = binding.etConcepto.text.toString()
        val monto = binding.etMonto.text.toString()

        if (concepto.isEmpty()) {
            binding.outlinedConcepto.error = getString(R.string.error_campo_vacio)
            return
        }
        if (monto.isEmpty()) {
            binding.outlinedMonto.error = getString(R.string.error_campo_vacio)
            return
        }
        val montoDouble: Double = monto.toDouble()
        if (idItem == null) guardarItem(concepto, montoDouble) else actualizarItem(concepto, montoDouble)
    }


    private fun guardarItem(concepto: String, monto: Double) {
        if (!guardado.iniciar()) return
        Toast.makeText(context, "Guardando...", Toast.LENGTH_SHORT).show()

        val docData: MutableMap<String, Any?> = HashMap()
        docData[Constants.BD_CONCEPTO] = concepto
        docData[Constants.BD_MONTO] = monto
        docData[Constants.BD_FECHA_APROXIMADA] = fechaSelec
        docData[Constants.BD_FECHA_INGRESO] = fechaIngreso

        val estadoGuardado = guardado
        val mensajeExito = getString(R.string.process_succes)
        val mensajeError = getString(R.string.error_cargar_data)
        val usuario = db.collection(Constants.BD_LISTA_GASTOS).document(Auth.uidCurrentUser())
        val lista = idLista

        usuario.collection(lista)
                .add(docData)
                .addOnSuccessListener {
                    Log.d(Constraints.TAG, "DocumentSnapshot written succesfully")
                    usuario.collection(Constants.BD_TODAS_LISTAS).document(lista)
                            .update(Constants.BD_CANTIDAD_ITEMS, FieldValue.increment(1))
                            .addOnSuccessListener {
                                Log.d(Constraints.TAG, "DocumentSnapshot successfully updated!")
                                estadoGuardado.completar(mensajeExito)
                            }
                            .addOnFailureListener { estadoGuardado.completar() }
                }
                .addOnFailureListener { e ->
                    Log.w(Constraints.TAG, "Error adding document", e)
                    estadoGuardado.fallar(mensajeError)
                }
    }

    private fun cargarItem() {
        db.collection(Constants.BD_LISTA_GASTOS).document(Auth.uidCurrentUser()).collection(idLista).document(idItem!!).get().addOnCompleteListener { task ->
            if (!isAdded || _binding == null) return@addOnCompleteListener
            if (task.isSuccessful) {
                val document = task.result
                if (document!!.exists()) {
                    cargado = true
                    conceptoViejo = document.getString(Constants.BD_CONCEPTO)
                    binding.etConcepto.setText(conceptoViejo)
                    montoViejo = document.getDouble(Constants.BD_MONTO)
                    binding.etMonto.setText("$montoViejo")
                    fechaViejaAproximada = document.getDate(Constants.BD_FECHA_APROXIMADA)
                    if (fechaSelec == null) fechaViejaAproximada?.let { mostrarFecha(it) }
                }
            } else {
                Log.d(Constraints.TAG, "get failed with ", task.exception)
                Toast.makeText(context, getString(R.string.error_cargar_data), Toast.LENGTH_SHORT).show()
                dismiss()
            }
        }
    }

    private fun actualizarItem(concepto: String, monto: Double) {
        if (!guardado.iniciar()) return
        Toast.makeText(context, "Actualizando...", Toast.LENGTH_SHORT).show()

        val item: MutableMap<String, Any> = HashMap()

        if (conceptoViejo != concepto) {
            item[Constants.BD_CONCEPTO] = concepto
        }
        if (monto != montoViejo) {
            item[Constants.BD_MONTO] = monto
        }

        if (fechaSelec != null) {
            if (fechaSelec != fechaViejaAproximada) {
                item[Constants.BD_FECHA_APROXIMADA] = fechaSelec!!
            }
        }

        val estadoGuardado = guardado
        val mensajeExito = getString(R.string.process_succes)
        val mensajeError = getString(R.string.error_cargar_data)

        db.collection(Constants.BD_LISTA_GASTOS).document(Auth.uidCurrentUser()).collection(idLista).document(idItem!!)
                .update(item)
                .addOnSuccessListener {
                    Log.d(Constraints.TAG, "DocumentSnapshot successfully updated!")
                    estadoGuardado.completar(mensajeExito)
                }
                .addOnFailureListener { e ->
                    Log.w(Constraints.TAG, "Error updating document: ${e.javaClass.simpleName}")
                    estadoGuardado.fallar(mensajeError)
                }
    }

    private fun mostrarFecha(fecha: Date) {
        binding.textViewFechaAproximada.text = SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(fecha)
    }

    override fun date(calendar: Calendar) {
        fechaSelec = calendar.time
        mostrarFecha(calendar.time)
    }

    companion object {
        const val RESULTADO_GUARDADO = "item_guardado"
        private const val ARG_ID_LISTA = "id_lista"
        private const val ARG_ID_ITEM = "id_item"
        private const val ARG_TWO_PANE = "two_pane"
        private const val KEY_FECHA_SELEC = "fecha_selec"
        private const val KEY_FECHA_INGRESO = "fecha_ingreso"
        private const val KEY_CONCEPTO_VIEJO = "concepto_viejo"
        private const val KEY_MONTO_VIEJO = "monto_viejo"
        private const val KEY_FECHA_VIEJA = "fecha_vieja"
        private const val KEY_CARGADO = "cargado"

        fun newInstance(idLista: String, idItem: String?, twoPane: Boolean) =
                CrearEditarItemDialog().apply {
                    arguments = Bundle().apply {
                        putString(ARG_ID_LISTA, idLista)
                        putString(ARG_ID_ITEM, idItem)
                        putBoolean(ARG_TWO_PANE, twoPane)
                    }
                }
    }
}
