package com.kyzer.jeuxa2.net

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Réglages du protocole local, communs à tous les téléphones. */
object Protocol {
    /** Port où un téléphone écoute quand l'app est ouverte (invitations). */
    const val NODE_PORT = 47801

    /** Port où l'hôte tient la partie. */
    const val GAME_PORT = 47800
    const val PING_MS = 4_000L

    /** Sans rien recevoir pendant ce délai, la connexion est considérée comme perdue. */
    const val SILENCE_MS = 12_000
    const val MAX_LINE = 64 * 1024

    /** Pendant une partie, chaque téléphone fait signe à l'autre à ce rythme, en local comme en ligne. */
    const val BEAT_MS = 1_000L

    /** Sans signe de l'autre pendant ce délai, le chrono s'arrête, bien avant que le réseau ne déclare la coupure. */
    const val QUIET_MS = 4_000L

    /** En direct sur le Wi-Fi, on repasse par le serveur un peu avant : la coupure ne se voit alors chez personne. */
    const val DIRECT_QUIET_MS = 2_500L

    /** Temps laissé à l'hôte pour répondre sur le Wi-Fi. */
    const val DIRECT_CONNECT_MS = 2_000

    /** Après une coupure du Wi-Fi, on attend un peu avant d'y retourner. */
    const val DIRECT_RETRY_MS = 10_000L
}

/** Un canal vers l'autre joueur : TCP sur le Wi-Fi, ou relais par le serveur. */
interface Link {
    fun send(message: JSONObject)

    /** Envoie un dernier message, puis ferme. */
    fun sendAndClose(message: JSONObject)
    fun close()
}

/** Une connexion TCP qui échange un message JSON par ligne, et vérifie seule que l'autre répond encore. */
class LineConnection(
    val socket: Socket,
    private val onMessage: (LineConnection, JSONObject) -> Unit,
    private val onClosed: (LineConnection) -> Unit,
) : Link {
    private val closed = AtomicBoolean(false)
    private val writer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-ecriture").apply { isDaemon = true } }

    fun start() {
        Thread({ readLoop() }, "jeux-lecture").apply { isDaemon = true }.start()
        writer.scheduleWithFixedDelay({ write(PING) }, Protocol.PING_MS, Protocol.PING_MS, TimeUnit.MILLISECONDS)
    }

    override fun send(message: JSONObject) {
        val line = message.toString() + "\n"
        post { write(line) }
    }

    override fun sendAndClose(message: JSONObject) {
        send(message)
        post { close() }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        writer.shutdown()
        try {
            socket.close()
        } catch (_: IOException) {
        }
        onClosed(this)
    }

    private fun post(block: () -> Unit) {
        try {
            writer.execute(block)
        } catch (_: RejectedExecutionException) {
            // Connexion déjà fermée.
        }
    }

    private fun write(line: String) {
        try {
            socket.getOutputStream().apply { write(line.toByteArray()); flush() }
        } catch (_: IOException) {
            close()
        }
    }

    private fun readLoop() {
        try {
            socket.soTimeout = Protocol.SILENCE_MS
            socket.tcpNoDelay = true
            val input = socket.getInputStream().bufferedReader()
            val line = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) break
                if (c != '\n'.code) {
                    if (line.length >= Protocol.MAX_LINE) break
                    line.append(c.toChar())
                    continue
                }
                val message = JSONObject(line.toString())
                line.setLength(0)
                if (message.optString("t") != "ping") onMessage(this, message)
            }
        } catch (_: IOException) {
        } catch (_: JSONException) {
        } finally {
            close()
        }
    }

    private companion object {
        const val PING = "{\"t\":\"ping\"}\n"
    }
}
