package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.ginrami.GinGame
import com.kyzer.jeuxa2.ginrami.GinResult
import com.kyzer.jeuxa2.ginrami.GinView
import com.kyzer.jeuxa2.ginrami.layOffs
import com.kyzer.jeuxa2.ginrami.Melds
import com.kyzer.jeuxa2.ginrami.Phase
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class GinGameTest {
    private fun a(t: String, c: Int = -1) = JSONObject().put("t", t).put("c", c)
    private fun GinGame.view(p: Int) = GinView.from(JSONObject(viewFor(p).toString()))

    /** Partie forcee dans un etat precis, le joueur 0 devant rejeter. */
    private fun rigged(h0: List<Int>, h1: List<Int>, scores: List<Int> = listOf(0, 0), stock: Int = 20): GinGame {
        val left = (0 until 52).toList() - h0.toSet() - h1.toSet()
        val s = GinGame(random = Random(1)).save()
            .put("hands", JSONArray(listOf(JSONArray(h0), JSONArray(h1))))
            .put("stock", JSONArray(left.take(stock)))
            .put("discard", JSONArray(left.drop(stock)))
            .put("scores", JSONArray(scores))
            .put("turn", 0).put("phase", "DISCARD").put("taken", -1).put("drawn", -1)
        return GinGame.restore(JSONObject(s.toString()))
    }

    // As a 4 de pique (0-3), 7 de coeur/trefle/carreau (19, 32, 45), rois (25, 38, 51).
    private val gin = listOf(0, 1, 2, 3, 19, 32, 45, 25, 38, 51)
    private val junk = listOf(5, 8, 10, 14, 17, 22, 28, 30, 41, 47)

    @Test fun `donne initiale`() {
        val g = GinGame(random = Random(3))
        val v = List(2) { g.view(it) }
        assertEquals(20, (v[0].hand + v[1].hand).toSet().size)
        assertEquals(31, v[0].stock)
        assertNotEquals(v[0].dealer, v[0].turn)
        assertEquals(Phase.OFFER, v[0].phase)
    }

    @Test fun `deux refus obligent a piocher au talon`() {
        val g = GinGame(random = Random(3))
        val first = g.view(0).turn
        assertFalse(g.act(1 - first, a("pass")))
        assertFalse(g.act(first, a("stock")))
        assertTrue(g.act(first, a("pass")))
        assertTrue(g.act(1 - first, a("pass")))
        assertFalse(g.act(first, a("take")))
        assertTrue(g.act(first, a("stock")))
        assertEquals(11, g.view(first).hand.size)
    }

    @Test fun `la carte prise a la defausse ne peut pas etre rejetee`() {
        val g = GinGame(random = Random(3))
        val p = g.view(0).turn
        val top = g.view(p).top!!
        assertTrue(g.act(p, a("take")))
        assertFalse(g.act(p, a("discard", top)))
        assertTrue(g.act(p, a("discard", g.view(p).hand.first { it != top })))
    }

    @Test fun `la vue ne revele pas les cartes de l'autre`() {
        val g = GinGame(random = Random(3))
        val p = g.view(0).turn
        g.act(p, a("pass")); g.act(1 - p, a("pass")); g.act(p, a("stock"))
        val other = g.view(1 - p)
        assertEquals(11, other.oppCount)
        assertNull(other.drawn)
        assertNull(other.eventCard)
        assertFalse(g.viewFor(1 - p).has("hands"))
    }

    @Test fun `gin`() {
        val g = rigged(gin + 40, junk)
        assertTrue(g.act(0, a("knock", 40)))
        val r = g.view(1).result!!
        assertEquals("gin", r.type)
        assertTrue(r.laidOff.isEmpty())
        assertEquals(Melds.best(junk).deadwood + 25, r.points)
        assertEquals(listOf(r.points, 0), g.view(1).scores)
        // L'écran doit pouvoir annoncer la frappe et garder l'ancien score jusqu'au comptage.
        assertEquals("knock", g.view(1).eventType)
        assertEquals(40, g.view(1).eventCard)
        assertEquals(0, g.view(1).scoreBefore(0))
        assertEquals(0, g.view(1).scoreBefore(1))
    }

    @Test fun `rejeter la derniere carte morte fait gin tout seul`() {
        val g = rigged(gin + 40, junk)
        assertTrue(g.act(0, a("discard", 40)))
        val v = g.view(1)
        assertEquals(Phase.HAND_OVER, v.phase)
        assertEquals("gin", v.result!!.type)
        assertEquals(0, v.result!!.knocker)
        assertEquals(Melds.best(junk).deadwood + 25, v.scores[0])
        // Annonce comme une frappe : l'ecran montre "Gin !" chez les deux joueurs.
        assertEquals("knock", v.eventType)
    }

    @Test fun `un simple rejet a dix points ou moins ne frappe pas tout seul`() {
        // Sans le 4 de pique mais avec un 6 isole : 6 points morts, au joueur de decider.
        val g = rigged(gin - 3 + 18 + 40, junk)
        assertTrue(g.act(0, a("discard", 40)))
        assertNull(g.view(0).result)
        assertEquals(1, g.view(0).turn)
    }

    @Test fun `gin sur la derniere carte du talon, avant la main nulle`() {
        val g = rigged(gin + 40, junk, stock = 2)
        assertTrue(g.act(0, a("discard", 40)))
        assertEquals("gin", g.view(0).result!!.type)
    }

    @Test fun `le bouton gin passe avant une frappe a quelques points`() {
        val hand = gin + 18
        assertEquals(18, Melds.knockCard(hand, null, preferred = 3))
        // Meme gin avec deux cartes possibles, ou pas de gin : le choix du joueur est respecte.
        val low = gin - 3 + 18 + 13
        assertEquals(13, Melds.knockCard(low, null, preferred = 13))
        assertEquals(18, Melds.knockCard(low, null, preferred = 40))
    }

    @Test fun `frappe refusee au-dessus de dix`() {
        val g = rigged(junk + 40, gin)
        assertFalse(g.act(0, a("knock", 40)))
        assertEquals(11, g.view(0).hand.size)
    }

    @Test fun `contre a egalite de points`() {
        // Chacun a deux combinaisons + suite et le meme point mort.
        val h0 = listOf(0, 1, 2, 19, 32, 45, 25, 38, 51, 14) // 2 de coeur isole
        val h1 = listOf(4, 5, 6, 22, 35, 48, 24, 37, 50, 27) // 2 de trefle isole
        val g = rigged(h0 + 34, h1)
        assertTrue(g.act(0, a("knock", 34)))
        val r = g.view(0).result!!
        assertEquals("undercut", r.type)
        assertEquals(1, r.winner)
        assertEquals(25, r.points)
    }

    @Test fun `talon epuise donne une main nulle et le meme donneur`() {
        val g = rigged(junk + 40, gin, stock = 2)
        val dealer = g.view(0).dealer
        assertTrue(g.act(0, a("discard", 40)))
        assertEquals("void", g.view(0).result!!.type)
        assertTrue(g.act(0, a("ready")))
        assertFalse(g.act(0, a("ready")))
        assertTrue(g.act(1, a("ready")))
        assertEquals(dealer, g.view(0).dealer)
        assertEquals(Phase.OFFER, g.view(0).phase)
    }

    @Test fun `fin de partie puis revanche`() {
        val g = rigged(gin + 40, junk, scores = listOf(90, 60))
        val match = g.view(0).match
        g.act(0, a("knock", 40))
        assertTrue(g.finished)
        g.act(0, a("ready")); g.act(1, a("ready"))
        assertFalse(g.finished)
        assertEquals(listOf(0, 0), g.view(0).scores)
        assertNotEquals(match, g.view(0).match)
    }

    /** Robustesse : 300 parties au hasard, avec sauvegarde et relecture a chaque coup. */
    @Test fun `parties aleatoires completes`() {
        val rnd = Random(42)
        repeat(300) { n ->
            var g = GinGame(random = Random(n.toLong()))
            var moves = 0
            while (!g.finished) {
                check(++moves < 20_000)
                val v = g.view(g.view(0).turn)
                val p = v.me
                val ok = when (v.phase) {
                    Phase.OFFER -> g.act(p, a(if (rnd.nextBoolean()) "take" else "pass"))
                    Phase.DRAW -> g.act(p, a(if (!v.mustStock && rnd.nextInt(3) == 0) "take" else "stock"))
                    Phase.DISCARD -> {
                        val c = v.hand.filter { it != v.taken }.minBy { Melds.best(v.hand - it).deadwood }
                        g.act(p, a("knock", c)) || g.act(p, a("discard", c))
                    }
                    else -> g.act(0, a("ready")) and g.act(1, a("ready"))
                }
                assertTrue(ok)
                val saved = g.save().toString()
                g = GinGame.restore(JSONObject(saved))
                assertTrue(JSONObject(saved).similar(JSONObject(g.save().toString())))
                val s = JSONObject(saved)
                val all = (0..1).flatMap { h -> List(s.getJSONArray("hands").getJSONArray(h).length()) { s.getJSONArray("hands").getJSONArray(h).getInt(it) } } +
                    listOf("stock", "discard").flatMap { k -> List(s.getJSONArray(k).length()) { s.getJSONArray(k).getInt(it) } }
                assertEquals(52, all.size)
                assertEquals(52, all.toSet().size)
            }
            assertTrue(g.view(0).scores.max() >= 100)
        }
    }

    @Test fun `le temps ecoule joue toujours un coup legal, sans jamais frapper au-dessus de zero`() {
        repeat(100) { n ->
            val g = GinGame(random = Random(n.toLong()))
            var turns = 0
            while (g.turnKey != null) {
                val key = g.turnKey
                g.playForTimeout()
                assertNotEquals(key, g.turnKey)
                check(++turns < 100)
            }
            assertTrue(g.view(0).result!!.type in listOf("void", "gin"))
        }
    }

    @Test fun `la partie s'arrete au nombre de points choisi, y compris apres une reprise`() {
        for ((target, over) in listOf(50 to true, 200 to false)) {
            val saved = rigged(gin + 40, junk, scores = listOf(40, 0)).save().put("target", target)
            val g = GinGame.restore(JSONObject(saved.toString()))
            assertEquals(target, g.view(1).target)
            g.act(0, a("knock", 40))
            assertEquals(over, g.finished)
            assertEquals(target, GinGame.restore(g.save()).view(0).target)
        }
    }

    @Test fun `chaque carte ajoutee retrouve sa combinaison`() {
        // Frappe : brelan de rois et 6-7-8 de coeur ; ajouts : 5 et 4 de coeur (en chaine), 9 de coeur, 4e roi.
        val r = GinResult("knock", 0, 5, 0, listOf(listOf(12, 25, 38), listOf(18, 19, 20)), emptyList(), 0, emptyList(), emptyList(), 5, listOf(17, 16, 21, 51))
        assertEquals(listOf(1, 1, 1, 0), r.layOffs().map { it.meld })
        // 5 puis 4 se rangent devant le 6, le 9 et le roi derriere.
        assertEquals(listOf(true, true, false, false), r.layOffs().map { it.front })
    }
}
