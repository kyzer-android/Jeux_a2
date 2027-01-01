package com.kyzer.jeuxa2.net

import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/** Un téléphone du même réseau, avec l'app ouverte. */
data class LanPlayer(val peer: Peer, val host: String, val port: Int)

/** Une invitation reçue. Répondre une seule fois. */
class LanInvitation(val from: Peer, val game: String, val target: Int, val resume: Boolean, val host: String, val port: Int, private val connection: LineConnection) {
    fun accept() = connection.sendAndClose(JSONObject().put("t", "accept"))
    fun decline(why: String = "") = connection.sendAndClose(JSONObject().put("t", "decline").put("why", why))
}

/**
 * Point de contact d'un téléphone sur le réseau local, actif tant que l'app est ouverte :
 * dit qui il est, reçoit les invitations et en envoie.
 */
class LanNode(
    private val me: () -> Identity,
    port: Int = Protocol.NODE_PORT,
    private val newSocket: () -> Socket = { Socket() },
    private val onInvitation: (LanInvitation) -> Unit,
    /** L'invitation a été annulée, ou l'autre téléphone a disparu. */
    private val onWithdrawn: (LanInvitation) -> Unit,
) {
    private val server = try {
        ServerSocket(port)
    } catch (_: IOException) {
        ServerSocket(0)
    }
    val port: Int get() = server.localPort

    init {
        Thread({ acceptLoop() }, "jeux-voisin").apply { isDaemon = true }.start()
    }

    fun close() {
        try {
            server.close()
        } catch (_: IOException) {
        }
    }

    private fun acceptLoop() {
        while (!server.isClosed) {
            try {
                val socket = server.accept()
                var invitation: LanInvitation? = null
                LineConnection(
                    socket,
                    onMessage = { c, m ->
                        when (m.optString("t")) {
                            "who" -> c.sendAndClose(me().into(JSONObject().put("t", "me").put("port", port)))
                            "invite" -> if (invitation == null) invitation = received(c, m)
                            else -> c.close()
                        }
                    },
                    onClosed = { invitation?.let(onWithdrawn) },
                ).start()
            } catch (_: IOException) {
                // Fermeture, ou connexion avortée : la boucle retestera isClosed.
            }
        }
    }

    private fun received(c: LineConnection, m: JSONObject): LanInvitation? {
        val from = m.peer()
        val host = c.socket.inetAddress?.hostAddress
        val port = m.optInt("port")
        if (from == null || host == null || port !in 1..65535) {
            c.close()
            return null
        }
        val invitation = LanInvitation(from, m.optString("game"), m.optInt("target"), m.optBoolean("resume"), host, port, c)
        if (m.optInt("v") != me().version) {
            invitation.decline("Vos deux téléphones n'ont pas la même version de l'app. Mettez-les à jour, puis réessayez.")
            return null
        }
        onInvitation(invitation)
        return invitation
    }

    /**
     * Invite [to] à rejoindre la partie ouverte sur [gamePort]. [onAnswer] reçoit null si c'est oui, sinon l'explication.
     * Fermer la connexion renvoyée annule l'invitation.
     */
    fun invite(to: LanPlayer, game: String, target: Int, resume: Boolean, gamePort: Int, onAnswer: (String?) -> Unit): () -> Unit {
        var connection: LineConnection? = null
        var answered = false
        var cancelled = false
        val lock = Any()
        fun answer(why: String?) {
            synchronized(lock) {
                if (answered || cancelled) return
                answered = true
            }
            onAnswer(why)
        }
        Thread({
            try {
                val c = LineConnection(
                    connect(to.host, to.port),
                    onMessage = { c, m ->
                        when (m.optString("t")) {
                            "accept" -> answer(null)
                            "decline" -> answer(m.optString("why").ifBlank { "${to.peer.name} a refusé." })
                        }
                        c.close()
                    },
                    onClosed = { answer("${to.peer.name} n'est plus joignable.") },
                )
                synchronized(lock) { connection = c }
                c.start()
                c.send(me().into(JSONObject().put("t", "invite").put("game", game).put("target", target).put("resume", resume).put("port", gamePort)))
                if (cancelled) c.close()
            } catch (_: IOException) {
                answer("${to.peer.name} n'est plus joignable.")
            }
        }, "jeux-invitation").apply { isDaemon = true }.start()
        return {
            synchronized(lock) { cancelled = true; connection }?.close()
        }
    }

    /** Demande à une adresse saisie à la main qui s'y trouve. Bloquant ; null si personne ne répond. */
    fun probe(host: String, port: Int = Protocol.NODE_PORT): LanPlayer? = try {
        connect(host, port).use { s ->
            s.soTimeout = 4_000
            s.getOutputStream().write("{\"t\":\"who\"}\n".toByteArray())
            val m = JSONObject(s.getInputStream().bufferedReader().readLine() ?: "{}")
            m.peer()?.takeIf { it.id != me().id }?.let { LanPlayer(it, host, port) }
        }
    } catch (_: IOException) {
        null
    } catch (_: org.json.JSONException) {
        null
    }

    private fun connect(host: String, port: Int): Socket {
        val socket = newSocket()
        try {
            socket.connect(InetSocketAddress(host, port), 4_000)
        } catch (e: IOException) {
            socket.close()
            throw e
        }
        return socket
    }
}

fun JSONObject.peer(): Peer? {
    val id = optString("id").take(64)
    val name = optString("name").trim().take(20)
    return if (id.isEmpty() || name.isEmpty()) null else Peer(id, name, optString("avatar").take(20))
}
