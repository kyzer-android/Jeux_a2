package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Saves
import com.kyzer.jeuxa2.net.HostSession
import com.kyzer.jeuxa2.net.Identity
import com.kyzer.jeuxa2.net.Link
import com.kyzer.jeuxa2.net.Peer
import com.kyzer.jeuxa2.net.RelayGuestSession
import com.kyzer.jeuxa2.net.SessionState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une seule partie par jeu et par couple, que chacun des deux peut reprendre. */
class SavesTest {
    /** Un téléphone : qui est dessus, sa copie de la partie, et ce qu'il affiche. */
    private class Phone(val id: String, val name: String) {
        val me = Identity(id, name, "renard", 1)
        @Volatile var copy: JSONObject? = null
        @Volatile var state: SessionState? = null
        val view get() = (state as? SessionState.Playing)?.view
        val linked get() = (state as? SessionState.Playing)?.connected == true

        @Synchronized fun keep(g: JSONObject) {
            val g2 = JSONObject(g.toString())
            if (Saves.newer(g2, copy)) copy = g2
        }
    }

    private val a = Phone("A", "Alice")
    private val b = Phone("B", "Bob")

    /** [host] invite [guest], et reprend sa propre copie si [resume]. */
    private inner class Table(def: GameDef, val host: Phone, val guest: Phone, resume: Boolean) {
        private inner class Pipe(val to: (JSONObject) -> Unit) : Link {
            override fun send(message: JSONObject) = to(JSONObject(message.toString()))
            override fun sendAndClose(message: JSONObject) = send(message)
            override fun close() = Unit
        }
        private val toGuest: Link = Pipe { g.receive(it) }
        init { host.state = null; guest.state = null }
        val h: HostSession = HostSession(
            def, host.me, host.copy?.takeIf { resume }, 0, def.targets.min(), null, Peer(guest.id, guest.name, "chat"),
            after = host.copy?.optLong("at") ?: 0, onState = { host.state = it }, onSave = host::keep,
        )
        val g: RelayGuestSession = RelayGuestSession(guest.me, Pipe { h.receive(toGuest, it) }, onKeep = guest::keep) { guest.state = it }
        private val bot = def.bot!!

        init { waitFor("debut de ${def.id}") { host.linked && guest.linked && guest.copy != null } }

        fun waitFor(what: String, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!ok()) {
                check(System.currentTimeMillis() < end) { "Delai depasse : $what (${host.state} / ${guest.state})" }
                Thread.sleep(3)
            }
        }

        /** Joue jusqu'à ce que [until] soit vrai, chacun d'après ce qu'il voit. */
        fun play(until: () -> Boolean) = waitFor("coups") {
            host.view?.let { v -> bot.play(v)?.let(h::act) }
            guest.view?.let { v -> bot.play(v)?.let(g::act) }
            Thread.sleep(4)
            until()
        }

        fun settle() {
            Thread.sleep(60)
            waitFor("memes copies") { host.copy.toString() == guest.copy.toString() }
        }

        fun stop() { g.stop(); h.stop(); Thread.sleep(30) }
    }

    @Test fun `chaque jeu se reprend depuis l'un ou l'autre telephone, chacun a sa place`() {
        for (def in Catalogue.games.filter { it.bot != null }) {
            a.copy = null; b.copy = null
            var table = Table(def, a, b, resume = false)
            table.play { a.copy!!.getLong("rev") >= 7 }
            table.settle()
            val uid = a.copy!!.getString("uid")
            var rev = a.copy!!.getLong("rev")
            var seen = a.view.toString() to b.view.toString()
            table.stop()
            assertEquals("[\"A\",\"B\"]", a.copy!!.getJSONArray("seats").toString())
            // Bob reprend la partie lancée par Alice, puis Alice, puis encore Bob.
            for ((host, guest) in listOf(b to a, a to b, b to a)) {
                table = Table(def, host, guest, resume = true)
                table.settle()
                assertEquals("${def.id} : rien n'a change a la reprise", rev, a.copy!!.getLong("rev"))
                assertEquals("${def.id} : Alice voit la meme chose", JSONObject(seen.first).toString(), JSONObject(a.view.toString()).toString())
                assertEquals("${def.id} : Bob voit la meme chose", JSONObject(seen.second).toString(), JSONObject(b.view.toString()).toString())
                assertEquals(0, a.view!!.getInt("me"))
                assertEquals(1, b.view!!.getInt("me"))
                table.play { a.copy!!.getLong("rev") >= rev + 4 || !Saves.ongoing(a.copy!!) }
                table.settle()
                assertEquals(uid, b.copy!!.getString("uid"))
                assertEquals("[\"A\",\"B\"]", b.copy!!.getJSONArray("seats").toString())
                rev = a.copy!!.getLong("rev")
                seen = a.view.toString() to b.view.toString()
                table.stop()
                if (!Saves.ongoing(a.copy!!)) break
            }
        }
    }

    @Test fun `une partie finie n'est plus a reprendre, et la suivante la remplace`() {
        val def = Catalogue.find("awale")!!
        val table = Table(def, a, b, resume = false)
        table.play { !Saves.ongoing(a.copy!!) }
        table.settle()
        assertTrue(!Saves.ongoing(b.copy!!))
        val over = a.copy!!
        table.stop()
        // L'horloge de Bob retarde de dix ans : sa nouvelle partie doit quand même remplacer la précédente.
        b.copy = JSONObject(over.toString()).put("at", over.getLong("at") + 315_000_000_000L).put("rev", over.getLong("rev") + 1)
        a.copy = JSONObject(b.copy.toString())
        val next = Table(def, b, a, resume = false)
        next.settle()
        assertNotEquals(over.getString("uid"), a.copy!!.getString("uid"))
        assertTrue(Saves.ongoing(a.copy!!) && Saves.ongoing(b.copy!!))
        assertEquals("[\"B\",\"A\"]", a.copy!!.getJSONArray("seats").toString())
        next.stop()
    }

    @Test fun `une partie illisible laisse la place a une nouvelle`() {
        a.copy = game("x", rev = 3).put("game", "othello")
        val t = Table(Catalogue.find("othello")!!, a, b, resume = true)
        t.settle()
        assertNotEquals("x", a.copy!!.getString("uid"))
        t.stop()
    }

    private fun game(uid: String, rev: Long = 1, at: Long = 1000, game: String = "awale", other: String = "B", over: Boolean = false) =
        JSONObject().put("uid", uid).put("game", game).put("seats", JSONArray(listOf("A", other))).put("rev", rev).put("at", at)
            .apply { if (!over) put("state", JSONObject().put("match", uid)) }

    @Test fun `la version la plus avancee l'emporte`() {
        assertTrue(Saves.newer(game("p"), null))
        assertTrue(Saves.newer(game("p", rev = 2, at = 1), game("p", rev = 1, at = 9)))
        assertTrue(!Saves.newer(game("p"), game("p")))
        assertTrue(Saves.newer(game("q", rev = 1, at = 9), game("p", rev = 50, at = 1)))
        assertTrue(Saves.newer(game("p", rev = 3, over = true), game("p", rev = 2)))
        // À égalité, les deux téléphones et le serveur doivent choisir la même.
        assertTrue(Saves.newer(game("q"), game("p")) && !Saves.newer(game("p"), game("q")))
    }

    @Test fun `echange avec le serveur a la connexion`() {
        val mine = listOf(game("p", rev = 5), game("o", game = "othello"), game("j", game = "jaipur", rev = 2), game("z", other = "C"))
        val server = listOf(game("p", rev = 3), game("j", game = "jaipur", rev = 4), game("k", game = "skip-bo"), game("o", game = "othello")).onEach { it.remove("state") }
        val (send, load) = Saves.compare(mine, server, "A")
        assertEquals(setOf("p", "z"), send.map { it.getString("uid") }.toSet())
        assertEquals(setOf("jaipur" to "B", "skip-bo" to "B"), load.toSet())
        // Les parties des autres, ou mal formées, sont ignorées.
        assertEquals(Saves.Exchange(emptyList(), emptyList()), Saves.compare(listOf(JSONObject()), listOf(game("p"), JSONObject().put("seats", 3)), "Z"))
    }

    @Test fun `parties d'avant, gardees par celui qui avait invite`() {
        val old = JSONObject().put("game", "awale").put("guestId", "B").put("guestName", "Bob").put("turnMs", 30_000).put("state", JSONObject().put("match", "m1"))
        val g = Saves.fromOld(old, "A", 1234)!!
        assertEquals("B", Saves.otherOf(g, "A"))
        assertEquals("A", Saves.otherOf(g, "B"))
        assertEquals(listOf("m1", 1234L, 30_000L), listOf(g.getString("uid"), g.getLong("at"), g.getLong("turnMs")))
        assertTrue(Saves.ongoing(g))
        assertNull(Saves.otherOf(g, "C"))
        assertNull(Saves.fromOld(JSONObject().put("game", "awale"), "A", 1))
    }
}
