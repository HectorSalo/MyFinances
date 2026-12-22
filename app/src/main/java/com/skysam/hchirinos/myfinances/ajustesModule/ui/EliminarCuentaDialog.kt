package com.skysam.hchirinos.myfinances.ajustesModule.ui

import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel
import com.skysam.hchirinos.myfinances.databinding.DialogEliminarCuentaBinding
import com.skysam.hchirinos.myfinances.inicioSesionModule.ui.InicSesionActivity

class EliminarCuentaDialog : DialogFragment() {

    private var _binding: DialogEliminarCuentaBinding? = null
    private val binding get() = _binding!!
    private val viewModel: EliminarCuentaViewModel by viewModels()
    private lateinit var botonEliminar: Button
    private lateinit var botonCancelar: Button

    private val usaPassword by lazy {
        FirebaseAuth.getInstance().currentUser?.providerData?.any { it.providerId == "password" } == true
    }

    private val googleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val idToken = runCatching {
            GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)?.idToken
        }.getOrNull()
        viewModel.eliminarConGoogle(idToken)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogEliminarCuentaBinding.inflate(layoutInflater)
        binding.inputPassword.visibility = if (usaPassword) View.VISIBLE else View.GONE

        val dialog = AlertDialog.Builder(requireContext())
                .setTitle(R.string.eliminar_cuenta)
                .setView(binding.root)
                .setPositiveButton(R.string.menu_eliminar, null)
                .setNegativeButton(R.string.btn_cancelar, null)
                .create()
        dialog.show()
        dialog.setCanceledOnTouchOutside(false)

        botonEliminar = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        botonCancelar = dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
        botonEliminar.setTextColor(ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(Color.GRAY, ContextCompat.getColor(requireContext(), R.color.md_red_500))
        ))
        botonEliminar.setOnClickListener { eliminar() }

        binding.etConfirmacion.doAfterTextChanged { actualizarBoton() }
        binding.etPasswordEliminar.doAfterTextChanged { binding.inputPassword.error = null }

        viewModel.estado.observe(this) { mostrarEstado(it) }
        return dialog
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun eliminar() {
        binding.tvMensaje.visibility = View.GONE
        if (usaPassword) {
            val password = binding.etPasswordEliminar.text.toString()
            if (password.isEmpty()) {
                binding.inputPassword.error = getString(R.string.error_campo_vacio)
                return
            }
            viewModel.eliminarConPassword(password)
        } else {
            if (!viewModel.iniciar()) return
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(getString(R.string.default_web_client_id))
                    .requestEmail()
                    .build()
            val client = GoogleSignIn.getClient(requireActivity(), gso)
            // Sin cerrar antes la sesión de Google no se muestra el selector de cuentas
            client.signOut().addOnCompleteListener {
                if (isAdded) googleLauncher.launch(client.signInIntent) else viewModel.autenticacionFallida()
            }
        }
    }

    private fun actualizarBoton() {
        val enCurso = viewModel.estado.value?.tipo == GuardadoViewModel.Tipo.GUARDANDO
        botonEliminar.isEnabled = !enCurso &&
                binding.etConfirmacion.text.toString() == EliminarCuentaViewModel.CONFIRMACION
    }

    private fun mostrarEstado(estado: GuardadoViewModel.Estado) {
        if (estado.tipo == GuardadoViewModel.Tipo.COMPLETADO) {
            irAlInicio()
            return
        }

        val enCurso = estado.tipo == GuardadoViewModel.Tipo.GUARDANDO
        isCancelable = !enCurso
        binding.progressEliminar.visibility = if (enCurso) View.VISIBLE else View.GONE
        binding.etConfirmacion.isEnabled = !enCurso
        binding.etPasswordEliminar.isEnabled = !enCurso
        botonCancelar.isEnabled = !enCurso
        actualizarBoton()

        if (estado.tipo == GuardadoViewModel.Tipo.ERROR) {
            if (viewModel.errorDePassword) {
                binding.inputPassword.error = estado.mensaje
            } else {
                binding.tvMensaje.text = estado.mensaje
                binding.tvMensaje.visibility = View.VISIBLE
            }
        }
    }

    private fun irAlInicio() {
        val context = requireContext().applicationContext
        Toast.makeText(context, R.string.eliminar_cuenta_exito, Toast.LENGTH_LONG).show()
        startActivity(Intent(context, InicSesionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(EXTRA_CUENTA_ELIMINADA, true))
    }

    companion object {
        const val EXTRA_CUENTA_ELIMINADA = "cuenta_eliminada"
    }
}
