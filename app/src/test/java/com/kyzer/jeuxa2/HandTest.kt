package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.phase10.Cell
import com.kyzer.jeuxa2.phase10.Draft
import com.kyzer.jeuxa2.phase10.Group
import com.kyzer.jeuxa2.phase10.Kind
import com.kyzer.jeuxa2.phase10.Need
import com.kyzer.jeuxa2.phase10.Phase10Table
import com.kyzer.jeuxa2.phase10.Phases
import com.kyzer.jeuxa2.phase10.array
import com.kyzer.jeuxa2.phase10.isWild
import com.kyzer.jeuxa2.scene.Fan
import com.kyzer.jeuxa2.scene.HAND
import com.kyzer.jeuxa2.scene.HandOrder
import com.kyzer.jeuxa2.scene.Pick
import com.kyzer.jeuxa2.scene.Tables
import com.kyzer.jeuxa2.core.Catalogue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** La main commune à tous les jeux de cartes, et la phase qu'on prépare en glissant ses cartes. */
class HandTest {
    private val J1 = 96
    private val J2 = 97

    /** Carte de numéro [n] et de couleur [hue] ; [copy] : premier ou second exemplaire. */
    private fun card(n: Int, hue: Int = 0, copy: Int = 0) = copy * 48 + hue * 12 + n - 1

    @Test fun `le doigt trouve la carte visible`() {
        val fan = Fan()
        for (n in 1..11) for (i in 0 until n) {
            val s = fan.slot(i, n)
            assertEquals("$i sur $n", i, fan.at(s.x + 20, s.y + 60, n, 0f))
            assertEquals(i, fan.nearest(s.x + 10, n))
        }
        assertNull(fan.at(20f, 320f, 5, 26f))
        assertNull(fan.at(430f, 150f, 5, 26f))
        assertNull(fan.at(430f, 320f, 0, 26f))
    }

    @Test fun `la main garde l'ordre du joueur`() {
        val order = listOf(5, 1, 9, 3)
        assertEquals(listOf(5, 9, 3), HandOrder.arrange(order, listOf(3, 5, 9)))
        assertEquals("une carte piochée va au bout", listOf(5, 1, 9, 3, 7), HandOrder.arrange(order, listOf(1, 3, 5, 7, 9)))
        assertEquals("ou là où on l'a glissée", listOf(5, 7, 1, 9, 3), HandOrder.arrange(order, listOf(1, 3, 5, 7, 9), 1))
        assertEquals(listOf(1, 9, 5, 3), HandOrder.move(order, 5, 2))
        assertEquals(listOf(1, 9, 3, 5), HandOrder.move(order, 5, 3))
        val sorts = listOf(compareBy<Int> { it }, compareByDescending<Int> { it })
        val once = HandOrder.tidy(order, sorts)
        assertEquals(listOf(1, 3, 5, 9), once)
        assertEquals(listOf(9, 5, 3, 1), HandOrder.tidy(once, sorts))
        assertEquals(once, HandOrder.tidy(HandOrder.tidy(once, sorts), sorts))
    }

    @Test fun `composer un brelan`() {
        val need = Need(Kind.SET, 3)
        var put = Draft.add(need, emptyMap(), card(9))!!
        assertEquals(listOf(9, 9, 9), Draft.cells(need, put).map { it.number })
        assertTrue("pas un autre numéro", Draft.add(need, put, card(8)) == null)
        assertTrue("jamais une carte Passe", Draft.add(need, put, 104) == null)
        put = Draft.add(need, put, J1)!!
        assertNull(Draft.group(need, put))
        put = Draft.add(need, put, card(9, 2))!!
        assertTrue(Phases.valid(listOf(Draft.group(need, put)!!, Group(Kind.SET, listOf(card(1), card(1, 1), card(1, 2)))), 1))
        assertTrue("deux jokers seuls ne suffisent pas", Draft.group(Need(Kind.SET, 2), mapOf(J1 to 0, J2 to 0)) == null)
    }

    @Test fun `placer et deplacer un joker dans une suite`() {
        val need = Need(Kind.RUN, 4)
        var put = Draft.add(need, emptyMap(), card(4))!!
        put = Draft.add(need, put, card(7))!!
        assertEquals(listOf(Cell(4, card(4)), Cell(5, -1), Cell(6, -1), Cell(7, card(7))), Draft.cells(need, put))
        put = Draft.add(need, put, J1, 1)!!
        assertEquals(5, put[J1])
        put = Draft.add(need, put, J1, 2)!!
        assertEquals("le joker change de place", 6, put[J1])
        assertNull(Draft.group(need, put))
        put = Draft.add(need, put, card(5, 3))!!
        assertEquals(Group(Kind.RUN, listOf(card(4), card(5, 3), J1, card(7)), 4), Draft.group(need, put))
        assertTrue("numéro déjà pris", Draft.add(need, put, card(5, 1)) == null)
        val real = Draft.add(need, put, card(6))!!
        assertTrue("la vraie carte prend la place du joker", J1 !in real && real[card(6)] == 6)
        assertEquals("un joker de plus prolonge du côté choisi", 3, Draft.add(need, put, J2, -1)!![J2])
        assertEquals(8, Draft.add(need, put, J2, 4)!![J2])
    }

    @Test fun `des jokers d'abord, puis une carte leur donne leur numero`() {
        val need = Need(Kind.RUN, 4)
        val put = Draft.add(need, Draft.add(need, emptyMap(), J1, 1)!!, J2, 2)!!
        assertEquals(listOf(0, 0, 0, 0), Draft.cells(need, put).map { it.number })
        val low = Draft.add(need, put, card(5), 3)!!
        assertEquals(mapOf(J1 to 3, J2 to 4, card(5) to 5), low)
        // Au bord du jeu, chaque joker trouve quand même un numéro.
        for (n in 1..12) for (at in 0..3) Draft.add(need, put, card(n), at)!!.let { assertEquals(3, it.values.toSet().size); assertTrue(it.values.all { v -> v in 1..12 }) }
    }

    @Test fun `au hasard, un casier reste toujours coherent`() {
        val rnd = Random(5)
        repeat(4000) {
            val need = listOf(Need(Kind.RUN, 4), Need(Kind.RUN, 7), Need(Kind.SET, 3), Need(Kind.COLOR, 7))[rnd.nextInt(4)]
            var put = emptyMap<Int, Int>()
            repeat(12) {
                val cells = Draft.cells(need, put)
                assertTrue(cells.size in need.size..12)
                assertEquals("toutes les cartes se voient", put.keys, cells.map { it.card }.filter { it >= 0 }.toSet())
                Draft.add(need, put, rnd.nextInt(108), if (rnd.nextBoolean()) rnd.nextInt(cells.size + 2) - 1 else null)?.let { put = it }
                if (need.kind == Kind.RUN && put.keys.any { !it.isWild }) assertEquals(put.size, put.values.toSet().size)
            }
            Draft.group(need, put)?.let { g ->
                val phase = Phases.ALL.indexOfFirst { it == listOf(need) } + 1
                if (phase > 0) assertTrue("$g", Phases.valid(listOf(g), phase))
            }
        }
    }

    @Test fun `le nombre de cartes manquantes est juste`() {
        val rnd = Random(9)
        repeat(3000) {
            val hand = (0 until 108).shuffled(rnd).take(11)
            for (phase in 1..10) {
                val real = hand.count { !it.isWild && it < 104 }
                if (real >= Phases.ALL[phase - 1].size) assertEquals("phase $phase $hand", Phases.find(hand, phase) != null, Phases.missing(hand, phase) == 0)
            }
        }
    }

    // ------------------------------------------------------------ L'écran de Phase 10

    private fun view(hand: List<Int>, phase: Int, drawn: Boolean = true, turn: Int = 0, laid: List<Group> = emptyList(), theirs: List<Group> = emptyList()): JSONObject {
        val v = JSONObject(Catalogue.games.first { it.id == "phase-10" }.create(10).viewFor(0).toString())
        return v.put("hand", JSONArray(hand)).put("phases", JSONArray(listOf(phase, 4))).put("drawn", drawn).put("turn", turn).put("laid0", laid.array()).put("laid1", theirs.array()).put("top", 50).put("under", -1)
    }

    @Test fun `composer sa phase a l'ecran puis la poser`() {
        val hand = listOf(card(9), card(9, 2), card(9, 3), card(4, 1), card(5, 3), J1, card(7), card(1), card(2, 1), card(10), 104)
        val v = view(hand, 2)
        var pick = Pick()
        fun drop(card: Int, zone: String) { Phase10Table.drop(v, pick, "c$card", zone).let { assertNull(it.send); pick = it.pick } }
        for (c in hand.take(3)) drop(c, "d0-0")
        drop(card(4, 1), "d1-0")
        drop(card(5, 3), "d1-1")
        drop(card(1), "d0-1")
        assertTrue("un 1 ne va pas avec les 9", pick.draft.none { card(1) in it })
        assertTrue(Phase10Table.table(v, pick, "Charlie").acts.none { it.id == "lay" })
        drop(card(7), "d1-3")
        drop(J1, "d1-2")
        val t = Phase10Table.table(v, pick, "Charlie")
        assertEquals("6", t.sprites.first { it.key == "c$J1" }.tag)
        assertEquals(hand.size - 7, t.hand!!.cards.size)
        val sent = Phase10Table.press(v, pick, "lay").send!!
        assertEquals(2, sent.getJSONArray("g").length())
        // Une carte d'un casier revient dans la main, touchée ou glissée.
        assertTrue(J1 in Phase10Table.table(v, Phase10Table.tap(v, pick, "c$J1").pick, "Charlie").hand!!.cards)
        assertTrue(Phase10Table.drop(v, pick, "c$J1", HAND).let { it.into && it.pick.draft.none { m -> J1 in m } })
        // Pendant le tour de l'autre, on peut préparer mais rien ne part.
        val his = view(hand, 2, drawn = false, turn = 1)
        assertTrue(Phase10Table.table(his, pick, "Charlie").let { it.free && it.acts.isEmpty() })
        assertNull(Phase10Table.drop(his, pick, "c${card(10)}", "defausse").send)
        assertNotNull(Phase10Table.drop(his, Pick(), "c${card(9)}", "d0-0").pick.draft.firstOrNull())
    }

    @Test fun `un joker prolonge la suite du cote ou on le lache`() {
        val run = Group(Kind.RUN, listOf(card(4), card(5), card(6), card(7)), 4)
        assertEquals(listOf(1, -1), run.sides(J1))
        assertEquals(3, run.plus(J1, -1).low)
        assertEquals(8, run.plus(J1, 1).high)
        assertEquals("une vraie carte n'a qu'une place", 3, run.plus(card(3), 1).low)
        assertEquals(listOf(-1), Group(Kind.RUN, (6..12).map { card(it) }, 6).sides(J1))
        val v = view(listOf(J1, card(1)), 2, laid = listOf(Group(Kind.SET, listOf(card(9), card(9, 1), card(9, 2))), run))
        val t = Phase10Table.table(v, Pick(), "Charlie")
        val x = t.sprites.first { it.key == "c${card(4)}" }.x
        val zone = t.zones.last { it.id.startsWith("g0-1") && it.x <= x && x <= it.x + it.w }
        assertEquals(-1, Phase10Table.drop(v, Pick(), "c$J1", zone.id).send!!.getInt("s"))
        assertEquals(1, Phase10Table.drop(v, Pick(), "c$J1", "g0-1-1").send!!.getInt("s"))
    }

    @Test fun `piocher en glissant la carte dans sa main`() {
        val v = view(listOf(card(1), card(2)), 4, drawn = false)
        for ((id, type) in listOf("pioche0" to "stock", "c50" to "take")) {
            val n = Phase10Table.drop(v, Pick(), id, HAND)
            assertTrue(n.into)
            assertEquals(type, n.send!!.getString("t"))
            assertNull(Phase10Table.drop(v, Pick(), id, null).send)
        }
    }

    @Test fun `tous les jeux de cartes ont la meme main`() {
        for (id in listOf("jaipur", "skip-bo", "phase-10", "cribbage")) {
            val def = Catalogue.games.first { it.id == id }
            val v = def.create(def.targets.first()).viewFor(0)
            val t = Tables.find(id)!!.table(v, Pick(), "Charlie")
            val hand = t.hand!!
            assertTrue("$id : aucune carte de la main ailleurs", hand.cards.none { c -> t.sprites.any { it.key == "c$c" } })
            assertEquals("$id : la main de l'autre est visible", v.getInt("oppHand"), t.sprites.count { it.key.matches(Regex("o\\d+")) })
        }
    }
}
