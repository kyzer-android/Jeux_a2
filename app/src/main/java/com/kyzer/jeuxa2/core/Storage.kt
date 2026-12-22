package com.kyzer.jeuxa2.core

import android.content.Context
import android.util.AtomicFile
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

    /** Identifiant de ce téléphone : permet à l'hôte de reconnaître son invité. */
    val playerId: String = prefs.getString("id", null)
        ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }

    var playerName: String
        get() = prefs.getString("name", "") ?: ""
        set(value) = prefs.edit().putString("name", value).apply()

    @Synchronized
    fun savedGame(): JSONObject? = runCatching { JSONObject(saveFile.readFully().toString(Charsets.UTF_8)) }.getOrNull()

    @Synchronized
    fun saveGame(state: JSONObject?) {
        if (state == null) {
            saveFile.delete()
            return
        }
        val out = try {
            saveFile.startWrite()
        } catch (_: IOException) {
            return
        }
        try {
            out.write(state.toString().toByteArray())
            saveFile.finishWrite(out)
        } catch (_: IOException) {
            saveFile.failWrite(out)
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
