package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.Clock
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Ce que fait un invité quel que soit le réseau : se présenter, afficher ce que l'hôte envoie. */
abstract class GuestBase(private val me: Identity, private val onState: (SessionState) -> Unit) : Session {
    @Volatile protected var running = true
        private set
    @Volatile protected var last: SessionState.Playing? = null
        private set

    @Volatile private var menu = false
    @Volatile private var heardAt = System.nanoTime()
    private val pulse = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-signe").apply { isDaemon = true } }

    private var beats: ScheduledFuture<*>? = null

    /** App en veille : plus rien ne part ni ne se reconnecte. */
    @Volatile protected var asleep = false
        private set

    init {
        startPulse()
    }

    private fun startPulse() {
        try {
            beats = pulse.scheduleWithFixedDelay({ beat() }, Protocol.BEAT_MS, Protocol.BEAT_MS, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
            // Partie quittée.
        }
    }

    override fun setAsleep(asleep: Boolean) {
        if (this.asleep == asleep) return
        this.asleep = asleep
        beats?.cancel(false)
        if (asleep) lost() else startPulse()
    }

    /** Fait signe à l'hôte, et arrête le chrono affiché s'il ne répond plus. */
    private fun beat() {
        if (last?.connected != true) return
        send(JSONObject().put("t", "beat"))
        if (System.nanoTime() - heardAt > Protocol.QUIET_MS * 1_000_000) lost()
    }

    /** Envoie un message à l'hôte, si le canal est ouvert. */
    protected abstract fun send(message: JSONObject)
    protected abstract fun shutdown()

    override fun act(action: JSONObject) = send(JSONObject().put("t", "act").put("a", action))

    override fun setMenu(open: Boolean) {
        menu = open
        send(JSONObject().put("t", "menu").put("open", open))
    }

    override fun stop() {
        running = false
        pulse.shutdownNow()
        shutdown()
    }

    protected fun hello() = send(me.into(JSONObject().put("t", "hello").put("menu", menu)))

    protected fun lost() {
        val playing = last ?: return
        if (running && playing.connected) {
            last = playing.copy(connected = false, clock = playing.clock?.paused()).also(onState)
        }
    }

    protected fun end(reason: String) {
        if (!running) return
        stop()
        onState(SessionState.Ended(reason))
    }

    fun receive(m: JSONObject) {
        if (!running) return
        heardAt = System.nanoTime()
        when (m.optString("t")) {
            // L'hôte répond à nouveau alors qu'on le croyait perdu : on lui redemande l'état.
            "beat" -> if (last?.connected == false) hello()
            "state" -> {
                val view = m.optJSONObject("view") ?: return
                val clock = m.optLong("total").takeIf { it > 0 }?.let { Clock(m.optLong("left"), it, running = m.optBoolean("running", true)) }
                last = SessionState.Playing(
                    m.optString("game"), m.optString("host").take(20), m.optString("avatar").take(20), true, view, clock,
                    opponentInMenu = m.optBoolean("menu"),
                ).also(onState)
            }
            "refuse" -> end(m.optString("why"))
            "bye" -> hostLeft()
        }
    }

    fun hostLeft() = end("${last?.opponent ?: "L'autre joueur"} a quitté la table. S'il la reprend, il t'invitera à nouveau.")
}

/** Invité sur le Wi-Fi : parle directement au téléphone de l'hôte, et s'y reconnecte seul après une coupure. */
class GuestSession(
    private val host: String,
    private val port: Int,
    me: Identity,
    /** Permet de forcer le passage par le Wi-Fi (voir Lan.wifiSocket). */
    private val newSocket: () -> Socket = { Socket() },
    onState: (SessionState) -> Unit,
) : GuestBase(me, onState) {
    @Volatile private var connection: LineConnection? = null
    private val stopped = CountDownLatch(1)

    /** Ouvert tant que l'app n'est pas en veille. */
    @Volatile private var gate = CountDownLatch(0)

    init {
        onState(SessionState.Connecting)
        Thread({ connectLoop() }, "jeux-invite").apply { isDaemon = true }.start()
    }

    override fun send(message: JSONObject) {
        connection?.send(message)
    }

    override fun shutdown() {
        stopped.countDown()
        gate.countDown()
        connection?.close()
    }

    override fun setAsleep(asleep: Boolean) {
        if (asleep && !this.asleep) gate = CountDownLatch(1)
        super.setAsleep(asleep)
        if (asleep) connection?.close() else gate.countDown()
    }

    private fun connectLoop() {
        var failures = 0
        while (running) {
            gate.await()
            if (!running) return
            val done = CountDownLatch(1)
            try {
                val c = LineConnection(open(), onMessage = { _, m -> receive(m) }, onClosed = { done.countDown() })
                connection = c
                c.start()
                hello()
                // stop() ou la mise en veille a pu passer pendant la connexion.
                if (!running || asleep) c.close()
                done.await()
                connection = null
                failures = 0
            } catch (_: IOException) {
                failures++
            }
            if (!running) return
            if (last == null && failures >= 3) {
                end("Impossible de joindre l'autre téléphone. Vérifiez que vous êtes sur le même Wi-Fi.")
                return
            }
            lost()
            stopped.await(1_500, TimeUnit.MILLISECONDS)
        }
    }

    private fun open(): Socket {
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

/** Invité en ligne : tout passe par le serveur, qui signale les coupures. */
class RelayGuestSession(
    me: Identity,
    private val link: Link,
    onState: (SessionState) -> Unit,
) : GuestBase(me, onState) {
    init {
        onState(SessionState.Connecting)
        hello()
    }

    override fun send(message: JSONObject) = link.send(message)
    override fun shutdown() = link.close()

    /** L'hôte, ou ma propre connexion, a disparu puis est revenu. */
    fun peerOnline(online: Boolean) = if (online) hello() else lost()
}
