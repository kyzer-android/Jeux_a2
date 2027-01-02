package com.kyzer.jeuxa2.maj

import android.Manifest
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kyzer.jeuxa2.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class NewVersion(val code: Int, val name: String, val sha256: String)

sealed interface UpdateState {
    data object Checking : UpdateState

    /** À jour, ou vérification impossible (pas d'internet) : on peut jouer. */
    data object Ok : UpdateState
    data class Required(val version: NewVersion, val error: String? = null) : UpdateState
    data class Downloading(val version: NewVersion, val percent: Int) : UpdateState
    data class Ready(val version: NewVersion, val apk: File, val installing: Boolean = false, val error: String? = null) : UpdateState
}

/**
 * Mise à jour obligatoire, comme sur App-visio : l'image du serveur contient l'APK et son
 * numéro de version. S'il est plus grand que le nôtre, l'app reste bloquée sur l'écran de
 * mise à jour. Serveur injoignable : on peut jouer.
 */
class Updater(private val context: Context, private val server: () -> String) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Checking)
    val state: StateFlow<UpdateState> = _state
    private var lastCheck = 0L

    suspend fun check() {
        val now = System.currentTimeMillis()
        // Pas de nouvelle vérification si une mise à jour est déjà en cours, ou toute récente.
        if (_state.value !is UpdateState.Checking && _state.value !is UpdateState.Ok) return
        if (now - lastCheck < RECHECK_MS) return
        lastCheck = now
        val latest = withContext(Dispatchers.IO) { fetchLatest() }
        _state.value =
            if (latest != null && latest.code > BuildConfig.VERSION_CODE) UpdateState.Required(latest) else UpdateState.Ok
    }

    private fun fetchLatest(): NewVersion? = try {
        val http = open("${server()}/api/app/version", timeout = 4_000)
        try {
            val j = JSONObject(http.inputStream.bufferedReader().readText())
            if (!j.optBoolean("available")) null
            else NewVersion(j.getInt("versionCode"), j.getString("versionName"), j.getString("sha256"))
        } finally {
            http.disconnect()
        }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    /** « Mettre à jour » : télécharge, puis ouvre aussitôt l'installation. */
    suspend fun update(v: NewVersion) {
        // L'autorisation d'abord : la demander après le téléchargement ferait revenir deux fois sur cet écran.
        if (!allowed()) return
        download(v)
        install()
    }

    /** Vrai si l'app peut installer ; sinon, ouvre le réglage d'Android qui l'y autorise. */
    private fun allowed(): Boolean {
        if (context.packageManager.canRequestPackageInstalls()) return true
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return false
    }

    private suspend fun download(v: NewVersion) {
        _state.value = UpdateState.Downloading(v, 0)
        _state.value = withContext(Dispatchers.IO) {
            try {
                UpdateState.Ready(v, fetchApk(v))
            } catch (_: IOException) {
                UpdateState.Required(v, "Le téléchargement a échoué. Vérifie ta connexion internet, puis réessaie.")
            }
        }
    }

    private fun fetchApk(v: NewVersion): File {
        val dir = File(context.cacheDir, "maj").apply { deleteRecursively(); mkdirs() }
        val apk = File(dir, "JeuxA2-${v.code}.apk")
        val sha = MessageDigest.getInstance("SHA-256")
        val http = open("${server()}/api/app/apk", timeout = 15_000)
        try {
            val total = http.contentLengthLong
            var read = 0L
            http.inputStream.use { input ->
                apk.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        sha.update(buffer, 0, n)
                        read += n
                        if (total > 0) _state.value = UpdateState.Downloading(v, (read * 100 / total).toInt())
                    }
                }
            }
        } finally {
            http.disconnect()
        }
        if (sha.digest().joinToString("") { "%02x".format(it) } != v.sha256) {
            apk.delete()
            throw IOException("Empreinte incorrecte")
        }
        return apk
    }

    private fun open(url: String, timeout: Int) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = timeout
        readTimeout = timeout
        useCaches = false
    }

    /**
     * Installe la mise à jour téléchargée, comme dans one2one et Mon Elegoo.
     *
     * La fenêtre d'installation d'Android propose « Ouvrir » à la fin : Android ferme l'app pour la
     * remplacer, et elle ne peut pas se rouvrir seule. Sans cette fenêtre, on installe quand même.
     */
    suspend fun install() {
        val ready = _state.value as? UpdateState.Ready ?: return
        if (!allowed()) return
        if (openInstaller(ready.apk)) {
            // La fenêtre peut être refermée sans rien installer : le bouton reste donc utilisable.
            _state.value = ready.copy(installing = false, error = null)
            return
        }
        _state.value = ready.copy(installing = true, error = null)
        try {
            withContext(Dispatchers.IO) { handOver(ready.apk) }
        } catch (_: IOException) {
            installEnded("Android n'a pas pu préparer l'installation. Vérifie qu'il reste de la place sur le téléphone.")
        } catch (e: SecurityException) {
            installEnded("Android a refusé l'installation : ${e.message}")
        }
    }

    /** L'installation s'est arrêtée : refusée par le joueur ([error] null) ou en échec. */
    fun installEnded(error: String?) {
        val ready = _state.value as? UpdateState.Ready ?: return
        _state.value = ready.copy(installing = false, error = error)
    }

    /**
     * Ouvre la fenêtre d'installation d'Android. Faux si elle est introuvable.
     *
     * On la désigne nommément, sans « ouvrir avec » : une autre app (App Manager par exemple) peut
     * s'être déclarée pour les APK, et ne pas savoir lire le nôtre.
     */
    private fun openInstaller(apk: File): Boolean {
        val packages = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.files", apk), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val installer = packages.queryIntentActivities(intent, PackageManager.MATCH_SYSTEM_ONLY).map { it.activityInfo.packageName }
            .firstOrNull { packages.checkPermission(Manifest.permission.INSTALL_PACKAGES, it) == PackageManager.PERMISSION_GRANTED } ?: return false
        return try {
            context.startActivity(intent.setPackage(installer))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Remet le fichier à Android sans passer par sa fenêtre. */
    private fun handOver(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            // Une fois la première mise à jour faite par l'app elle-même, Android peut ne plus demander de confirmation.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("jeux-a2", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                // Modifiable : c'est Android qui y inscrit le résultat.
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val answer = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                )
                session.commit(answer.intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        }
    }

    private companion object {
        const val RECHECK_MS = 60 * 1000L
    }
}
