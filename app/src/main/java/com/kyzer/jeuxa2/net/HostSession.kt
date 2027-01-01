package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Opening
import com.kyzer.jeuxa2.core.Saves
import com.kyzer.jeuxa2.core.TurnClock
import com.kyzer.jeuxa2.core.TwoPlayerGame
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Côté hôte : détient la partie, valide les coups et diffuse à chacun sa vue.
 * L'hôte est celui qui invite. Dans une partie reprise, il garde la place qu'il y avait, même si l'autre l'avait lancée.
 * Tout l'état est manipulé sur un seul thread ([exec]), donc sans verrou.
 */
class HostSession(
    private val def: GameDef,
    private val me: Identity,
    /** Partie à reprendre (voir [Saves]), ou null pour une nouvelle. */
    saved: JSONObject?,
    /** Temps par tour, 0 = sans limite. Une partie reprise garde son réglage. */
    turnMs: Long = 0,
    /** Points à atteindre ; idem, une partie reprise garde le sien. */
    private val target: Int = def.defaultTarget,
    /** Où l'invité peut venir directement ; null pour ne parler que par [receive]. */
    port: Int? = Protocol.GAME_PORT,
    /** Joueur invité ; s'il est connu, personne d'autre ne peut prendre sa place. */
    invited: Peer? = null,
    /** Mon adresse sur le réseau local, proposée à un invité arrivé par le serveur ; null si je n'y suis pas. */
    private val address: () -> String? = { null },
    /** Date de la partie que celle-ci remplace : la nouvelle doit être plus récente, même si une horloge retarde. */
    after: Long = 0,
    private val onState: (SessionState) -> Unit,
    /** Appelé à chaque coup, avec la partie à garder (voir [Saves]). */
    private val onSave: (JSONObject) -> Unit,
) : Session {

    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "jeux-hote").apply { isDaemon = true } }
    @Volatile private var server: ServerSocket? = port?.let {
        try {
            ServerSocket(it)
        } catch (_: IOException) {
            ServerSocket(0) // Port habituel occupé : on en prend un libre.
        }
    }

    // Une partie illisible, d'une ancienne version par exemple, laisse la place à une nouvelle.
    private val resumed = saved?.takeIf { Saves.seatOf(it, me.id) >= 0 }
        ?.let { s -> runCatching { def.restore(s.getJSONObject("state")) }.getOrNull()?.let { s to it } }

    /** Rempli dès l'arrivée de l'invité, ou d'emblée pour une partie reprise. */
    private var game: TwoPlayerGame? = resumed?.second

    /** Ma place dans la partie, et celle de l'invité. */
    private val mySeat = resumed?.let { Saves.seatOf(it.first, me.id) } ?: 0
    private val guestSeat = 1 - mySeat
    private var guestId: String? = resumed?.let { Saves.otherOf(it.first, me.id) } ?: invited?.id
    private var guestName: String = invited?.name ?: ""
    private var guestAvatar: String = invited?.avatar ?: ""

    /** Dernière partie gardée, et son contenu, pour ne la renvoyer que si elle a changé. */
    private var kept: JSONObject? = resumed?.first
    private var keptState: String? = resumed?.second?.save()?.toString()
    private var rev = resumed?.first?.optLong("rev") ?: 0
    private var playedAt = maxOf(after, resumed?.first?.optLong("at") ?: 0)
    @Volatile private var guest: Link? = null

    /** Vrai quand l'invité est relié sans passer par le serveur. */
    val isDirect get() = guest is LineConnection

    /** Le passage par le serveur, quand l'invité a trouvé plus court par le Wi-Fi : il peut y revenir à tout moment. */
    private var detour: Link? = null

    /** Numérote les états : en changeant de chemin, l'invité peut les recevoir dans le désordre. */
    private val series = UUID.randomUUID().toString().take(8)
    private var count = 0
    private val opening = Opening()

    /** Qui a ouvert le menu de la table, par place. */
    private val menu = booleanArrayOf(false, false)
    private val turnMs = resumed?.first?.optLong("turnMs") ?: turnMs
    private val clock = TurnClock(exec, this.turnMs) {
        // L'autre ne répond déjà plus : ce n'est pas lui qui est lent, c'est la liaison. On ne joue pas à sa place.
        if (guest != null && silence() > Protocol.QUIET_MS / 2) quiet = true else game?.playForTimeout()
        publish()
    }

    /** Dernier signe de l'autre téléphone, et s'il est resté muet trop longtemps. */
    private var heardAt = System.nanoTime()
    private var quiet = false
    private fun silence() = (System.nanoTime() - heardAt) / 1_000_000

    /** Port où l'invité me retrouve, le même après une mise en veille ; 0 en ligne. */
    val port: Int = server?.localPort ?: 0
    @Volatile private var stopped = false
    private var asleep = false
    private var pulse: ScheduledFuture<*>? = null

    init {
        server?.let(::listen)
        run {
            startPulse()
            publish()
        }
    }

    private fun listen(on: ServerSocket) = Thread({ acceptLoop(on) }, "jeux-accueil").apply { isDaemon = true }.start()

    private fun startPulse() {
        pulse?.cancel(false)
        pulse = exec.scheduleWithFixedDelay({ beat() }, Protocol.BEAT_MS, Protocol.BEAT_MS, TimeUnit.MILLISECONDS)
    }

    override fun setAsleep(asleep: Boolean) = run {
        if (this.asleep == asleep) return@run
        this.asleep = asleep
        if (asleep) {
            pulse?.cancel(false)
            closeServer()
            val old = guest
            guest = null
            detour = null
            menu[guestSeat] = false
            old?.close()
            publish()
        } else {
            startPulse()
            if (port > 0) reopen()
        }
    }

    /** Écoute de nouveau au même endroit : l'invité y revient tout seul. */
    private fun reopen() {
        if (asleep || stopped || server?.isClosed == false) return
        try {
            val again = ServerSocket(port)
            server = again
            if (stopped) again.close() else listen(again)
        } catch (_: IOException) {
            // Port pas encore libéré : on réessaie.
            exec.schedule({ reopen() }, 1, TimeUnit.SECONDS)
        }
    }

    private fun closeServer() {
        try {
            server?.close()
        } catch (_: IOException) {
        }
    }

    /** Fait signe à l'autre, et vérifie qu'il répond encore. */
    private fun beat() {
        val link = guest ?: return
        link.send(JSONObject().put("t", "beat"))
        // Le Wi-Fi ne transmet plus que dans un sens, ou plus rien : on repasse par le serveur sans attendre l'invité.
        if (link is LineConnection && detour != null && silence() > Protocol.DIRECT_QUIET_MS) return link.close()
        if (!quiet && silence() > Protocol.QUIET_MS) {
            quiet = true
            publish()
        }
    }

    override fun act(action: JSONObject) = run { play(mySeat, action) }

    override fun setMenu(open: Boolean) = run {
        menu[mySeat] = open
        publish()
    }

    override fun stop() {
        stopped = true
        run {
            guest?.sendAndClose(JSONObject().put("t", "bye"))
            guest = null
            exec.shutdown()
        }
        closeServer()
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
        if (c === detour) detour = null
        if (c !== guest) return@run
        val other = detour
        detour = null
        guest = other
        if (other == null) menu[guestSeat] = false else {
            // Le Wi-Fi a lâché : on continue par le serveur, et on le dit à l'invité, qui ne le sait peut-être pas encore.
            heardAt = System.nanoTime()
            other.send(JSONObject().put("t", "again"))
        }
        publish()
    }

    private fun handle(c: Link, m: JSONObject) {
        // Arrivé juste avant la mise en veille : il reviendra.
        if (asleep) return c.close()
        if (c !== guest) {
            when {
                m.optString("t") == "hello" -> welcome(c, m)
                // Parti par le serveur juste avant le passage au Wi-Fi : ça compte quand même.
                c === detour -> obey(m)
                else -> c.close()
            }
            return
        }
        heardAt = System.nanoTime()
        val back = quiet
        quiet = false
        // Il a perdu le fil sans que la liaison soit coupée : on lui renvoie l'état.
        if (m.optString("t") == "hello") {
            menu[guestSeat] = m.optBoolean("menu")
            publish()
            propose(c)
        } else if (!obey(m) && back) publish()
    }

    /** Un coup de l'invité, ou son menu. Faux si [m] est autre chose. */
    private fun obey(m: JSONObject): Boolean {
        when (m.optString("t")) {
            "act" -> m.optJSONObject("a")?.let { play(guestSeat, it) }
            "menu" -> {
                menu[guestSeat] = m.optBoolean("open")
                publish()
            }
            else -> return false
        }
        return true
    }

    /** Dit à l'invité arrivé par le serveur où me trouver sur le réseau local : s'il y est aussi, il viendra en direct. */
    private fun propose(c: Link) {
        if (c is LineConnection || server?.isClosed != false) return
        val ip = address() ?: return
        c.send(JSONObject().put("t", "lan").put("ip", ip).put("port", port).put("s", series))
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
        if (c !is LineConnection) detour = null else if (old != null && old !is LineConnection) detour = old
        old?.close()
        heardAt = System.nanoTime()
        quiet = false
        menu[guestSeat] = m.optBoolean("menu")
        guestId = id
        guestName = m.optString("name").take(20).ifBlank { "Invité" }
        guestAvatar = m.optString("avatar").take(20)
        if (game == null) game = def.create(target)
        val before = kept
        publish()
        // Il a toujours la même copie que moi, même s'il arrive sans qu'aucun coup n'ait été joué depuis.
        if (kept === before) before?.let { c.send(JSONObject().put("t", "keep").put("g", it)) }
        propose(c)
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
        // Le chrono s'arrête tant que l'autre joueur est déconnecté ou muet, et le temps du silence est rendu.
        val linked = guest != null && !quiet
        val wasRunning = clock.snapshot()?.running == true
        val mine = g.viewFor(mySeat)
        opening.begins(mine.optString("match"), g.turnKey)
        // Celui dont c'est le tour lit le menu : son chrono l'attend. Le menu de l'autre ne change rien.
        val reading = g.awaited.filter { menu[it] }
        clock.update(g.turnKey, run = linked && reading.isEmpty(), introMs = g.introMs + opening.extraMs(g.turnKey))
        if (!linked && wasRunning) clock.refund(silence())
        val time = clock.snapshot()
        fun reads(player: Int) = time != null && player in reading
        guest?.send(
            JSONObject().put("t", "state").put("s", series).put("n", ++count).put("game", def.id).put("host", me.name).put("avatar", me.avatar)
                .put("view", g.viewFor(guestSeat))
                .apply { time?.let { put("left", it.leftMs).put("total", it.totalMs).put("running", it.running) } }
                .put("menu", reads(mySeat))
        )
        keep(g, mine.optString("match"))
        onState(SessionState.Playing(def.id, guestName, guestAvatar, linked, mine, time, opponentInMenu = reads(guestSeat)))
    }

    /** Garde la partie après un changement, et en donne une copie à l'invité : chacun pourra la reprendre. */
    private fun keep(g: TwoPlayerGame, match: String) {
        val state = if (g.finished) null else g.save()
        if (kept != null && state?.toString() == keptState) return
        keptState = state?.toString()
        playedAt = maxOf(System.currentTimeMillis(), playedAt + 1)
        val seats = if (mySeat == 0) listOf(me.id, guestId) else listOf(guestId, me.id)
        val record = JSONObject().put("uid", match).put("game", def.id).put("seats", JSONArray(seats))
            .put("rev", ++rev).put("at", playedAt).put("turnMs", turnMs)
        state?.let { record.put("state", it) }
        kept = record
        onSave(record)
        guest?.send(JSONObject().put("t", "keep").put("g", record))
    }
}
