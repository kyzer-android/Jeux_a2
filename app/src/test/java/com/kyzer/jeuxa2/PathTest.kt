package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.net.HostSession
import com.kyzer.jeuxa2.net.Identity
import com.kyzer.jeuxa2.net.LanPlayer
import com.kyzer.jeuxa2.net.Link
import com.kyzer.jeuxa2.net.OnlinePlayer
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.Presence
import com.kyzer.jeuxa2.net.ROBI
import com.kyzer.jeuxa2.net.RelayGuestSession
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.roster
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Le choix du chemin, Wi-Fi ou serveur, pendant une partie ; et la liste des joueurs de l'accueil. */
class PathTest {
    private val hostId = Identity("H", "Alice", "renard", 1)
    private val guestId = Identity("G", "Bob", "chat", 1)

    /** Un Wi-Fi qu'on peut couper, ou rendre muet sans que personne n'en soit averti. */
    private class Wifi {
        @Volatile var on = true
        @Volatile var mute = false

        /** Seul le sens de l'invité vers l'hôte est coupé. */
        @Volatile var deaf = false
        private val open = CopyOnWriteArrayList<Socket>()
        private val door = ServerSocket(0)
        @Volatile private var goal: SocketAddress? = null

        init {
            daemon {
                while (true) {
                    val a = door.accept()
                    val b = Socket()
                    try { b.connect(goal) } catch (_: java.io.IOException) { a.close(); continue }
                    open += a; open += b
                    daemon { pump(a, b) { mute || deaf } }
                    daemon { pump(b, a) { mute } }
                }
            }
        }

        private fun pump(from: Socket, to: Socket, lose: () -> Boolean) {
            try {
                val buffer = ByteArray(8192)
                while (true) {
                    val n = from.getInputStream().read(buffer)
                    if (n < 0) break
                    if (!lose()) to.getOutputStream().write(buffer, 0, n)
                }
            } catch (_: java.io.IOException) {
            }
            from.close(); to.close()
        }

        fun cut() { on = false; open.forEach { it.close() }; open.clear() }

        fun socket(): Socket? = if (!on) null else object : Socket() {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                goal = endpoint
                super.connect(InetSocketAddress("127.0.0.1", door.localPort), timeout)
            }
        }

        private fun daemon(block: () -> Unit) = Thread(block).apply { isDaemon = true }.start()
    }

    /** Deux téléphones reliés par le serveur, avec un peu de retard, et peut-être par le Wi-Fi. */
    private inner class Table(wifi: Wifi?, turnMs: Long = 60_000, def: com.kyzer.jeuxa2.core.GameDef = GinRamiDef, private val delay: Long = 30) {
        @Volatile var h: SessionState? = null
        @Volatile var g: SessionState? = null
        @Volatile var up = true
        @Volatile var relayed = 0
        val drops = CopyOnWriteArrayList<String>()
        private val server = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } }

        private inner class Pipe(val to: (JSONObject) -> Unit) : Link {
            override fun send(message: JSONObject) {
                val copy = JSONObject(message.toString())
                if (!up) return
                if (copy.optString("t") != "beat") relayed++
                server.schedule({ if (up) to(copy) }, delay, TimeUnit.MILLISECONDS)
            }
            override fun sendAndClose(message: JSONObject) = send(message)
            override fun close() = Unit
        }

        private fun watch(who: String, state: SessionState) {
            if ((state as? SessionState.Playing)?.connected == false) drops += who
        }

        private var toGuest: Link = Pipe { guest.receive(it) }
        val host: HostSession = HostSession(
            def, hostId, null, turnMs, def.targets.min(), 0, Peer("G", "Bob", "chat"), { if (wifi == null) null else "127.0.0.1" },
            onState = { watch("hote", it); h = it }, onSave = { },
        )
        val guest: RelayGuestSession = RelayGuestSession(guestId, Pipe { host.receive(toGuest, it) }, { wifi?.socket() }) { watch("invite", it); g = it }

        /** Le serveur perd puis retrouve l'un des téléphones : chacun en est averti. */
        fun server(online: Boolean) {
            if (!online) { up = false; host.lost(toGuest) } else up = true
            toGuest = Pipe { guest.receive(it) }
            guest.peerOnline(online)
        }

        fun waitFor(what: String, ms: Long = 10_000, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + ms
            while (!ok()) {
                check(System.currentTimeMillis() < end) { "Delai depasse : $what (direct=${guest.isDirect} coupures=$drops hote=$h invite=$g)" }
                Thread.sleep(10)
            }
        }

        fun view(s: SessionState?) = (s as? SessionState.Playing)?.view
        val linked get() = (h as? SessionState.Playing)?.connected == true && (g as? SessionState.Playing)?.connected == true

        /** Le joueur dont c'est le tour prend une carte puis en rejette une ; les deux écrans doivent suivre. */
        fun turn() {
            val mine = view(h)!!.getInt("turn") == 0
            val side = if (mine) host else guest
            fun v() = view(if (mine) h else g)!!
            val no = v().getInt("stock") to v().getString("phase")
            if (v().getString("phase") != "DISCARD") side.act(JSONObject().put("t", if (v().getString("phase") == "OFFER") "take" else "stock"))
            waitFor("carte prise apres $no") { v().getString("phase") == "DISCARD" }
            val hand = v().getJSONArray("hand")
            val taken = v().optInt("taken", -1)
            side.act(JSONObject().put("t", "discard").put("c", (0 until hand.length()).map { hand.getInt(it) }.filter { it != taken }.maxBy { it % 13 }))
            waitFor("rejet") { view(h)!!.getInt("turn") == (if (mine) 1 else 0) && view(g)!!.getInt("turn") == (if (mine) 1 else 0) }
        }

        fun stop() { guest.stop(); host.stop(); server.shutdownNow() }
    }

    @Test fun `sur le meme Wi-Fi, la partie passe en direct sans que ca se voie`() {
        val t = Table(Wifi())
        t.waitFor("debut") { t.linked }
        t.waitFor("direct") { t.guest.isDirect }
        Thread.sleep(200)
        val before = t.relayed
        repeat(3) { t.turn() }
        assertEquals("plus rien ne passe par le serveur", before, t.relayed)
        // Le serveur peut disparaître : la partie continue, sans même un clignotement.
        t.server(false)
        repeat(2) { t.turn() }
        t.server(true)
        t.turn()
        assertTrue(t.guest.isDirect)
        assertEquals(emptyList<String>(), t.drops.toList())
        t.host.stop()
        t.waitFor("fin") { t.g is SessionState.Ended }
        t.stop()
    }

    @Test fun `chacun chez soi, la partie reste sur le serveur`() {
        for (wifi in listOf(null, Wifi().apply { on = false })) {
            val t = Table(wifi)
            t.waitFor("debut") { t.linked }
            repeat(3) { t.turn() }
            assertTrue(!t.guest.isDirect)
            assertEquals(emptyList<String>(), t.drops.toList())
            t.stop()
        }
    }

    @Test fun `quitter le Wi-Fi en pleine partie, puis y revenir`() {
        val wifi = Wifi()
        val t = Table(wifi)
        t.waitFor("direct") { t.linked && t.guest.isDirect }
        t.turn()
        wifi.cut()
        t.waitFor("retour au serveur") { !t.guest.isDirect && t.linked }
        repeat(3) { t.turn() }
        wifi.on = true
        t.waitFor("de nouveau en direct", 15_000) { t.guest.isDirect }
        repeat(3) { t.turn() }
        assertTrue(t.linked)
        assertEquals(emptyList<String>(), t.drops.toList())
        t.stop()
    }

    @Test fun `un Wi-Fi qui ne transmet plus rien ne bloque pas la partie`() {
        for (oneWay in listOf(false, true)) {
            val wifi = Wifi()
            val t = Table(wifi)
            t.waitFor("direct") { t.linked && t.guest.isDirect }
            t.turn()
            if (oneWay) wifi.deaf = true else wifi.mute = true
            t.waitFor("retour au serveur, un seul sens : $oneWay", 4_500) { !t.guest.isDirect }
            wifi.on = false
            t.waitFor("lie") { t.linked }
            repeat(3) { t.turn() }
            // Personne ne doit avoir vu l'autre « déconnecté ».
            assertEquals(emptyList<String>(), t.drops.toList())
            t.stop()
        }
    }

    @Test fun `a cette adresse, un autre telephone joue une autre partie`() {
        // L'autre hôte connaît aussi Bob : il répondrait volontiers.
        val other = HostSession(GinRamiDef, Identity("X", "Eve", "ours", 1), null, 0, 150, 0, Peer("G", "Bob", "chat"), onState = { }, onSave = { })
        val t = Table(null)
        t.waitFor("debut") { t.linked }
        val g = RelayGuestSession(guestId, object : Link {
            override fun send(message: JSONObject) = Unit
            override fun sendAndClose(message: JSONObject) = Unit
            override fun close() = Unit
        }, { Socket() }) { }
        g.receive(JSONObject().put("t", "lan").put("ip", "127.0.0.1").put("port", other.port).put("s", "autre"))
        repeat(20) { Thread.sleep(50); assertTrue(!g.isDirect) }
        // Ni une adresse qui n'est pas celle d'un réseau local, ni un nom.
        for (ip in listOf("8.8.8.8", "exemple.fr", "")) g.receive(JSONObject().put("t", "lan").put("ip", ip).put("port", 80).put("s", "x"))
        g.stop(); other.stop(); t.stop()
    }

    @Test fun `un coup parti par le serveur pendant le passage au Wi-Fi compte, un etat en retard est ignore`() {
        // Le serveur est lent : ses messages arrivent bien après le passage en direct.
        val t = Table(Wifi(), delay = 700)
        t.waitFor("debut") { t.g is SessionState.Playing }
        val first = t.view(t.h)!!.getInt("turn")
        t.turnQuick(first)
        t.waitFor("direct") { t.guest.isDirect }
        t.waitFor("coup recu des deux cotes") { t.view(t.h)!!.getString("phase") == "DISCARD" && t.view(t.g)!!.getString("phase") == "DISCARD" }
        repeat(30) { Thread.sleep(50); assertEquals("DISCARD", t.view(t.g)!!.getString("phase")) }
        t.stop()
    }

    private fun Table.turnQuick(player: Int) = (if (player == 0) host else guest).act(JSONObject().put("t", "take"))

    @Test fun `mise en veille pendant une partie en direct`() {
        val t = Table(Wifi())
        t.waitFor("direct") { t.linked && t.guest.isDirect }
        for (side in listOf(t.host, t.guest)) {
            side.setAsleep(true)
            t.server(false)
            t.waitFor("veille") { !t.linked && !t.guest.isDirect }
            Thread.sleep(500)
            side.setAsleep(false)
            t.server(true)
            t.waitFor("reveil") { t.linked }
            t.waitFor("direct au reveil", 15_000) { t.guest.isDirect }
            t.turn()
        }
        t.stop()
    }

    /** Une partie entière de chaque jeu, avec un Wi-Fi qui lâche et revient pendant qu'on joue. */
    @Test fun `parties entieres avec un reseau instable`() {
        for (def in Catalogue.games.filter { it.id in listOf("awale", "othello", "ramicube") }) {
            val bot = def.bot!!
            val wifi = Wifi()
            val t = Table(wifi, turnMs = 0, def = def, delay = 5)
            t.waitFor("debut") { t.linked }
            val end = System.currentTimeMillis() + 90_000
            var moves = 0
            while (t.view(t.h)!!.getString("phase") != "MATCH_OVER") {
                check(System.currentTimeMillis() < end) { "${def.id} : bloque apres $moves coups" }
                if (++moves % 40 == 20) wifi.cut()
                if (moves % 40 == 0) wifi.on = true
                if (moves % 90 == 60) { t.server(false); t.server(true) }
                t.view(t.h)?.let { v -> bot.play(v)?.let(t.host::act) }
                t.view(t.g)?.let { v -> bot.play(v)?.let(t.guest::act) }
                Thread.sleep(25)
            }
            t.waitFor("${def.id} : fin chez l'invite") { t.view(t.g)!!.getString("phase") == "MATCH_OVER" }
            assertEquals(t.view(t.h)!!.getJSONArray("scores").toString(), t.view(t.g)!!.getJSONArray("scores").toString())
            t.stop()
        }
    }

    // ------------------------------------------------------------ Accueil

    private fun on(id: String, online: Boolean = false, playing: Boolean = false, reachable: Boolean = false) = OnlinePlayer(Peer(id, id, ""), online, playing, reachable)

    @Test fun `les joueurs de l'accueil`() {
        val near = listOf(LanPlayer(Peer("louise", "Louise", "koala"), "192.168.1.9", 47801))
        // Sans rien : le bot.
        assertEquals(listOf(ROBI.id to Presence.BOT), roster(emptyList(), emptyList(), emptyList(), emptyMap()).map { it.peer.id to it.presence })
        // Le serveur ne répond pas encore : les joueurs déjà vus, avec leurs parties en cours.
        val waiting = roster(emptyList(), listOf(Peer("shirley", "Shirley", "")), emptyList(), mapOf("shirley" to listOf("jaipur"), ROBI.id to listOf("awale")))
        assertEquals(listOf("shirley" to Presence.UNKNOWN, ROBI.id to Presence.BOT), waiting.map { it.peer.id to it.presence })
        assertEquals(listOf(listOf("jaipur"), listOf("awale")), waiting.map { it.ongoing })
        // Ceux qu'on peut inviter d'abord, puis le bot, puis ceux qu'on ne peut pas joindre.
        val all = roster(listOf(on("ferme"), on("alerte", reachable = true), on("la", online = true), on("joue", online = true, playing = true)), emptyList(), emptyList(), emptyMap())
        assertEquals(listOf("la", "joue", "alerte", ROBI.id, "ferme"), all.map { it.peer.id })
        // Trouvé sur le Wi-Fi alors que le serveur ne répond pas : une seule fiche, à jour.
        val lan = roster(emptyList(), listOf(Peer("louise", "Ancien nom", "chat")), near, emptyMap())
        assertEquals(listOf(Peer("louise", "Louise", "koala") to Presence.NEAR, ROBI to Presence.BOT), lan.map { it.peer to it.presence })
        // En ligne, le serveur a le dernier mot.
        assertEquals(Presence.ONLINE, roster(listOf(on("louise", online = true)), emptyList(), near, emptyMap()).first().presence)
    }
}
