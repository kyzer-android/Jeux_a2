package com.kyzer.jeuxa2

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
        HostSession(GinRamiDef, hostId, from, turnMs, 150, port, onState = { h = it }, onSave = { saved = it?.let { s -> JSONObject(s.toString()) } })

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
        val views = java.util.concurrent.LinkedBlockingQueue<JSONObject>()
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
        a.invite(bob, "gin-rami", 150, 4242) { answers += it }
        waitFor("invitation") { received != null }
        assertEquals("Alice", received!!.from.name)
        assertEquals(4242, received!!.port)
        assertEquals(150, received!!.target)
        received!!.decline()
        waitFor("refus") { answers.isNotEmpty() }
        assertTrue(answers.single()!!.contains("refusé"))

        // Annulation : l'invite est prevenu, l'hote ne recoit aucune reponse.
        received = null
        answers = mutableListOf()
        val before = withdrawn
        val cancel = a.invite(bob, "gin-rami", 150, 4242) { answers += it }
        waitFor("invitation 2") { received != null }
        cancel()
        waitFor("retrait") { withdrawn > before }
        Thread.sleep(200)
        assertTrue(answers.isEmpty())

        // Acceptation.
        received = null
        a.invite(bob, "gin-rami", 150, 4242) { answers += it }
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
}
