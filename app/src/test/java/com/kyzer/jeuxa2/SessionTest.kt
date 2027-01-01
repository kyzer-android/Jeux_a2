package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.ginrami.GinBot
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.net.GuestSession
import com.kyzer.jeuxa2.net.HostSession
import com.kyzer.jeuxa2.net.Identity
import com.kyzer.jeuxa2.net.LanInvitation
import com.kyzer.jeuxa2.net.LanNode
import com.kyzer.jeuxa2.net.Link
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.RelayGuestSession
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.SoloSession
import com.kyzer.jeuxa2.net.Standby
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deux "telephones" qui se parlent vraiment, par TCP sur la machine de test. */
class SessionTest {
    @Volatile private var h: SessionState? = null
    @Volatile private var g: SessionState? = null
    @Volatile private var saved: JSONObject? = null

    private val hostId = Identity("H", "Alice", "renard", 1)
    private val guestId = Identity("G", "Bob", "renard", 1)

    private fun host(port: Int = 0, from: JSONObject? = null, turnMs: Long = 0) =
        HostSession(GinRamiDef, hostId, from, turnMs, 150, port, onState = { h = it }, onSave = { saved = JSONObject(it.toString()) })

    private fun guest(port: Int, id: Identity = guestId, on: (SessionState) -> Unit = { g = it }) =
        GuestSession("127.0.0.1", port, id, onState = on)

    private fun waitFor(what: String, ms: Long = 10_000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            check(System.currentTimeMillis() < end) { "Delai depasse : $what (hote=$h invite=$g)" }
            Thread.sleep(10)
        }
    }

    private val SessionState?.view get() = (this as? SessionState.Playing)?.view
    private val SessionState?.up get() = (this as? SessionState.Playing)?.connected == true

    @Test fun `jouer, couper l'hote, reprendre`() {
        var host = host()
        val port = host.port
        waitFor("attente") { h == SessionState.Waiting }
        val guest = guest(port)
        waitFor("debut") { h.up && g.up }
        assertEquals("Bob", (h as SessionState.Playing).opponent)
        assertEquals("Alice", (g as SessionState.Playing).opponent)

        // Un coup joue par celui dont c'est le tour arrive chez les deux.
        val hostTurn = h.view!!.getInt("turn") == 0
        (if (hostTurn) host else guest).act(JSONObject().put("t", "take"))
        waitFor("coup") { h.view!!.getString("phase") == "DISCARD" && g.view!!.getString("phase") == "DISCARD" }
        val before = g.view!!.getJSONArray("hand").toString()

        // Un intrus est refuse, sans gener la partie.
        var intruder: SessionState? = null
        guest(port, Identity("X", "Eve", "renard", 1)) { intruder = it }
        waitFor("intrus") { intruder is SessionState.Ended }
        assertTrue(g.up)

        // L'hote ferme : l'invite est prevenu. Il reprend : l'invite revient, meme main.
        host.stop()
        waitFor("fermeture") { g is SessionState.Ended }
        assertNotNull(saved)
        host = host(port, saved)
        val again = guest(host.port)
        waitFor("reprise") { h.up && g.up }
        assertEquals(before, g.view!!.getJSONArray("hand").toString())
        again.stop()
        waitFor("depart invite") { !h.up }
        host.stop()
    }

    @Test fun `le meme joueur peut revenir avec une nouvelle connexion`() {
        val host = host()
        val first = guest(host.port) { }
        waitFor("premier") { h.up }
        first.stop()
        waitFor("coupure") { !h.up }
        val second = guest(host.port)
        waitFor("retour") { h.up && g.up }
        second.stop()
        host.stop()
    }

    @Test fun `versions differentes refusees`() {
        val host = host()
        guest(host.port, Identity("G", "Bob", "renard", 2))
        waitFor("refus") { g is SessionState.Ended }
        assertTrue((g as SessionState.Ended).reason.contains("version"))
        host.stop()
    }

    @Test fun `hote introuvable`() {
        guest(1)
        waitFor("abandon", 20_000) { g is SessionState.Ended }
    }

    /** Le bot joue aussi la main du joueur : une partie entiere doit aller au bout sans blocage. */
    @Test fun `partie complete contre le bot`() {
        val views = java.util.concurrent.LinkedBlockingDeque<JSONObject>()
        val solo = SoloSession(GinRamiDef, GinBot, delayMs = 0) { views += (it as SessionState.Playing).view }
        while (true) {
            val v = checkNotNull(views.poll(10, java.util.concurrent.TimeUnit.SECONDS)) { "partie bloquee" }
            if (v.getString("phase") == "MATCH_OVER") break
            GinBot.play(v)?.let(solo::act)
        }
        solo.stop()
    }

    @Test fun `le chrono joue a la place du joueur absent et attend un joueur deconnecte`() {
        val host = host(turnMs = 200)
        val guest = guest(host.port)
        waitFor("debut") { h.up && g.up }
        assertEquals(200L, (g as SessionState.Playing).clock!!.totalMs)
        // Le chrono attend la fin de la distribution.
        assertTrue((g as SessionState.Playing).clock!!.leftMs > 4_000)
        assertEquals(150, g.view!!.getInt("target"))
        // Personne ne touche a rien : les tours avancent quand meme, des deux cotes.
        waitFor("tours joues", 25_000) { g.view!!.getInt("stock") < 28 }
        assertTrue(h.view!!.getJSONObject("event").optBoolean("auto") || h.view!!.getString("phase") != "OFFER")
        guest.stop()
        waitFor("coupure") { !h.up }
        assertEquals(false, (h as SessionState.Playing).clock?.running ?: false)
        val stock = h.view!!.getInt("stock")
        Thread.sleep(2_500)
        assertEquals(stock, h.view!!.getInt("stock"))
        host.stop()
    }

    @Test fun `le chrono solo se met en pause`() {
        val solo = SoloSession(GinRamiDef, GinBot, turnMs = 300, delayMs = 0) { h = it }
        solo.setPaused(true)
        waitFor("pause") { (h as? SessionState.Playing)?.clock?.running == false }
        val turn = h.view!!.toString()
        Thread.sleep(1_500)
        assertEquals(turn, h.view!!.toString())
        solo.setPaused(false)
        waitFor("reprise", 25_000) { h.view!!.getInt("stock") < 29 }
        solo.stop()
    }

    @Test fun `invitation entre deux telephones du reseau`() {
        var received: LanInvitation? = null
        var withdrawn = 0
        val a = LanNode({ hostId }, 0, onInvitation = {}, onWithdrawn = {})
        val b = LanNode({ guestId }, 0, onInvitation = { received = it }, onWithdrawn = { withdrawn++ })
        val bob = a.probe("127.0.0.1", b.port)!!
        assertEquals("Bob", bob.peer.name)

        // Refus.
        var answers = mutableListOf<String?>()
        a.invite(bob, "gin-rami", 150, true, 4242) { answers += it }
        waitFor("invitation") { received != null }
        assertEquals("Alice", received!!.from.name)
        assertEquals(4242, received!!.port)
        assertEquals(150, received!!.target)
        assertTrue(received!!.resume)
        received!!.decline()
        waitFor("refus") { answers.isNotEmpty() }
        assertTrue(answers.single()!!.contains("refusé"))

        // Annulation : l'invite est prevenu, l'hote ne recoit aucune reponse.
        received = null
        answers = mutableListOf()
        val before = withdrawn
        val cancel = a.invite(bob, "gin-rami", 150, false, 4242) { answers += it }
        waitFor("invitation 2") { received != null }
        cancel()
        waitFor("retrait") { withdrawn > before }
        Thread.sleep(200)
        assertTrue(answers.isEmpty())

        // Acceptation.
        received = null
        a.invite(bob, "gin-rami", 150, false, 4242) { answers += it }
        waitFor("invitation 3") { received != null }
        received!!.accept()
        waitFor("accord") { answers.isNotEmpty() }
        assertEquals(null, answers.single())
        a.close(); b.close()
    }

    /** En ligne, les deux telephones ne se parlent que par le serveur : on le remplace par un simple passe-plat. */
    @Test fun `partie relayee, coupure et retour`() {
        lateinit var host: HostSession
        lateinit var guest: RelayGuestSession
        class Pipe(val to: (JSONObject) -> Unit) : Link {
            override fun send(message: JSONObject) = to(JSONObject(message.toString()))
            override fun sendAndClose(message: JSONObject) = send(message)
            override fun close() = Unit
        }
        // L'hôte répond parfois avant que la session de l'invité soit rangée dans sa variable.
        val ready = java.util.concurrent.CountDownLatch(1)
        var toGuest = Pipe { ready.await(); guest.receive(it) }
        host = HostSession(GinRamiDef, hostId, null, port = null, invited = Peer("G", "Bob", "chat"), onState = { h = it }, onSave = { saved = it })
        guest = RelayGuestSession(guestId, Pipe { host.receive(toGuest, it) }) { g = it }
        ready.countDown()
        waitFor("debut") { h.up && g.up }
        host.lost(toGuest); guest.peerOnline(false)
        waitFor("coupure") { !h.up && !g.up }
        toGuest = Pipe { guest.receive(it) }
        guest.peerOnline(true)
        waitFor("retour") { h.up && g.up }
        guest.act(JSONObject().put("t", "take")); host.act(JSONObject().put("t", "take"))
        waitFor("coup") { g.view!!.getString("phase") == "DISCARD" }
        host.stop()
        waitFor("fin") { g is SessionState.Ended }
    }

    /** L'autre telephone se tait sans que la liaison soit declaree coupee : le chrono s'arrete des deux cotes, puis repart. */
    @Test fun `silence de l'autre, le chrono s'arrete`() {
        lateinit var host: HostSession
        lateinit var guest: RelayGuestSession
        val cut = java.util.concurrent.atomic.AtomicBoolean(false)
        class Pipe(val to: (JSONObject) -> Unit) : Link {
            override fun send(message: JSONObject) { if (!cut.get()) to(JSONObject(message.toString())) }
            override fun sendAndClose(message: JSONObject) = send(message)
            override fun close() = Unit
        }
        val ready = java.util.concurrent.CountDownLatch(1)
        val toGuest = Pipe { ready.await(); guest.receive(it) }
        host = HostSession(GinRamiDef, hostId, null, 3_000, port = null, invited = Peer("G", "Bob", "chat"), onState = { h = it }, onSave = {})
        guest = RelayGuestSession(guestId, Pipe { host.receive(toGuest, it) }) { g = it }
        ready.countDown()
        waitFor("debut") { h.up && g.up }
        // Le tour dure 5,5 s de distribution + 3 s : la coupure tombe dedans.
        Thread.sleep(1_500)
        val turn = h.view!!.toString()
        cut.set(true)
        waitFor("silence", 6_500) { !h.up && !g.up }
        val left = (h as SessionState.Playing).clock!!
        assertEquals(false, left.running)
        // Le temps du silence est rendu.
        assertTrue(left.leftMs > 5_500)
        Thread.sleep(4_000)
        assertEquals(turn, h.view!!.toString()) // personne ne joue pendant la coupure
        cut.set(false)
        waitFor("retour") { h.up && g.up }
        val a = (h as SessionState.Playing).clock!!; val b = (g as SessionState.Playing).clock!!
        assertTrue(a.running && b.running)
        assertTrue(kotlin.math.abs(a.remaining() - b.remaining()) < 300)
        host.stop(); guest.stop()
    }

    private val SessionState?.clock get() = (this as? SessionState.Playing)?.clock
    private val SessionState?.told get() = (this as? SessionState.Playing)?.opponentInMenu == true

    /** Le menu n'arrête que le chrono de celui qui le lit, et seulement pendant son tour. */
    @Test fun `le menu met en pause son propre chrono`() {
        val host = host(turnMs = 60_000)
        val guest = guest(host.port)
        waitFor("debut") { h.up && g.up }
        val hostTurn = h.view!!.getInt("turn") == 0
        val player = if (hostTurn) host else guest
        val other = if (hostTurn) guest else host
        fun mine() = if (hostTurn) h else g
        fun his() = if (hostTurn) g else h

        // Le menu de l'autre ne change rien.
        other.setMenu(true)
        Thread.sleep(400)
        assertTrue(h.clock!!.running && g.clock!!.running)
        assertTrue(!h.told && !g.told)
        other.setMenu(false)

        // Le mien arrête mon chrono sur les deux téléphones, et l'autre est prévenu.
        player.setMenu(true)
        waitFor("pause") { h.clock?.running == false && g.clock?.running == false }
        waitFor("message") { his().told }
        assertTrue(!mine().told)
        val left = h.clock!!.remaining()
        Thread.sleep(700)
        assertEquals(left, h.clock!!.remaining())
        player.setMenu(false)
        waitFor("reprise") { h.clock?.running == true && g.clock?.running == true && !his().told }
        assertTrue(kotlin.math.abs(h.clock!!.remaining() - left) < 500)

        // Je joue, puis je passe la main : si mon menu reste ouvert, le chrono de l'autre tourne quand même.
        player.act(JSONObject().put("t", "take"))
        waitFor("carte prise") { mine().view!!.getString("phase") == "DISCARD" }
        player.setMenu(true)
        waitFor("pause 2") { h.clock?.running == false }
        val hand = mine().view!!.getJSONArray("hand")
        val taken = mine().view!!.optInt("taken", -1)
        player.act(JSONObject().put("t", "discard").put("c", (0 until hand.length()).map { hand.getInt(it) }.first { it != taken }))
        waitFor("tour de l'autre") { h.view!!.getInt("turn") == (if (hostTurn) 1 else 0) && h.clock?.running == true && g.clock?.running == true }
        assertTrue(!h.told && !g.told)
        host.stop(); guest.stop()
    }

    @Test fun `quitter la partie avec le menu ouvert ne bloque pas le chrono au retour`() {
        val host = host(turnMs = 60_000)
        val first = guest(host.port) { }
        waitFor("premier") { h.up }
        first.setMenu(true)
        Thread.sleep(200)
        first.stop()
        waitFor("coupure") { !h.up }
        val second = guest(host.port)
        waitFor("retour") { h.up && g.up && h.clock?.running == true && g.clock?.running == true }
        assertTrue(!h.told)
        second.stop(); host.stop()
    }

    @Test fun `contre le bot, le menu n'arrete que mon tour`() {
        val solo = SoloSession(GinRamiDef, GinBot, turnMs = 60_000) { h = it }
        waitFor("debut") { h.up }
        solo.setMenu(true)
        waitFor("etat") { (h.clock?.running == false) == (h.view!!.getInt("turn") == 0) }
        // Le bot joue son tour ; dès que le mien arrive, mon chrono attend.
        waitFor("mon tour", 25_000) { h.view!!.getInt("turn") == 0 && h.clock?.running == false }
        solo.setMenu(false)
        waitFor("reprise") { h.clock?.running == true }
        solo.stop()
    }

    /** Au cribbage, l'écart se fait à deux en même temps : seul compte celui qui n'a pas encore écarté. */
    @Test fun `au cribbage, le menu pendant l'ecart`() {
        val game = com.kyzer.jeuxa2.cribbage.CribbageDef.create(61)
        assertEquals(listOf(0, 1), game.awaited)
        val hand = game.viewFor(0).getJSONArray("hand")
        assertTrue(game.act(0, JSONObject().put("t", "crib").put("n", game.viewFor(0).getInt("turnNo")).put("c", org.json.JSONArray(listOf(hand.getInt(0), hand.getInt(1))))))
        assertEquals(listOf(1), game.awaited)
        val his = game.viewFor(1).getJSONArray("hand")
        assertTrue(game.act(1, JSONObject().put("t", "crib").put("n", game.viewFor(1).getInt("turnNo")).put("c", org.json.JSONArray(listOf(his.getInt(0), his.getInt(1))))))
        assertEquals(listOf(game.viewFor(0).getInt("turn")), game.awaited)
    }

    @Test fun `chaque jeu dit qui le chrono attend`() {
        for (def in com.kyzer.jeuxa2.core.Catalogue.games) {
            val game = def.create(def.defaultTarget)
            assertTrue(def.id, game.awaited.isNotEmpty() && game.awaited.all { it in 0..1 })
        }
    }

    // ------------------------------------------------------------ Mise en veille

    @Test fun `en veille, la partie locale se coupe et reprend, chez l'hote comme chez l'invite`() {
        val host = host(turnMs = 60_000)
        val guest = guest(host.port)
        waitFor("debut") { h.up && g.up }
        val hand = g.view!!.getJSONArray("hand").toString()
        for ((name, side) in listOf("hote" to host, "invite" to guest)) {
            side.setAsleep(true)
            waitFor("veille $name") { !h.up && !g.up }
            assertTrue("$name : le chrono attend", (h as SessionState.Playing).clock?.running != true)
            // L'autre essaie de revenir : rien ne se rouvre pendant la veille.
            Thread.sleep(3_500)
            assertTrue("$name : encore en veille", !h.up && !g.up)
            side.setAsleep(false)
            waitFor("reveil $name") { h.up && g.up }
            assertEquals(hand, g.view!!.getJSONArray("hand").toString())
        }
        // Les deux dorment, puis reviennent l'un apres l'autre.
        host.setAsleep(true)
        guest.setAsleep(true)
        waitFor("double veille") { !h.up && !g.up }
        guest.setAsleep(false)
        host.setAsleep(false)
        waitFor("double reveil") { h.up && g.up }
        // Aller-retour immediat : une seule ecoute, toujours au meme endroit.
        repeat(5) { host.setAsleep(true); host.setAsleep(false) }
        waitFor("aller-retour, coupure") { !g.up }
        waitFor("aller-retour, retour") { h.up && g.up }
        val turn = h.view!!.getInt("turn")
        (if (turn == 0) host else guest).act(JSONObject().put("t", "take"))
        waitFor("coup apres reveil") { g.view!!.getString("phase") == "DISCARD" }
        // Quitter en veille ne laisse rien ouvert.
        val port = host.port
        host.setAsleep(true)
        host.stop()
        guest.stop()
        Thread.sleep(300)
        java.net.ServerSocket(port).close()
    }

    @Test fun `en veille, la partie relayee reprend au meme point`() {
        class Pipe(val to: (JSONObject) -> Unit) : Link {
            override fun send(message: JSONObject) = to(JSONObject(message.toString()))
            override fun sendAndClose(message: JSONObject) = send(message)
            override fun close() = Unit
        }
        var up = true
        lateinit var guest: RelayGuestSession
        val host = HostSession(GinRamiDef, hostId, null, 60_000, 150, null, Peer("G", "Bob", ""), onState = { h = it }, onSave = { })
        var toGuest = Pipe { if (up) guest.receive(it) }
        guest = RelayGuestSession(guestId, Pipe { if (up) host.receive(toGuest, it) }) { g = it }
        guest.peerOnline(true)
        waitFor("debut") { h.up && g.up }
        val hand = h.view!!.getJSONArray("hand").toString()
        // Ce que fait l'app de l'hote : elle ferme sa connexion, le serveur previent l'invite.
        host.setAsleep(true)
        up = false
        host.lost(toGuest)
        guest.peerOnline(false)
        waitFor("veille") { !h.up && !g.up }
        host.setAsleep(false)
        up = true
        toGuest = Pipe { if (up) guest.receive(it) }
        guest.peerOnline(true)
        waitFor("reveil") { h.up && g.up }
        assertEquals(hand, h.view!!.getJSONArray("hand").toString())
        // Et chez l'invite.
        guest.setAsleep(true)
        host.lost(toGuest)
        waitFor("veille invite") { !h.up && !g.up }
        guest.setAsleep(false)
        toGuest = Pipe { guest.receive(it) }
        guest.peerOnline(true)
        waitFor("reveil invite") { h.up && g.up }
        host.stop()
        guest.stop()
    }

    @Test fun `la veille attend deux minutes, et la fin de l'appel`() {
        val waits = mutableListOf<() -> Unit>()
        var log = ""
        val s = Standby({ ms, block -> assertEquals(120_000L, ms); waits += block }, { log += "dort " }, { log += "revient " })
        fun elapse() = waits.toList().also { waits.clear() }.forEach { it() }
        // Retour avant la fin du delai : rien n'est coupe.
        s.hide(); s.show(); elapse()
        assertEquals("", log)
        // Parti, revenu, reparti : l'ancien delai ne compte plus.
        s.hide(); val old = waits.toList(); waits.clear(); s.show(); s.hide(); old.forEach { it() }
        assertEquals("", log)
        elapse()
        assertEquals("dort ", log)
        s.show()
        assertEquals("dort revient ", log)
        // Pendant un appel, rien ; le delai repart a la fin de l'appel.
        log = ""
        s.talk(true); s.hide(); elapse()
        assertEquals("", log)
        s.talk(false)
        assertEquals(1, waits.size)
        elapse()
        assertEquals("dort ", log)
        // Un appel commence juste apres le depart : le delai deja lance est annule.
        s.show(); log = ""
        s.hide(); s.talk(true); elapse()
        assertEquals("", log)
    }

    // ------------------------------------------------------------ Partie contre le bot gardee

    @Test fun `quitter puis reprendre contre le bot, dans tous les jeux`() {
        for (def in Catalogue.games) {
            val bot = def.bot ?: continue
            val views = java.util.concurrent.LinkedBlockingDeque<JSONObject>()
            var kept: JSONObject? = null
            var saves = 0
            fun open(saved: JSONObject?) = SoloSession(
                def, bot, turnMs = 90_000, target = def.targets.min(), delayMs = 0, saved = saved,
                onSave = { kept = it?.let { s -> JSONObject(s.toString()) }; saves++ },
            ) { views += JSONObject((it as SessionState.Playing).view.toString()) }
            /** Joue la main du joueur avec le bot, [moves] coups au plus. Vrai si la partie est finie. */
            fun play(s: SoloSession, moves: Int): Boolean {
                var left = moves
                while (true) {
                    val v = views.poll(20, java.util.concurrent.TimeUnit.SECONDS) ?: error("${def.id} : bloque")
                    if (v.getString("phase") == "MATCH_OVER") return true
                    if (views.isNotEmpty()) continue
                    if (left-- == 0) return false
                    bot.play(v)?.let(s::act) ?: left++
                }
            }
            val first = open(null)
            check(!play(first, 6)) { "${def.id} : deja fini" }
            first.stop()
            Thread.sleep(150)
            val saved = kept ?: error("${def.id} : rien de garde")
            assertEquals(def.id, saved.getString("game"))
            views.clear()
            // Reprise : exactement la meme partie, avec son temps par tour.
            val expected = def.restore(JSONObject(saved.getJSONObject("state").toString())).viewFor(0)
            val again = open(saved)
            val shown = views.poll(10, java.util.concurrent.TimeUnit.SECONDS)!!
            assertEquals(def.id, expected.toString(), shown.toString())
            // En tete : le bot a pu deja jouer, et sa vue est plus recente.
            views.putFirst(shown)
            // Une partie menee au bout n'est plus a reprendre.
            assertTrue(play(again, 100_000))
            waitFor("${def.id} : fin") { kept == null }
            again.stop()
            assertTrue("${def.id} : gardee a chaque coup", saves > 6)
        }
    }

    @Test fun `une sauvegarde illisible donne une nouvelle partie, et le reglage d'origine est garde`() {
        var kept: JSONObject? = null
        val broken = SoloSession(GinRamiDef, GinBot, turnMs = 30_000, saved = JSONObject("{\"state\":{\"x\":1}}"), onSave = { kept = it }) { h = it }
        waitFor("nouvelle partie") { h.view != null && kept != null }
        assertEquals(30_000L, (h as SessionState.Playing).clock!!.totalMs)
        broken.stop()
        val saved = JSONObject(kept.toString())
        h = null
        // Le temps par tour choisi entre-temps ne change pas la partie en cours.
        val again = SoloSession(GinRamiDef, GinBot, turnMs = 60_000, saved = saved) { h = it }
        waitFor("reprise") { h != null }
        assertEquals(30_000L, (h as SessionState.Playing).clock!!.totalMs)
        again.stop()
    }
}
