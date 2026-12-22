package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.TwoPlayerGame
import org.json.JSONObject
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/**
 * Côté hôte : détient la partie, valide les coups et diffuse à chacun sa vue.
 * Tout l'état est manipulé sur un seul thread ([exec]), donc sans verrou.
 */
class HostSession(
    private val def: GameDef,
    private val me: Identity,
    saved: JSONObject?,
    port: Int = Protocol.PORT,
    private val onState: (SessionState) -> Unit,
    /** Appelé à chaque changement ; null quand il n'y a plus rien à reprendre. */
    private val onSave: (JSONObject?) -> Unit,
) : Session {

    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-hote").apply { isDaemon = true } }
    private val server: ServerSocket = try {
        ServerSocket(port)
    } catch (_: IOException) {
        ServerSocket(0) // Port habituel occupé : on en prend un libre.
    }

    // Rempli dès l'arrivée de l'invité, ou d'emblée pour une partie reprise.
    private var game: TwoPlayerGame? = saved?.let { def.restore(it.getJSONObject("state")) }
    private var guestId: String? = saved?.getString("guestId")
    private var guestName: String = saved?.getString("guestName") ?: ""
    private var guest: LineConnection? = null

    val port: Int get() = server.localPort

    init {
        exec.scheduleWithFixedDelay({ guest?.send(PING) }, Protocol.PING_MS, Protocol.PING_MS, TimeUnit.MILLISECONDS)
        Thread({ acceptLoop() }, "jeux-accueil").apply { isDaemon = true }.start()
        run { publish() }
    }

    override fun act(action: JSONObject) = run { play(0, action) }

    override fun stop() {
        run {
            guest?.sendAndClose(JSONObject().put("t", "bye"))
            guest = null
            exec.shutdown()
        }
        try {
            server.close()
        } catch (_: IOException) {
        }
    }

    private fun run(block: () -> Unit) {
        try {
            exec.execute(block)
        } catch (_: RejectedExecutionException) {
            // Session arrêtée.
        }
    }

    private fun acceptLoop() {
        while (!server.isClosed) {
            try {
                val socket = server.accept()
                LineConnection(
                    socket,
                    onMessage = { c, m -> run { receive(c, m) } },
                    onClosed = { c -> run { if (c === guest) { guest = null; publish() } } },
                ).start()
            } catch (_: IOException) {
                // Fermeture du serveur, ou connexion avortée : la boucle retestera isClosed.
            }
        }
    }

    private fun receive(c: LineConnection, m: JSONObject) {
        if (c !== guest) {
            if (m.optString("t") == "hello") welcome(c, m) else c.close()
            return
        }
        if (m.optString("t") == "act") m.optJSONObject("a")?.let { play(1, it) }
    }

    private fun welcome(c: LineConnection, m: JSONObject) {
        val id = m.optString("id")
        val refusal = when {
            id.isEmpty() -> "Connexion invalide."
            m.optInt("v") != me.version ->
                "Vos deux téléphones n'ont pas la même version de l'app. Mettez-les à jour, puis réessayez."
            guestId != null && guestId != id -> "${me.name} a déjà une partie en cours avec $guestName."
            else -> null
        }
        if (refusal != null) {
            c.sendAndClose(JSONObject().put("t", "refuse").put("why", refusal))
            return
        }
        // Même joueur qui revient : sa nouvelle connexion remplace l'ancienne.
        val old = guest
        guest = c
        old?.close()
        guestId = id
        guestName = m.optString("name").take(20).ifBlank { "Invité" }
        if (game == null) game = def.create()
        publish()
    }

    private fun play(player: Int, action: JSONObject) {
        val g = game ?: return
        // Un refus renvoie quand même l'état, pour recaler l'écran du joueur.
        g.act(player, action)
        publish()
    }

    private fun publish() {
        val g = game
        if (g == null) {
            onState(SessionState.Waiting(server.localPort))
            return
        }
        guest?.send(
            JSONObject().put("t", "state").put("game", def.id).put("host", me.name).put("view", g.viewFor(1))
        )
        onSave(
            if (g.finished) null
            else JSONObject().put("game", def.id).put("guestId", guestId).put("guestName", guestName).put("state", g.save())
        )
        onState(SessionState.Playing(def.id, guestName, guest != null, g.viewFor(0)))
    }
}
