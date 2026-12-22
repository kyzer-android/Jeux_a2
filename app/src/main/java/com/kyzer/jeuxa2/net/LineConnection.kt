package com.kyzer.jeuxa2.net

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/** Réglages du protocole, communs à l'hôte et à l'invité. */
object Protocol {
    const val PORT = 47800
    const val PING_MS = 4_000L

    /** Sans rien recevoir pendant ce délai, la connexion est considérée comme perdue. */
    const val SILENCE_MS = 12_000
    const val MAX_LINE = 64 * 1024
}

/** Une connexion TCP qui échange un message JSON par ligne. */
class LineConnection(
    private val socket: Socket,
    private val onMessage: (LineConnection, JSONObject) -> Unit,
    private val onClosed: (LineConnection) -> Unit,
) {
    private val closed = AtomicBoolean(false)
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "jeux-ecriture").apply { isDaemon = true } }

    fun start() {
        Thread({ readLoop() }, "jeux-lecture").apply { isDaemon = true }.start()
    }

    fun send(message: JSONObject) {
        val bytes = (message.toString() + "\n").toByteArray()
        try {
            writer.execute {
                try {
                    socket.getOutputStream().apply { write(bytes); flush() }
                } catch (_: IOException) {
                    close()
                }
            }
        } catch (_: RejectedExecutionException) {
            // Connexion déjà fermée.
        }
    }

    /** Envoie un dernier message, puis ferme. */
    fun sendAndClose(message: JSONObject) {
        send(message)
        try {
            writer.execute { close() }
        } catch (_: RejectedExecutionException) {
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        writer.shutdown()
        try {
            socket.close()
        } catch (_: IOException) {
        }
        onClosed(this)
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
}

val PING: JSONObject get() = JSONObject().put("t", "ping")
