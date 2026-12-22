package com.skysam.hchirinos.myfinances.common.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.content.ContextCompat
import java.io.File

object NotificationPermission {

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    fun debeSolicitarse(context: Context): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !marcador(context).exists()
    }

    fun marcarSolicitada(context: Context) {
        runCatching { marcador(context).createNewFile() }
    }

    // Fuera del backup (allowBackup activo): una preferencia restaurada impediría volver a pedirlo al reinstalar o cambiar de teléfono.
    private fun marcador(context: Context) = File(context.noBackupFilesDir, "post_notifications_solicitado")
}
