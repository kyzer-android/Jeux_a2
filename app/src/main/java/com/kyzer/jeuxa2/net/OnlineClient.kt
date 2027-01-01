package com.kyzer.jeuxa2.net

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Connexion au serveur, tenue tant qu'on la veut et rétablie toute seule.
 * Tous les événements arrivent sur le thread principal.
 */
class OnlineClient(private val events: Events) {
    interface Events {
        fun onInvite(invite: String, from: Peer, game: String, target: Int, resume: Boolean)
        fun onInviteEnd(invite: String)
        fun onInviteFailed(why: String)
        
        /** [saved] : pour l'hôte, la partie à reprendre, telle que le serveur la connaît. */
        fun onStart(table: String, host: Boolean, game: String, peer: Peer, saved: JSONObject?)

        /** Les parties en cours que le serveur connaît, sans leur contenu. */
        fun onGames(list: List<JSONObject>)

        /** Une partie plus avancée que celle de ce téléphone. */
        fun onSaved(g: JSONObject)
        fun onRelay(table: String, message: JSONObject)

        /** L'autre joueur, ou ma propre connexion, disparaît ou revient. */
        fun onPeer(table: String, online: Boolean)

        /** La table est fermée. [lost] : le serveur l'a oubliée, par exemple parce qu'il a redémarré. */
        fun onTableEnd(lost: Boolean)

        /** Accès à la salle audio, ou [why] s'il est refusé. */
        fun onVoice(url: String, token: String, why: String)
        fun onWelcome()
    }

    val state = MutableStateFlow<OnlineState>(OnlineState.Off)
    val players = MutableStateFlow<List<OnlinePlayer>>(emptyList())

    private val main = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).pingInterval(10, TimeUnit.SECONDS).build()
    @Volatile private var socket: WebSocket? = null
    private var url = ""
    private var password = ""
    private var me: Identity? = null

    /** Table en cours, à retrouver après une coupure. */
    var table: String? = null

    fun connect(server: String, password: String, me: Identity) {
        val same = socket != null && server == url && password == this.password && me == this.me
        if (same) return
        disconnect()
        url = server
        this.password = password
        this.me = me
        open()
    }

    fun disconnect() {
        main.removeCallbacksAndMessages(null)
        val old = socket
        socket = null
        old?.close(1000, null)
        state.value = OnlineState.Off
        players.value = emptyList()
    }

    fun send(m: JSONObject) {
        socket?.send(m.toString())
    }

    private fun open() {
        val request = try {
            Request.Builder().url("$url/ws").build()
        } catch (_: IllegalArgumentException) {
            state.value = OnlineState.Refused("L'adresse du serveur n'est pas valide.")
            return
        }
        state.value = OnlineState.Connecting
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                me?.let { webSocket.send(it.into(JSONObject().put("t", "auth").put("password", password)).toString()) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) = onMain(webSocket) {
                try {
                    handle(JSONObject(text))
                } catch (_: JSONException) {
                    // Message d'une version plus récente du serveur : ignoré.
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = onMain(webSocket) { dropped() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onMain(webSocket) { dropped() }
        })
    }

    /** Ignore ce qui vient d'une ancienne connexion. */
    private fun onMain(from: WebSocket, block: () -> Unit) {
        main.post { if (from === socket) block() }
    }

    private fun dropped() {
        socket = null
        players.value = emptyList()
        table?.let { events.onPeer(it, false) }
        if (state.value is OnlineState.Refused) return
        state.value = OnlineState.Connecting
        main.postDelayed({ if (socket == null) open() }, 2_000)
    }

    private fun handle(m: JSONObject) {
        when (m.optString("t")) {
            "welcome" -> {
                state.value = OnlineState.Connected(m.optBoolean("push"), m.optBoolean("voice"))
                table?.let { send(JSONObject().put("t", "rejoin").put("table", it)) }
                events.onWelcome()
            }
            "refused" -> state.value = OnlineState.Refused(m.optString("why"))
            "players" -> {
                val a = m.getJSONArray("list")
                players.value = List(a.length()) { a.getJSONObject(it) }.mapNotNull { p ->
                    p.peer()?.let { OnlinePlayer(it, p.optBoolean("online"), p.optBoolean("playing"), p.optBoolean("reachable")) }
                }
            }
            "invite" -> m.getJSONObject("from").peer()?.let { events.onInvite(m.getString("invite"), it, m.optString("game"), m.optInt("target"), m.optBoolean("resume")) }
            "invite-end" -> events.onInviteEnd(m.getString("invite"))
            "invite-failed" -> events.onInviteFailed(m.optString("why"))
            "start" -> {
                val id = m.getString("table")
                table = id
                m.getJSONObject("peer").peer()?.let { events.onStart(id, m.optString("role") == "host", m.optString("game"), it, m.optJSONObject("saved")) }
            }
            "games" -> {
                val a = m.getJSONArray("list")
                events.onGames(List(a.length()) { a.getJSONObject(it) })
            }
            "save" -> events.onSaved(m.getJSONObject("g"))
            "relay" -> if (m.optString("table") == table) events.onRelay(m.getString("table"), m.getJSONObject("m"))
            "peer" -> if (m.optString("table") == table) events.onPeer(m.getString("table"), m.optBoolean("online"))
            "voice" -> if (m.optString("table") == table) events.onVoice(m.optString("url"), m.optString("token"), m.optString("why"))
            "table-end" -> {
                table = null
                events.onTableEnd(m.optBoolean("lost"))
            }
        }
    }

    /** Canal vers l'autre joueur d'une table, au travers du serveur. */
    inner class Relay(private val id: String) : Link {
        override fun send(message: JSONObject) =
            this@OnlineClient.send(JSONObject().put("t", "relay").put("table", id).put("m", message))

        override fun sendAndClose(message: JSONObject) {
            send(message)
            close()
        }

        /** Rien à couper ici : la table se ferme en la quittant (voir AppViewModel.closeSession). */
        override fun close() = Unit
    }
}
