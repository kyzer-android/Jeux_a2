package com.kyzer.jeuxa2

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.Finished
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Storage
import com.kyzer.jeuxa2.ginrami.ints
import com.kyzer.jeuxa2.maj.NewVersion
import com.kyzer.jeuxa2.maj.Updater
import com.kyzer.jeuxa2.net.Discovery
import com.kyzer.jeuxa2.net.FoundGame
import com.kyzer.jeuxa2.net.GuestSession
import com.kyzer.jeuxa2.net.HostSession
import com.kyzer.jeuxa2.net.Identity
import com.kyzer.jeuxa2.net.Lan
import com.kyzer.jeuxa2.net.Protocol
import com.kyzer.jeuxa2.net.Session
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.SoloSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

sealed interface Screen {
    data object Home : Screen
    data class Lobby(val game: GameDef) : Screen
    data class Join(val game: GameDef) : Screen
    data object Session : Screen
}

/** Partie sauvegardée chez l'hôte, proposée sur le salon. */
data class Resumable(val gameId: String, val opponent: String, val data: JSONObject)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val storage = Storage(app)
    private val discovery = Discovery(app)
    val updater = Updater(app)

    val screen = MutableStateFlow<Screen>(Screen.Home)
    val session = MutableStateFlow<SessionState?>(null)
    val found = MutableStateFlow<List<FoundGame>>(emptyList())
    val playerName = MutableStateFlow(storage.playerName.ifBlank { Build.MODEL.take(20) })
    val history = MutableStateFlow(storage.history())
    val resumable = MutableStateFlow(readResumable())

    private var current: Session? = null

    // ------------------------------------------------------------ Mise à jour

    /** Appelé à chaque retour dans l'app ; jamais au milieu d'une partie. */
    fun checkUpdate() {
        if (current == null) viewModelScope.launch { updater.check() }
    }

    fun download(v: NewVersion) {
        viewModelScope.launch { updater.download(v) }
    }

    // ------------------------------------------------------------ Navigation

    fun rename(name: String) {
        playerName.value = name.take(20)
        storage.playerName = playerName.value.trim()
    }

    fun openLobby(game: GameDef) {
        discovery.stopSearch()
        resumable.value = readResumable()
        screen.value = Screen.Lobby(game)
    }

    fun openJoin(game: GameDef) {
        found.value = emptyList()
        discovery.search { found.value = it }
        screen.value = Screen.Join(game)
    }

    fun home() {
        closeSession()
        discovery.stopSearch()
        history.value = storage.history()
        resumable.value = readResumable()
        screen.value = Screen.Home
        checkUpdate()
    }

    // ------------------------------------------------------------ Parties

    private fun identity() =
        Identity(storage.playerId, playerName.value.trim().ifBlank { "Joueur" }, BuildConfig.VERSION_CODE)

    fun host(game: GameDef, resume: Resumable? = null) {
        closeSession()
        screen.value = Screen.Session
        viewModelScope.launch(Dispatchers.IO) {
            val s = runCatching {
                HostSession(game, identity(), resume?.data, onState = ::onState, onSave = storage::saveGame)
            }.getOrElse {
                onState(SessionState.Ended("Impossible d'ouvrir la partie sur ce téléphone."))
                return@launch
            }
            if (start(s)) discovery.advertise(identity().name, game.id, s.port)
        }
    }

    fun solo(game: GameDef) {
        val bot = game.bot ?: return
        closeSession()
        screen.value = Screen.Session
        start(SoloSession(game, bot, onState = ::onState))
    }

    fun join(host: String, port: Int) {
        closeSession()
        discovery.stopSearch()
        screen.value = Screen.Session
        start(GuestSession(host, port, identity(), { Lan.wifiSocket(getApplication()) }, ::onState))
    }

    /** Accepte « 192.168.1.20 » ou « 192.168.1.20:47800 ». Renvoie false si l'adresse est invalide. */
    fun joinByAddress(text: String): Boolean {
        val m = Regex("""^(\d{1,3}(?:\.\d{1,3}){3})(?::(\d{1,5}))?$""").matchEntire(text.trim()) ?: return false
        val port = m.groupValues[2].ifEmpty { "${Protocol.PORT}" }.toInt()
        if (port !in 1..65535 || m.groupValues[1].split(".").any { it.toInt() > 255 }) return false
        join(m.groupValues[1], port)
        return true
    }

    fun act(type: String, card: Int = -1) {
        current?.act(JSONObject().put("t", type).put("c", card))
    }

    @Synchronized
    private fun start(s: Session): Boolean {
        // L'utilisateur a pu revenir en arrière pendant l'ouverture.
        val wanted = screen.value is Screen.Session
        if (wanted) current = s else s.stop()
        return wanted
    }

    @Synchronized
    private fun closeSession() {
        discovery.stopAdvertising()
        current?.stop()
        current = null
        session.value = null
    }

    private fun onState(state: SessionState) {
        if (screen.value !is Screen.Session) return
        session.value = state
        if (state is SessionState.Playing && !state.solo) recordIfFinished(state)
    }

    private fun recordIfFinished(s: SessionState.Playing) {
        if (s.view.optString("phase") != "MATCH_OVER") return
        val scores = s.view.getJSONArray("scores").ints()
        val me = s.view.getInt("me")
        storage.addFinished(
            Finished(s.view.getString("match"), s.gameId, s.opponent, scores[me], scores[1 - me], System.currentTimeMillis())
        )
    }

    private fun readResumable(): Resumable? {
        val j = storage.savedGame() ?: return null
        val id = j.optString("game")
        if (Catalogue.find(id) == null) return null
        return Resumable(id, j.optString("guestName"), j)
    }

    override fun onCleared() {
        closeSession()
        discovery.stopSearch()
    }
}
