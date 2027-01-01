package com.kyzer.jeuxa2.core

import android.content.Context
import android.util.AtomicFile
import com.kyzer.jeuxa2.BuildConfig
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.peer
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

    /** Copies des parties à deux : un fichier par joueur et par jeu. L'identifiant vient d'un autre téléphone : il n'est pas mis tel quel dans un nom. */
    private val duoDir = File(context.filesDir, "parties").apply { mkdirs() }
    private fun duoFile(gameId: String, playerId: String) =
        AtomicFile(File(duoDir, "$gameId-${UUID.nameUUIDFromBytes(playerId.toByteArray())}.json"))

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

    /** Joueurs déjà vus sur le serveur : l'accueil les montre sans attendre sa réponse. */
    var knownPlayers: List<Peer>
        get() = runCatching {
            val a = JSONArray(prefs.getString("players", "[]"))
            List(a.length()) { a.getJSONObject(it) }.mapNotNull { it.peer() }
        }.getOrDefault(emptyList())
        set(value) = prefs.edit().putString(
            "players", JSONArray(value.map { JSONObject().put("id", it.id).put("name", it.name).put("avatar", it.avatar) }).toString(),
        ).apply()

    var sound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(value) = prefs.edit().putBoolean("sound", value).apply()

    var vibration: Boolean
        get() = prefs.getBoolean("vibration", true)
        set(value) = prefs.edit().putBoolean("vibration", value).apply()

    init {
        // Avant, une seule partie à deux était gardée : on la range avec les autres.
        val old = AtomicFile(File(context.filesDir, "partie_en_cours.json"))
        read(old)?.let { j -> j.optString("guestId").takeIf { it.isNotEmpty() }?.let { write(duoFile(j.optString("game"), it), j) } }
        old.delete()
        // Puis chaque téléphone n'avait que les parties qu'il avait lancées : on les met à la forme commune.
        for (file in recent(duoDir)) {
            val g = read(AtomicFile(file)) ?: continue
            if (g.has("seats")) continue
            val at = file.lastModified()
            write(AtomicFile(file), Saves.fromOld(g, playerId, at))
        }
    }

    /** La partie avec ce joueur, terminée ou non (voir [Saves]). */
    @Synchronized
    fun duo(gameId: String, other: String): JSONObject? = read(duoFile(gameId, other))

    /** Garde cette partie si elle est plus avancée que celle qu'on a. */
    @Synchronized
    fun keepDuo(g: JSONObject): Boolean {
        val other = Saves.otherOf(g, playerId) ?: return false
        val file = duoFile(g.optString("game"), other)
        if (!Saves.newer(g, read(file))) return false
        write(file, g)
        return true
    }

    /** Toutes les parties à deux, terminées comprises, la dernière jouée d'abord. */
    @Synchronized
    fun duos(): List<JSONObject> = recent(duoDir).mapNotNull { read(AtomicFile(it)) }.sortedByDescending { it.optLong("at") }

    @Synchronized
    fun savedSolo(gameId: String): JSONObject? = read(soloFile(gameId))

    @Synchronized
    fun saveSolo(gameId: String, state: JSONObject?) = write(soloFile(gameId), state)

    /** Jeux qui ont une partie contre le bot à reprendre, la dernière jouée d'abord. */
    @Synchronized
    fun soloGames(): List<String> = recent(soloDir).map { it.nameWithoutExtension }

    private fun recent(dir: File) = dir.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }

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
