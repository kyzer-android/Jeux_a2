package com.kyzer.jeuxa2.net

import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Côté invité : affiche ce que l'hôte envoie, et se reconnecte seul après une coupure. */
class GuestSession(
    private val host: String,
    private val port: Int,
    private val me: Identity,
    /** Permet de forcer le passage par le Wi-Fi (voir WifiSockets). */
    private val newSocket: () -> Socket = { Socket() },
    private val onState: (SessionState) -> Unit,
) : Session {

    @Volatile private var running = true
    @Volatile private var connection: LineConnection? = null
    @Volatile private var last: SessionState.Playing? = null
    private val stopped = CountDownLatch(1)

    init {
        onState(SessionState.Connecting)
        Thread({ connectLoop() }, "jeux-invite").apply { isDaemon = true }.start()
    }

    override fun act(action: JSONObject) {
        connection?.send(JSONObject().put("t", "act").put("a", action))
    }

    override fun stop() {
        running = false
        stopped.countDown()
        connection?.close()
    }

    private fun end(reason: String) {
        if (!running) return
        stop()
        onState(SessionState.Ended(reason))
    }

    private fun connectLoop() {
        var failures = 0
        while (running) {
            val done = CountDownLatch(1)
            try {
                val socket = newSocket()
                try {
                    socket.connect(InetSocketAddress(host, port), 4_000)
                } catch (e: IOException) {
                    socket.close()
                    throw e
                }
                val c = LineConnection(socket, onMessage = { _, m -> receive(m) }, onClosed = { done.countDown() })
                connection = c
                c.start()
                c.send(
                    JSONObject().put("t", "hello").put("v", me.version).put("id", me.id).put("name", me.name)
                )
                // stop() a pu passer pendant la connexion.
                if (!running) c.close()
                while (!done.await(Protocol.PING_MS, TimeUnit.MILLISECONDS)) c.send(PING)
                connection = null
                failures = 0
            } catch (_: IOException) {
                failures++
            }
            if (!running) return
            val playing = last
            if (playing == null && failures >= 3) {
                end("Impossible de joindre l'autre téléphone. Vérifiez que vous êtes sur le même Wi-Fi.")
                return
            }
            if (playing != null && playing.connected) {
                last = playing.copy(connected = false).also(onState)
            }
            stopped.await(1_500, TimeUnit.MILLISECONDS)
        }
    }

    private fun receive(m: JSONObject) {
        if (!running) return
        when (m.optString("t")) {
            "state" -> {
                val view = m.optJSONObject("view") ?: return
                last = SessionState.Playing(m.optString("game"), m.optString("host").take(20), true, view).also(onState)
            }
            "refuse" -> end(m.optString("why"))
            "bye" -> end("${last?.opponent ?: "L'hôte"} a fermé la partie. S'il la reprend, rejoins-le à nouveau.")
        }
    }
}
