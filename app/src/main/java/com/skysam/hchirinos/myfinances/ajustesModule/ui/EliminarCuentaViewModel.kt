package com.skysam.hchirinos.myfinances.ajustesModule.ui

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.preference.PreferenceManager
import com.bumptech.glide.Glide
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.messaging.FirebaseMessaging
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.model.SharedPreferencesBD
import com.skysam.hchirinos.myfinances.common.utils.Constants
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class EliminarCuentaViewModel(application: Application) : AndroidViewModel(application) {

    private val guardado = GuardadoViewModel()
    val estado: LiveData<GuardadoViewModel.Estado> = guardado.estado

    var errorDePassword = false
        private set

    fun iniciar(): Boolean {
        if (!guardado.iniciar()) return false
        errorDePassword = false
        return true
    }

    fun eliminarConPassword(password: String) {
        if (!iniciar()) return
        val email = FirebaseAuth.getInstance().currentUser?.email
        if (email == null) {
            autenticacionFallida()
            return
        }
        reautenticar(EmailAuthProvider.getCredential(email, password), true)
    }

    // Se llama con el guard ya tomado por iniciar() antes de abrir el selector de cuentas
    fun eliminarConGoogle(idToken: String?) {
        if (estado.value?.tipo != GuardadoViewModel.Tipo.GUARDANDO) return
        if (idToken == null) {
            autenticacionFallida()
            return
        }
        reautenticar(GoogleAuthProvider.getCredential(idToken, null), false)
    }

    fun autenticacionFallida() = fallar(R.string.eliminar_cuenta_error_autenticacion)

    private fun fallar(mensaje: Int) = guardado.fallar(getApplication<Application>().getString(mensaje))

    private fun reautenticar(credential: AuthCredential, conPassword: Boolean) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            autenticacionFallida()
            return
        }
        user.reauthenticate(credential)
                .addOnSuccessListener {
                    user.getIdToken(true)
                            .addOnSuccessListener { llamarFuncion(user.uid) }
                            .addOnFailureListener { autenticacionFallida() }
                }
                .addOnFailureListener { e ->
                    if (conPassword && e is FirebaseAuthInvalidCredentialsException) {
                        errorDePassword = true
                        fallar(R.string.error_pass_code)
                    } else {
                        autenticacionFallida()
                    }
                }
    }

    private fun llamarFuncion(uid: String) {
        FirebaseFunctions.getInstance("us-central1")
                .getHttpsCallable("eliminarCuenta")
                .withTimeout(540, TimeUnit.SECONDS)
                .call(mapOf("confirmacion" to CONFIRMACION))
                .addOnSuccessListener { result ->
                    if ((result.data as? Map<*, *>)?.get("eliminada") == true) {
                        limpiar(uid)
                    } else {
                        fallar(R.string.eliminar_cuenta_error_incierto)
                    }
                }
                .addOnFailureListener { fallar(mensajeError(it)) }
    }

    private fun mensajeError(e: Exception): Int {
        return when ((e as? FirebaseFunctionsException)?.code) {
            FirebaseFunctionsException.Code.FAILED_PRECONDITION,
            FirebaseFunctionsException.Code.UNAUTHENTICATED -> R.string.eliminar_cuenta_error_reautenticar
            // El SDK también reporta INTERNAL si la conexión se corta con la función en curso
            FirebaseFunctionsException.Code.INTERNAL ->
                if (e.cause is IOException) R.string.eliminar_cuenta_error_incierto
                else R.string.eliminar_cuenta_error_incompleta
            FirebaseFunctionsException.Code.NOT_FOUND,
            FirebaseFunctionsException.Code.UNIMPLEMENTED -> R.string.eliminar_cuenta_error_no_disponible
            else -> R.string.eliminar_cuenta_error_incierto
        }
    }

    private fun limpiar(uid: String) {
        val context: Context = getApplication<Application>().applicationContext

        runCatching {
            FirebaseMessaging.getInstance().unsubscribeFromTopic(Constants.PREFERENCE_NOTIFICATION_MAIN_TOPIC)
        }
        runCatching { FirebaseMessaging.getInstance().deleteToken() }
        runCatching { GoogleSignIn.getClient(context, GoogleSignInOptions.DEFAULT_SIGN_IN).signOut() }
        for (nombre in listOf(uid, "${uid}_2")) {
            runCatching { context.getSharedPreferences(nombre, Context.MODE_PRIVATE).edit(commit = true) { clear() } }
        }
        runCatching { PreferenceManager.getDefaultSharedPreferences(context).edit(commit = true) { clear() } }
        runCatching { thread { runCatching { Glide.get(context).clearDiskCache() } } }

        // La sesión se cierra al final: terminate() retira antes los listeners, que necesitan un usuario
        val terminado = runCatching {
            val db = FirebaseFirestore.getInstance()
            db.terminate().continueWithTask { db.clearPersistence() }
        }.getOrNull()

        if (terminado == null) cerrarSesion() else terminado.addOnCompleteListener { cerrarSesion() }
    }

    private fun cerrarSesion() {
        runCatching { SharedPreferencesBD.reiniciar() }
        runCatching { FirebaseAuth.getInstance().signOut() }
        guardado.completar()
    }

    companion object {
        const val CONFIRMACION = "ELIMINAR"
    }
}
