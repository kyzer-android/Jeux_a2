package com.kyzer.jeuxa2.maj

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/** Réponses de l'installateur d'Android : demande de confirmation, puis résultat. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> confirmation(intent)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            // Android ferme l'app pour la remplacer : rien à faire.
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> onEnd?.invoke(null)
            PackageInstaller.STATUS_FAILURE_STORAGE -> onEnd?.invoke("Il n'y a pas assez de place sur le téléphone.")
            else -> onEnd?.invoke("Android a refusé l'installation : ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "raison inconnue"}")
        }
    }

    @Suppress("DEPRECATION")
    private fun confirmation(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)

    companion object {
        /** Prévient l'écran de mise à jour ; null si le joueur a simplement refusé. Appelé sur le thread principal. */
        var onEnd: ((String?) -> Unit)? = null
    }
}
