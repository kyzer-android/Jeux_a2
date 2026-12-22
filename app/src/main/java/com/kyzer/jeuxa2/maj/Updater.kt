package com.kyzer.jeuxa2.maj

import android.content.Context
import android.content.Intent
import android.net.Uri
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

data class NewVersion(val code: Int, val name: String, val tag: String, val sha256: String)

sealed interface UpdateState {
    data object Checking : UpdateState

    /** À jour, ou vérification impossible (pas d'internet) : on peut jouer. */
    data object Ok : UpdateState
    data class Required(val version: NewVersion, val error: String? = null) : UpdateState
    data class Downloading(val version: NewVersion, val percent: Int) : UpdateState
    data class Ready(val version: NewVersion, val apk: File) : UpdateState
}

/**
 * Mise à jour obligatoire. Chaque publication GitHub contient l'APK et un petit
 * version.json ; si son numéro est plus grand que le nôtre, l'app reste bloquée
 * sur l'écran de mise à jour.
 */
class Updater(private val context: Context) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Checking)
    val state: StateFlow<UpdateState> = _state
    private var lastCheck = 0L

    suspend fun check() {
        val now = System.currentTimeMillis()
        // Pas de nouvelle vérification si une mise à jour est déjà en cours, ou toute récente.
        if (_state.value !is UpdateState.Checking && _state.value !is UpdateState.Ok) return
        if (now - lastCheck < RECHECK_MS) return
        lastCheck = now
        if (BuildConfig.DEBUG) {
            _state.value = UpdateState.Ok
            return
        }
        val latest = withContext(Dispatchers.IO) { fetchLatest() }
        _state.value =
            if (latest != null && latest.code > BuildConfig.VERSION_CODE) UpdateState.Required(latest) else UpdateState.Ok
    }

    private fun fetchLatest(): NewVersion? = try {
        val http = open("$RELEASES/latest/download/version.json", timeout = 4_000)
        try {
            val j = JSONObject(http.inputStream.bufferedReader().readText())
            NewVersion(j.getInt("versionCode"), j.getString("versionName"), j.getString("tag"), j.getString("sha256"))
        } finally {
            http.disconnect()
        }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    suspend fun download(v: NewVersion) {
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
        val http = open("$RELEASES/download/${v.tag}/JeuxA2.apk", timeout = 15_000)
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

    /** Ouvre l'installateur, ou d'abord le réglage qui autorise l'app à installer. */
    fun install(apk: File) {
        val intent = if (context.packageManager.canRequestPackageInstalls()) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fichiers", apk)
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        const val RELEASES = "https://github.com/${BuildConfig.REPO}/releases"
        const val RECHECK_MS = 30 * 60 * 1000L
    }
}
