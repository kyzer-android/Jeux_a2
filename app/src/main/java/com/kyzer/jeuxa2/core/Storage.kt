package com.kyzer.jeuxa2.core

import android.content.Context
import android.util.AtomicFile
import com.kyzer.jeuxa2.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/** Une partie terminée. */
data class Finished(
    val match: String,
    val gameId: String,
    val opponent: String,
    val me: Int,
    val opp: Int,
    val date: Long,
)

/** Tout ce que l'app garde sur le téléphone. */
class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("jeuxa2", Context.MODE_PRIVATE)
    private val saveFile = AtomicFile(File(context.filesDir, "partie_en_cours.json"))

    /** Parties contre le bot : un fichier par jeu. */
    private val soloDir = File(context.filesDir, "bot").apply { mkdirs() }
    private fun soloFile(gameId: String) = AtomicFile(File(soloDir, "$gameId.json"))

    /** Identifiant de ce téléphone : permet à l'hôte de reconnaître son invité. */
    val playerId: String = prefs.getString("id", null)
        ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }

    var playerName: String
        get() = prefs.getString("name", "") ?: ""
        set(value) = prefs.edit().putString("name", value).apply()

    /** Vide tant que le joueur n'a pas créé son personnage. */
    var avatar: String
        get() = prefs.getString("avatar", "") ?: ""
        set(value) = prefs.edit().putString("avatar", value).apply()

    /** Temps par tour en secondes, 0 = sans limite. */
    var turnSeconds: Int
        get() = prefs.getInt("turnSeconds", 60)
        set(value) = prefs.edit().putInt("turnSeconds", value).apply()

    /** Points pour gagner, 0 tant que rien n'a été choisi. */
    var target: Int
        get() = prefs.getInt("target", 0)
        set(value) = prefs.edit().putInt("target", value).apply()

    /** Adresse du serveur : jeu en ligne et mises à jour. */
    var serverUrl: String
        get() = prefs.getString("server", null) ?: BuildConfig.SERVER
        set(value) = prefs.edit().putString("server", value).apply()

    /** Mot de passe du jeu en ligne ; vide tant qu'il n'a pas été saisi. */
    var password: String
        get() = prefs.getString("password", "") ?: ""
        set(value) = prefs.edit().putString("password", value).apply()

    var sound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(value) = prefs.edit().putBoolean("sound", value).apply()

    var vibration: Boolean
        get() = prefs.getBoolean("vibration", true)
        set(value) = prefs.edit().putBoolean("vibration", value).apply()

    @Synchronized
    fun savedGame(): JSONObject? = read(saveFile)

    @Synchronized
    fun saveGame(state: JSONObject?) = write(saveFile, state)

    @Synchronized
    fun savedSolo(gameId: String): JSONObject? = read(soloFile(gameId))

    @Synchronized
    fun saveSolo(gameId: String, state: JSONObject?) = write(soloFile(gameId), state)

    /** Jeux qui ont une partie contre le bot à reprendre, la dernière jouée d'abord. */
    @Synchronized
    fun soloGames(): List<String> = soloDir.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.map { it.nameWithoutExtension }

    private fun read(file: AtomicFile): JSONObject? = runCatching { JSONObject(file.readFully().toString(Charsets.UTF_8)) }.getOrNull()

    private fun write(file: AtomicFile, state: JSONObject?) {
        if (state == null) {
            file.delete()
            return
        }
        val out = try {
            file.startWrite()
        } catch (_: IOException) {
            return
        }
        try {
            out.write(state.toString().toByteArray())
            file.finishWrite(out)
        } catch (_: IOException) {
            file.failWrite(out)
        }
    }

    fun history(): List<Finished> = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        List(a.length()) {
            a.getJSONObject(it).run {
                Finished(getString("match"), getString("game"), getString("name"), getInt("me"), getInt("opp"), getLong("date"))
            }
        }
    }.getOrDefault(emptyList())

    /** Ajoute une partie, sans doublon, en gardant les 100 dernières. */
    @Synchronized
    fun addFinished(f: Finished) {
        val all = history()
        if (all.any { it.match == f.match }) return
        val json = JSONArray((listOf(f) + all).take(100).map {
            JSONObject().put("match", it.match).put("game", it.gameId).put("name", it.opponent)
                .put("me", it.me).put("opp", it.opp).put("date", it.date)
        })
        prefs.edit().putString("history", json.toString()).apply()
    }
}
