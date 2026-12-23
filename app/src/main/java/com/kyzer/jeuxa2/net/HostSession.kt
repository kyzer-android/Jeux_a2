package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.TurnClock
import com.kyzer.jeuxa2.core.TwoPlayerGame
import org.json.JSONObject
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Côté hôte : détient la partie, valide les coups et diffuse à chacun sa vue.
 * Tout l'état est manipulé sur un seul thread ([exec]), donc sans verrou.
 */
class HostSession(
    private val def: GameDef,
    private val me: Identity,
    saved: JSONObject?,
    /** Temps par tour, 0 = sans limite. Une partie reprise garde son réglage. */
    turnMs: Long = 0,
    /** Points à atteindre ; idem, une partie reprise garde le sien. */
    private val target: Int = def.defaultTarget,
    /** Null pour une partie en ligne : les messages arrivent alors par [receive]. */
    port: Int? = Protocol.GAME_PORT,
    /** Joueur invité ; s'il est connu, personne d'autre ne peut prendre sa place. */
    invited: Peer? = null,
    private val onState: (SessionState) -> Unit,
    /** Appelé à chaque changement ; null quand il n'y a plus rien à reprendre. */
    private val onSave: (JSONObject?) -> Unit,
) : Session {

    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-hote").apply { isDaemon = true } }
    private val server: ServerSocket? = port?.let {
        try {
            ServerSocket(it)
        } catch (_: IOException) {
            ServerSocket(0) // Port habituel occupé : on en prend un libre.
        }
    }

    // Rempli dès l'arrivée de l'invité, ou d'emblée pour une partie reprise.
    private var game: TwoPlayerGame? = saved?.let { def.restore(it.getJSONObject("state")) }
    private var guestId: String? = saved?.getString("guestId") ?: invited?.id
    private var guestName: String = saved?.getString("guestName") ?: invited?.name ?: ""
    private var guestAvatar: String = saved?.optString("guestAvatar") ?: invited?.avatar ?: ""
    private var guest: Link? = null
    private val turnMs = saved?.optLong("turnMs") ?: turnMs
    private val clock = TurnClock(exec, this.turnMs) {
        game?.playForTimeout()
        publish()
    }

    val port: Int get() = server?.localPort ?: 0

    init {
        server?.let { Thread({ acceptLoop(it) }, "jeux-accueil").apply { isDaemon = true }.start() }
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
            server?.close()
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

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            try {
                val socket = server.accept()
                LineConnection(
                    socket,
                    onMessage = { c, m -> receive(c, m) },
                    onClosed = { c -> lost(c) },
                ).start()
            } catch (_: IOException) {
                // Fermeture du serveur, ou connexion avortée : la boucle retestera isClosed.
            }
        }
    }

    /** Un message de l'autre joueur, arrivé par [c]. */
    fun receive(c: Link, m: JSONObject) = run { handle(c, m) }

    /** Le canal [c] est coupé. */
    fun lost(c: Link) = run {
        if (c === guest) {
            guest = null
            publish()
        }
    }

    private fun handle(c: Link, m: JSONObject) {
        if (c !== guest) {
            if (m.optString("t") == "hello") welcome(c, m) else c.close()
            return
        }
        if (m.optString("t") == "act") m.optJSONObject("a")?.let { play(1, it) }
    }

    private fun welcome(c: Link, m: JSONObject) {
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
        guestAvatar = m.optString("avatar").take(20)
        if (game == null) game = def.create(target)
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
            onState(SessionState.Waiting)
            return
        }
        // Le chrono s'arrête tant que l'autre joueur est déconnecté.
        clock.update(g.turnKey, run = guest != null, introMs = g.introMs)
        val time = clock.snapshot()
        guest?.send(
            JSONObject().put("t", "state").put("game", def.id).put("host", me.name).put("avatar", me.avatar)
                .put("view", g.viewFor(1))
                .apply { time?.let { put("left", it.leftMs).put("total", it.totalMs) } }
        )
        onSave(
            if (g.finished) null
            else JSONObject().put("game", def.id).put("guestId", guestId).put("guestName", guestName)
                .put("guestAvatar", guestAvatar).put("turnMs", turnMs).put("state", g.save())
        )
        onState(SessionState.Playing(def.id, guestName, guestAvatar, guest != null, g.viewFor(0), time))
    }
}
