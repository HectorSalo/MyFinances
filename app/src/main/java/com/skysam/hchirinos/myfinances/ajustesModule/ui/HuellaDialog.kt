package com.skysam.hchirinos.myfinances.ajustesModule.ui

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.biometric.BiometricManager
import androidx.fragment.app.DialogFragment
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.databinding.DialogHuellaSettingsBinding

class HuellaDialog: DialogFragment() {
    private  var _binding: DialogHuellaSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var buttonPositive: Button
    private lateinit var buttonNegative: Button
    private var fromPin: Boolean = false
    private var isCreatePinBackup: Boolean = false
    private var guardado: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fromPin = savedInstanceState?.getBoolean(KEY_FROM_PIN)
                ?: requireArguments().getBoolean(ARG_FROM_PIN)
        isCreatePinBackup = savedInstanceState?.getBoolean(KEY_CREATE_PIN_BACKUP) ?: false
        guardado = savedInstanceState?.getBoolean(KEY_GUARDADO) ?: false
        if (guardado) dismissAllowingStateLoss()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogHuellaSettingsBinding.inflate(layoutInflater)

        val builder = AlertDialog.Builder(requireActivity())
        builder.setView(binding.root)
                .setNegativeButton(R.string.btn_cancelar, null)

        val biometricManager = BiometricManager.from(requireContext())
        when (biometricManager.canAuthenticate()) {
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                binding.lottieAnimationView.setAnimation("huella_wrong.json")
                binding.lottieAnimationView.playAnimation()
                binding.tvInfoHuella.text = "No está disponible el bloqueo por huella en este dispositivo actualmente"
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                binding.lottieAnimationView.setAnimation("huella_wrong.json")
                binding.lottieAnimationView.playAnimation()
                binding.tvInfoHuella.text = "No tiene ninguna huella asociada a su dispositivo"
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                binding.lottieAnimationView.setAnimation("huella_wrong.json")
                binding.lottieAnimationView.playAnimation()
                binding.tvInfoHuella.text = "Este dispositivo no cuenta con lector de huella"
            }
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> {
            }
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> {
            }
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> {
            }
            BiometricManager.BIOMETRIC_SUCCESS -> {
                binding.lottieAnimationView.setAnimation("huella_init.json")
                binding.lottieAnimationView.playAnimation()
                binding.tvInfoHuella.text = "¿Desea bloquear la App con su huella?"
                builder.setPositiveButton(getString(R.string.btn_bloquear), null)
            }
            else -> {
                binding.lottieAnimationView.setAnimation("huella_init.json")
                binding.lottieAnimationView.playAnimation()
                binding.tvInfoHuella.text = "Bloqueo por huella no disponible."
            }
        }

        val dialog = builder.create()
        dialog.show()
        dialog.setCanceledOnTouchOutside(false)

        buttonNegative = dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
        buttonPositive = dialog.getButton(DialogInterface.BUTTON_POSITIVE)

        buttonNegative.setOnClickListener {
            enviarResultado(null)
            dismiss()
        }

        if (isCreatePinBackup) {
            if (fromPin) {
                layoutValidatePin()
            } else {
                layoutPinBackup()
                // Ya validó el PIN actual y está creando el nuevo
                if (requireArguments().getBoolean(ARG_FROM_PIN)) buttonPositive.text = getString(R.string.btn_guardar)
            }
        }

        buttonPositive.setOnClickListener {
            binding.inputPin.error = null
            binding.inputPin.errorIconDrawable = null
            binding.inputRepetirPin.errorIconDrawable = null
            binding.inputRepetirPin.error = null
            if (!fromPin) {
                if (isCreatePinBackup) {
                    createPinBackup()
                    return@setOnClickListener
                }
                layoutPinBackup()
            } else {
                if (isCreatePinBackup) {
                    validatePinBakcup()
                    return@setOnClickListener
                }
                layoutValidatePin()
            }
        }

        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_FROM_PIN, fromPin)
        outState.putBoolean(KEY_CREATE_PIN_BACKUP, isCreatePinBackup)
        outState.putBoolean(KEY_GUARDADO, guardado)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun enviarResultado(nuevoBloqueo: String?) {
        val result = Bundle()
        nuevoBloqueo?.let { result.putString(PinDialog.CLAVE_BLOQUEO, it) }
        requireActivity().supportFragmentManager.setFragmentResult(PinDialog.RESULTADO_BLOQUEO, result)
    }

    private fun layoutPinBackup() {
        binding.tvInfoHuella.text = getString(R.string.text_ingrese_pin_respaldo)
        binding.linearLayout.visibility = View.VISIBLE
        binding.lottieAnimationView.visibility = View.GONE
        buttonPositive.text = getString(R.string.btn_ingresar)
        isCreatePinBackup = true
    }

    private fun createPinBackup() {
        val pin: String = binding.etRegistrarPin.text.toString()
        if (pin.isEmpty()) {
            binding.inputPin.error = getString(R.string.error_campo_vacio)
            return
        }
        val pinRepetir: String = binding.etPinRepetir.text.toString()
        if (pinRepetir.isEmpty()) {
            binding.inputRepetirPin.error = getString(R.string.error_campo_vacio)
            return
        }
        if (pin != pinRepetir) {
            binding.inputRepetirPin.error = getString(R.string.error_pin_match)
            return
        }
        val imm = requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)

        val sharedPreferences = requireActivity().getSharedPreferences(Auth.uidCurrentUser(), Context.MODE_PRIVATE)
        val editor = sharedPreferences.edit()
        editor.putString(Constants.PREFERENCE_TIPO_BLOQUEO, Constants.PREFERENCE_BLOQUEO_HUELLA)
        editor.putString(Constants.PREFERENCE_PIN_ALMACENADO, pin)
        editor.apply()

        guardado = true
        enviarResultado(Constants.PREFERENCE_BLOQUEO_HUELLA)

        buttonPositive.visibility = View.GONE
        buttonNegative.visibility = View.GONE
        binding.linearLayout.visibility = View.GONE
        binding.lottieAnimationView.visibility = View.VISIBLE
        binding.lottieAnimationView.setAnimation("huella_check.json")
        binding.lottieAnimationView.playAnimation()
        binding.tvInfoHuella.text = "Guardando..."
        Handler(Looper.getMainLooper()).postDelayed({ _binding?.tvInfoHuella?.text = "¡Listo!" }, 2500)
        Handler(Looper.getMainLooper()).postDelayed({
            if (isAdded) dismissAllowingStateLoss() }, 4000)
    }

    private fun layoutValidatePin() {
        binding.tvInfoHuella.text = getString(R.string.text_ingrese_pin_actual)
        binding.linearLayout.visibility = View.VISIBLE
        binding.inputRepetirPin.visibility = View.GONE
        binding.lottieAnimationView.visibility = View.GONE
        buttonPositive.text = getString(R.string.text_validar)
        isCreatePinBackup = true
    }

    private fun validatePinBakcup() {
        val sharedPreferences = requireActivity().getSharedPreferences(Auth.uidCurrentUser(), Context.MODE_PRIVATE)
        val pinRespaldo = sharedPreferences.getString(Constants.PREFERENCE_PIN_ALMACENADO, "0000")
        val pinIngresado = binding.etRegistrarPin.text.toString()

        if (pinIngresado.isEmpty()) {
            binding.inputPin.error = getString(R.string.error_campo_vacio)
            return
        }

        if (pinIngresado == pinRespaldo) {
            binding.tvInfoHuella.text = getString(R.string.text_ingrese_pin_respaldo)
            buttonPositive.text = getString(R.string.btn_guardar)
            binding.inputRepetirPin.visibility = View.VISIBLE
            binding.etRegistrarPin.requestFocus()
            binding.etRegistrarPin.text!!.clear()
            binding.etPinRepetir.text!!.clear()
            fromPin = false
        } else {
            binding.inputPin.error = getString(R.string.error_pin_code)
        }
    }

    companion object {
        private const val ARG_FROM_PIN = "arg_from_pin"
        private const val KEY_FROM_PIN = "from_pin"
        private const val KEY_CREATE_PIN_BACKUP = "create_pin_backup"
        private const val KEY_GUARDADO = "guardado"

        fun newInstance(fromPin: Boolean) = HuellaDialog().apply {
            arguments = Bundle().apply { putBoolean(ARG_FROM_PIN, fromPin) }
        }
    }
}