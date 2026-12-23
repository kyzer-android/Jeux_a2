package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.ginrami.GinBot
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.net.GuestSession
import com.kyzer.jeuxa2.net.HostSession
import com.kyzer.jeuxa2.net.Identity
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

    private val hostId = Identity("H", "Alice", 1)
    private val guestId = Identity("G", "Bob", 1)

    private fun host(port: Int = 0, from: JSONObject? = null) =
        HostSession(GinRamiDef, hostId, from, port, onState = { h = it }, onSave = { saved = it?.let { s -> JSONObject(s.toString()) } })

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
        waitFor("attente") { h is SessionState.Waiting }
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
        guest(port, Identity("X", "Eve", 1)) { intruder = it }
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
        guest(host.port, Identity("G", "Bob", 2))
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
}
