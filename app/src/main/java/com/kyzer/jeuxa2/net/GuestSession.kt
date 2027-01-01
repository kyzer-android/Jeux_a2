package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.Clock
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Ce que fait un invité quel que soit le réseau : se présenter, afficher ce que l'hôte envoie. */
abstract class GuestBase(
    private val me: Identity,
    /** Une copie de la partie, à garder (voir Saves). */
    private val onKeep: (JSONObject) -> Unit,
    private val onState: (SessionState) -> Unit,
) : Session {
    @Volatile protected var running = true
        private set
    @Volatile protected var last: SessionState.Playing? = null
        private set

    @Volatile private var menu = false
    @Volatile private var heardAt = System.nanoTime()
    private val pulse = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-signe").apply { isDaemon = true } }

    private var beats: ScheduledFuture<*>? = null

    /** Dernier état reçu (voir HostSession.series). */
    private var series = ""
    private var seen = 0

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
        if (System.nanoTime() - heardAt > quietMs * 1_000_000) silent()
    }

    /** Silence toléré avant [silent]. */
    protected open val quietMs get() = Protocol.QUIET_MS

    /** L'hôte ne dit plus rien. */
    protected open fun silent() = lost()

    /** Laisse à l'hôte le temps de répondre par un autre chemin. */
    protected fun patience() {
        heardAt = System.nanoTime()
    }

    protected fun later(ms: Long, block: () -> Unit) {
        try {
            pulse.schedule(block, ms, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
            // Partie quittée.
        }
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

    protected fun greeting() = me.into(JSONObject().put("t", "hello").put("menu", menu))
    protected fun hello() = send(greeting())

    @Synchronized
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

    @Synchronized
    open fun receive(m: JSONObject) {
        if (!running) return
        heardAt = System.nanoTime()
        when (m.optString("t")) {
            // L'hôte répond à nouveau alors qu'on le croyait perdu : on lui redemande l'état.
            "beat" -> if (last?.connected == false) hello()
            "state" -> {
                val view = m.optJSONObject("view") ?: return
                // Un état plus ancien, arrivé en retard par l'autre chemin.
                if (m.optString("s") == series && m.optInt("n") <= seen) return
                series = m.optString("s")
                seen = m.optInt("n")
                val clock = m.optLong("total").takeIf { it > 0 }?.let { Clock(m.optLong("left"), it, running = m.optBoolean("running", true)) }
                last = SessionState.Playing(
                    m.optString("game"), m.optString("host").take(20), m.optString("avatar").take(20), true, view, clock,
                    opponentInMenu = m.optBoolean("menu"),
                ).also(onState)
            }
            "keep" -> m.optJSONObject("g")?.let(onKeep)
            "refuse" -> end(m.optString("why"))
            "bye" -> hostLeft()
        }
    }

    fun hostLeft() = end(leftMessage(last))
}

/** Invité sur le Wi-Fi : parle directement au téléphone de l'hôte, et s'y reconnecte seul après une coupure. */
class GuestSession(
    private val host: String,
    private val port: Int,
    me: Identity,
    /** Permet de forcer le passage par le Wi-Fi (voir Lan.wifiSocket). */
    private val newSocket: () -> Socket = { Socket() },
    onKeep: (JSONObject) -> Unit = {},
    onState: (SessionState) -> Unit,
) : GuestBase(me, onKeep, onState) {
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

/**
 * Invité par le serveur. La partie commence tout de suite par lui ; si l'hôte est sur le même réseau local, elle passe
 * en direct dès qu'il y répond, et revient par le serveur si ce réseau lâche. Rien ne change à l'écran.
 */
class RelayGuestSession(
    me: Identity,
    private val link: Link,
    /** Un socket vers le réseau local, ou null si ce téléphone n'y est pas. */
    private val newSocket: () -> Socket? = { null },
    onKeep: (JSONObject) -> Unit = {},
    onState: (SessionState) -> Unit,
) : GuestBase(me, onKeep, onState) {
    /** Liaison directe ouverte ; elle ne sert qu'une fois que l'hôte y a répondu. */
    @Volatile private var near: LineConnection? = null
    @Volatile private var direct = false

    /** Où trouver l'hôte sur le réseau local, et qui il doit être. */
    private var place: JSONObject? = null
    private var trying = false
    private var notBefore = System.nanoTime()
    @Volatile private var relayUp = true

    /** Vrai quand la partie passe par le réseau local, sans le serveur. */
    val isDirect get() = direct

    init {
        onState(SessionState.Connecting)
        hello()
    }

    override fun send(message: JSONObject) = (near?.takeIf { direct } ?: link).send(message)

    override fun shutdown() {
        near?.close()
        link.close()
    }

    override fun setAsleep(asleep: Boolean) {
        super.setAsleep(asleep)
        if (asleep) near?.close()
    }

    override val quietMs get() = if (direct) Protocol.DIRECT_QUIET_MS else Protocol.QUIET_MS
    override fun silent() = near?.takeIf { direct }?.close() ?: lost()

    /** L'hôte, ou ma propre connexion au serveur, a disparu puis est revenu. Sans effet sur une partie en direct. */
    fun peerOnline(online: Boolean) {
        relayUp = online
        if (direct) return
        if (online) hello() else lost()
    }

    /** Un message arrivé par le serveur. */
    override fun receive(m: JSONObject) {
        when (m.optString("t")) {
            "lan" -> {
                synchronized(this) { place = m }
                approach()
            }
            // L'hôte ne m'entend plus en direct.
            "again" -> near?.close()
            else -> super.receive(m)
        }
    }

    /** Essaie de joindre l'hôte sur le réseau local, pendant que la partie continue par le serveur. */
    private fun approach() {
        val goal = synchronized(this) {
            val p = place ?: return
            if (!running || asleep || near != null || trying || System.nanoTime() - notBefore < 0) return
            trying = true
            p
        }
        Thread({
            val c = connect(goal)
            val kept = synchronized(this) {
                trying = false
                if (running && !asleep) near = c
                near === c
            }
            if (c != null) {
                if (kept) {
                    c.start()
                    c.send(greeting())
                } else c.close()
            }
        }, "jeux-approche").apply { isDaemon = true }.start()
    }

    private fun connect(goal: JSONObject): LineConnection? {
        val ip = goal.optString("ip")
        val port = goal.optInt("port")
        // Seulement une adresse de réseau local, écrite en chiffres.
        if (!IP.matches(ip) || port !in 1..65535) return null
        var socket: Socket? = null
        return try {
            val at = InetAddress.getByName(ip)
            if (!at.isSiteLocalAddress && !at.isLoopbackAddress) return null
            socket = newSocket() ?: return null
            socket.connect(InetSocketAddress(at, port), Protocol.DIRECT_CONNECT_MS)
            LineConnection(socket, onMessage = { c, m -> nearby(c, m, goal.optString("s")) }, onClosed = ::left)
        } catch (_: IOException) {
            socket?.close()
            null
        }
    }

    private fun nearby(c: LineConnection, m: JSONObject, host: String) {
        synchronized(this) {
            if (c !== near) return
            if (!direct) {
                // À cette adresse, ce n'est pas lui : sur un autre Wi-Fi, un autre téléphone peut avoir la même.
                if (m.optString("t") != "state" || m.optString("s") != host) {
                    place = null
                    return c.close()
                }
                direct = true
            println("chemin direct") // Branche d'essai seulement.
            }
        }
        super.receive(m)
    }

    /** La liaison directe est tombée : on reprend par le serveur, et on retentera plus tard. */
    private fun left(c: LineConnection) {
        synchronized(this) {
            if (c !== near) return
            near = null
            direct = false
            println("chemin serveur") // Branche d'essai seulement.
            if (!running || asleep) return
            notBefore = System.nanoTime() + Protocol.DIRECT_RETRY_MS * 1_000_000
        }
        patience()
        if (relayUp) hello() else lost()
        later(Protocol.DIRECT_RETRY_MS + 100) { approach() }
    }

    private companion object {
        val IP = Regex("""\d{1,3}(\.\d{1,3}){3}""")
    }
}
