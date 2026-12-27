package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.awale.Awale
import com.kyzer.jeuxa2.awale.AwaleGame
import com.kyzer.jeuxa2.backgammon.BackgammonGame
import com.kyzer.jeuxa2.backgammon.Moves
import com.kyzer.jeuxa2.backgammon.Position
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.TwoPlayerGame
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import com.kyzer.jeuxa2.cribbage.CribbageGame
import com.kyzer.jeuxa2.cribbage.Score
import com.kyzer.jeuxa2.jaipur.JaipurGame
import com.kyzer.jeuxa2.jaipur.kind
import com.kyzer.jeuxa2.othello.Othello
import com.kyzer.jeuxa2.othello.OthelloGame
import com.kyzer.jeuxa2.phase10.Group
import com.kyzer.jeuxa2.phase10.Kind
import com.kyzer.jeuxa2.phase10.Phase10Game
import com.kyzer.jeuxa2.phase10.Phases
import com.kyzer.jeuxa2.phase10.array
import com.kyzer.jeuxa2.skipbo.SkipBoGame
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class NewGamesTest {
    private val defs: List<GameDef> = Catalogue.games.drop(2)

    private fun create(id: String, target: Int, seed: Long): TwoPlayerGame = Random(seed).let { r ->
        when (id) {
            "awale" -> AwaleGame(target, r)
            "othello" -> OthelloGame(target, r)
            "backgammon" -> BackgammonGame(target, r)
            "jaipur" -> JaipurGame(target, r)
            "skip-bo" -> SkipBoGame(target, r)
            "phase-10" -> Phase10Game(target, r)
            else -> CribbageGame(target, r)
        }
    }

    private fun edit(g: TwoPlayerGame, def: GameDef, change: JSONObject.() -> Unit) = def.restore(JSONObject(g.save().toString()).apply(change))
    private fun def(id: String) = Catalogue.find(id)!!

    /** Rien ne se perd ni ne se double, et la main de l'autre reste cachée. */
    private fun sane(id: String, s: JSONObject, views: List<JSONObject>) {
        val all: List<Int> = when (id) {
            "awale" -> (s.lists("holes") + s.lists("stores")).flatten()
            "skip-bo" -> s.list("cards") + s.list("done") + (s.lists("stocks") + s.lists("hands") + s.lists("discard0") + s.lists("discard1") + s.lists("piles")).flatten()
            "phase-10" -> s.list("stock") + s.list("discard") + s.lists("hands").flatten() +
                (0..1).flatMap { p -> s.getJSONArray("laid$p").let { a -> (0 until a.length()).flatMap { a.getJSONObject(it).list("c") } } }
            "cribbage" -> s.list("deck") + s.lists("hands").flatten() + s.list("crib") + s.list("played") + listOf(s.getInt("cut")).filter { it >= 0 }
            "backgammon" -> {
                val men = s.lists("men")
                men.forEach { assertEquals(15, it.sum()); assertTrue(it.all { n -> n >= 0 }) }
                for (x in 1..24) assertFalse("deux camps sur la même flèche", men[0][x] > 0 && men[1][25 - x] > 0)
                emptyList()
            }
            else -> emptyList()
        }
        val size = mapOf("awale" to 48, "skip-bo" to 162, "phase-10" to 108, "cribbage" to 52)[id] ?: 0
        assertEquals(id, size, all.size)
        assertEquals(id, size, all.toSet().size)
        if (s.getString("phase") == "PLAY") for (v in views) for (secret in listOf("hands", "stock", "stocks", "cards", "deck", "crib", "kept", "extra", "wonList", "bonusList", "herds"))
            if (!(id == "jaipur" && secret == "deck")) assertFalse("$id montre $secret", v.has(secret))
    }

    /** Joue avec les bots, chacun ne voyant que sa vue, en relisant une sauvegarde à chaque coup. */
    private fun finish(def: GameDef, start: TwoPlayerGame, check: Boolean = true): Pair<TwoPlayerGame, Int> {
        var g = start
        var moves = 0
        while (!g.finished) {
            check(++moves < 6000) { "${def.id} ne finit pas" }
            var done = false
            for (p in 0..1) {
                val a = def.bot!!.play(JSONObject(g.viewFor(p).toString())) ?: continue
                assertTrue("${def.id} : coup du bot refusé $a", g.act(p, a))
                done = true
                break
            }
            assertTrue("${def.id} : personne ne joue", done)
            if (check) {
                val saved = g.save().toString()
                g = def.restore(JSONObject(saved))
                assertTrue(def.id, JSONObject(saved).similar(JSONObject(g.save().toString())))
                sane(def.id, JSONObject(saved), List(2) { g.viewFor(it) })
            }
        }
        return g to moves
    }

    @Test fun `parties completes entre bots, avec reprise a chaque coup`() {
        for (def in defs) {
            val wins = intArrayOf(0, 0)
            var most = 0
            val t = System.nanoTime()
            for (target in def.targets) repeat(if (def.id in listOf("backgammon", "awale")) 4 else 8) { seed ->
                val (g, moves) = finish(def, create(def.id, target, seed * 31L + target))
                most = maxOf(most, moves)
                val v = g.viewFor(0)
                assertEquals("MATCH_OVER", v.getString("phase"))
                val end = v.optJSONArray("final")?.list() ?: v.list("scores")
                assertTrue("${def.id} sans gagnant : $end", end[0] != end[1])
                wins[if (end[0] > end[1]) 0 else 1]++
                // Une revanche repart de zéro.
                assertTrue(g.act(0, action("ready")) && !g.act(0, action("ready")) && g.act(1, action("ready")))
                assertEquals(listOf(0, 0), g.viewFor(0).list("scores"))
            }
            println("     ${def.name} : victoires ${wins.toList()}, partie la plus longue $most coups, ${(System.nanoTime() - t) / 1_000_000} ms")
        }
    }

    @Test fun `le temps ecoule joue toujours un coup legal`() {
        for (def in defs) for (seed in 1L..6L) {
            val g = create(def.id, def.targets.first(), seed)
            var turns = 0
            // À Skip-Bo et Phase 10, deux joueurs absents ne font que défausser : personne ne gagne.
            while (!g.finished && !(def.id in listOf("skip-bo", "phase-10") && turns > 400)) {
                check(++turns < 4000) { "${def.id} ne finit pas au chrono" }
                val key = g.turnKey
                if (key == null) {
                    g.act(0, action("ready")); g.act(1, action("ready"))
                } else {
                    g.playForTimeout()
                    assertTrue("${def.id} : le tour n'a pas changé", key != g.turnKey)
                    sane(def.id, g.save(), List(2) { g.viewFor(it) })
                }
            }
        }
    }

    @Test fun `coups interdits ou en retard refuses`() {
        for (def in defs) {
            val g = create(def.id, def.defaultTarget, 5)
            val before = g.save().toString()
            val turn = g.viewFor(0).getInt("turn")
            for (type in listOf("sow", "put", "move", "commit", "take", "sell", "swap", "camels", "play", "discard", "lay", "hit", "card", "crib", "accept", "undo", "x", ""))
                for (p in 0..1) if (p != turn || def.id to type !in listOf("jaipur" to "camels", "phase-10" to "take")) assertFalse("${def.id} accepte $type", g.act(p, action(type)))
            assertFalse(g.act(0, action("ready")))
            // Un coup envoyé pour un autre tour.
            val bot = def.bot!!.play(g.viewFor(turn))!!
            assertFalse(g.act(turn, JSONObject(bot.toString()).put("n", 999)))
            assertEquals(before, g.save().toString())
        }
    }

    // ------------------------------------------------------------ Awalé

    @Test fun `awale, semer et recolter`() {
        // Le dernier trou passe à 3, celui d'avant à 2 : cinq graines, et on s'arrête là.
        val b = intArrayOf(4, 0, 7, 4, 2, 1, 1, 2, 3, 6, 0, 1)
        assertEquals(listOf(7, 6), Awale.captures(b, 3))
        val after = b.copyOf()
        assertEquals(5, Awale.sow(after, 3))
        assertEquals(listOf(4, 0, 7, 0, 3, 2, 0, 0, 3, 6, 0, 1), after.toList())
        // 12 graines : on saute le trou de départ.
        assertEquals(12, Awale.path(2, 12).size)
        assertFalse(2 in Awale.path(2, 12))
        assertEquals(3, Awale.path(2, 12).last())
        // Tout prendre à l'autre ne rapporte rien.
        assertEquals(emptyList<Int>(), Awale.captures(intArrayOf(5, 0, 0, 0, 0, 2, 1, 1, 0, 0, 0, 0), 5))
        // L'autre n'a plus rien : il faut le nourrir.
        assertEquals(listOf(5), Awale.legal(intArrayOf(1, 0, 2, 0, 0, 1, 0, 0, 0, 0, 0, 0), 0))
        assertEquals(emptyList<Int>(), Awale.legal(intArrayOf(1, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0), 0))
    }

    // ------------------------------------------------------------ Othello

    @Test fun `othello, ouverture et tour passe`() {
        val b = Othello.start()
        assertEquals(listOf(19, 26, 37, 44), Othello.legal(b, Othello.NOIR))
        assertEquals(listOf(27), Othello.flips(b, 19, Othello.NOIR))
        // Les blancs ne peuvent plus rien retourner après ce coup : les noirs rejouent.
        val g0 = create("othello", 1, 3)
        val black = g0.viewFor(0).getInt("starter")
        val row = IntArray(64).also { it[0] = 1; it[1] = 2; it[8] = 1; it[9] = 2; it[10] = 0 }
        val g = edit(g0, def("othello")) { put("board", row.toList().json()).put("turn", black) }
        assertTrue(g.act(black, action("put") { put("c", 2) }))
        val v = g.viewFor(black)
        assertTrue(v.getJSONObject("event").getBoolean("passed"))
        assertEquals(black, v.getInt("turn"))
        assertTrue(g.act(black, action("put") { put("c", 10) }))
        assertEquals("full", g.viewFor(0).getJSONObject("result").getString("type"))
    }

    // ------------------------------------------------------------ Backgammon

    private fun men(vararg at: Pair<Int, Int>) = IntArray(26).also { m -> at.forEach { (x, n) -> m[x] = n } }

    @Test fun `backgammon, regles des des`() {
        // Un seul des deux dés passe : c'est le plus grand.
        val one = Position(listOf(men(10 to 1, 0 to 14), men(25 - 1 to 2, 25 - 3 to 2, 0 to 11)))
        // 10-6=4 puis 4-3=1 fermé ; 10-3=7 puis 7-6=1 fermé.
        assertEquals(listOf(6), Moves.legal(one, 0, listOf(3, 6)).map { it.die })
        // La barre d'abord, et seulement sur un point libre.
        val bar = Position(listOf(men(25 to 1, 6 to 14), men(25 - 20 to 2, 13 to 13)))
        assertEquals(listOf(25 to 3), Moves.legal(bar, 0, listOf(5, 3)).map { it.from to it.die })
        // Sortie : un dé trop grand sort le pion le plus éloigné.
        val out = Position(listOf(men(4 to 2, 2 to 2, 0 to 11), men(24 to 2, 0 to 13)))
        assertEquals(listOf(4), Moves.legal(out, 0, listOf(6)).map { it.from })
        // Départ, 4 et 2 : un pion du 13 peut aller en 11, 9 et 7.
        assertEquals(setOf(11, 9, 7), Moves.targets(Position.start(), 0, listOf(4, 2), 13).keys)
        assertEquals(167, Position.start().pips(0))
    }

    @Test fun `backgammon, toucher, annuler, valider, doubler`() {
        val d = def("backgammon")
        val g = edit(create("backgammon", 5, 1), d) {
            put("men", listOf(men(24 to 2, 13 to 5, 8 to 2, 6 to 4, 5 to 2).toList(), men(24 to 1, 14 to 1, 13 to 5, 8 to 3, 6 to 5).toList()).json())
                .put("turn", 0).put("step", "MOVE").put("rolled", listOf(4, 2).json()).put("left", listOf(4, 2).json()).put("undo", JSONArray())
        }
        val before = g.viewFor(0).lists("men")
        assertTrue(g.act(0, action("move") { put("from", 13).put("to", 11) }))
        assertEquals(1, g.viewFor(0).lists("men")[1][25])
        assertFalse(g.act(0, action("commit")))
        assertTrue(g.act(0, action("undo")))
        assertEquals(before, g.viewFor(0).lists("men"))
        // Deux dés d'un coup.
        assertTrue(g.act(0, action("move") { put("from", 13).put("to", 7) }))
        assertTrue(g.act(0, action("commit")))
        // L'autre peut doubler avant de lancer.
        assertEquals("ROLL", g.viewFor(1).getString("step"))
        assertTrue(g.act(1, action("double")))
        assertFalse(g.act(1, action("roll")))
        assertTrue(g.act(0, action("accept")))
        val v = g.viewFor(1)
        assertEquals(listOf(2, 0, 1), listOf(v.getInt("cube"), v.getInt("owner"), v.getInt("turn")))
        assertEquals("MOVE", v.getString("step"))
        // Refuser coûte la mise d'avant.
        val r = edit(g, d) { put("step", "ANSWER").put("turn", 1) }
        assertTrue(r.act(1, action("refuse")))
        assertEquals(listOf(2, 0), r.viewFor(0).list("scores"))
    }

    @Test fun `backgammon, partie double et triple`() {
        for ((loser, points) in listOf(men(3 to 14, 0 to 1) to 1, men(10 to 15) to 2, men(25 to 1, 10 to 14) to 3, men(20 to 1, 10 to 14) to 3)) {
            val g = edit(create("backgammon", 7, 1), def("backgammon")) {
                put("men", listOf(men(1 to 1, 0 to 14).toList(), loser.toList()).json()).put("turn", 0).put("step", "MOVE").put("rolled", listOf(4, 2).json())
                    .put("left", listOf(4, 2).json()).put("undo", JSONArray())
            }
            assertTrue(g.act(0, action("move") { put("from", 1).put("to", 0) }))
            assertEquals(points, g.viewFor(0).getJSONObject("result").getInt("points"))
        }
    }

    // ------------------------------------------------------------ Jaipur

    @Test fun `jaipur, prendre, echanger, vendre`() {
        fun cards(kind: Int, n: Int) = (0 until 55).filter { it.kind == kind }.take(n)
        val d = def("jaipur")
        val base = create("jaipur", 2, 4)
        fun table(hand: List<Int>, market: List<Int>, herd: List<Int> = emptyList()) = edit(base, d) {
            val used = hand + market + herd
            put("turn", 0).put("hands", listOf(hand, listOf()).json()).put("herds", listOf(herd, listOf()).json()).put("market", market.json())
                .put("cards", ((0 until 55) - used.toSet()).json())
        }
        val spices = cards(4, 3)
        val leather = cards(5, 3)
        val gems = cards(0, 2)
        val camels = cards(6, 4)
        // Trois épices : 5 + 3 + 3, et un bonus secret.
        val g = table(spices + gems, leather + camels.take(2))
        assertFalse(g.act(0, action("sell") { put("k", 0).put("n0", 1) }))
        assertTrue(g.act(0, action("sell") { put("k", 4).put("n0", 3) }))
        assertEquals(11, g.viewFor(0).list("won")[0])
        assertEquals(1, g.viewFor(1).list("extraCount")[0])
        assertFalse(g.viewFor(1).has("extra"))
        // Échange contre des chameaux ; jamais la même marchandise, jamais plus de 7 cartes.
        val s = table(spices + gems, leather + camels.take(2), camels.drop(2))
        fun swap(take: List<Int>, give: List<Int>) = action("swap") { put("take", take.json()).put("give", give.json()) }
        assertFalse(s.act(0, swap(leather.take(1), camels.drop(3))))
        assertFalse(s.act(0, swap(leather.take(2), camels.drop(3))))
        assertFalse(s.act(0, swap(leather.take(1) + camels.take(1), gems)))
        assertTrue(s.act(0, swap(leather.take(2), camels.drop(2))))
        assertEquals(7, s.viewFor(0).list("hand").size)
        assertEquals(5, s.viewFor(0).list("market").size)
        val full = table(spices + gems + cards(1, 2), leather + camels.take(2), camels.drop(2))
        assertFalse(full.act(0, action("take") { put("c", leather[0]) }))
        assertFalse(full.act(0, swap(leather.take(2), camels.drop(2))))
        assertTrue(full.act(0, swap(leather.take(2), gems)))
        assertTrue(table(spices, leather + camels.take(2)).act(0, action("camels")))
    }

    // ------------------------------------------------------------ Skip-Bo

    @Test fun `skip-bo, construire et finir`() {
        // Les cartes 0 à 11 valent 1 à 12 ; 144 est un joker.
        val g = edit(create("skip-bo", 10, 2), def("skip-bo")) {
            put("turn", 0).put("stocks", listOf(listOf(4), listOf(30, 31, 32)).json()).put("hands", listOf(listOf(12, 144, 26), listOf(40)).json())
                .put("piles", listOf(listOf(0, 1), listOf(), listOf(), listOf()).json())
        }
        assertFalse(g.act(0, action("play") { put("c", 4).put("p", 0) }))
        assertTrue(g.act(0, action("play") { put("c", 144).put("p", 0) })) // le joker vaut 3
        assertTrue(g.act(0, action("play") { put("c", 12).put("p", 1) })) // un 1 ouvre une pile
        assertFalse(g.act(0, action("play") { put("c", 26).put("p", 0) })) // 3 sur 3
        val h = edit(g, def("skip-bo")) { put("piles", listOf(listOf(0, 1, 144, 3), listOf(), listOf(), listOf()).json()) }
        assertTrue(h.act(0, action("play") { put("c", 4).put("p", 0) }))
        assertTrue(h.finished)
        assertEquals(listOf(1, 0), h.viewFor(1).list("scores"))
    }

    // ------------------------------------------------------------ Phase 10

    /** « r3 b12 J P » : couleur et numéro, ' pour le second exemplaire. */
    private fun t(text: String) = text.split(" ").map {
        if (it == "J") 96 else if (it == "K") 97 else if (it == "P") 104 else "rbvj".indexOf(it[0]) * 12 + it.drop(1).trimEnd('\'').toInt() - 1 + if (it.endsWith("'")) 48 else 0
    }

    @Test fun `phase 10, reconnaitre une phase`() {
        val run = Phases.find(t("r3 b4 v5 J r7 b8 v9 r12 j2 b2 P"), 4)!!
        assertEquals(listOf(3 to 7), run.map { it.low to it.cards.size })
        assertEquals(t("r3 b4 v5 J r7 b8 v9"), run[0].cards)
        assertNotNull(Phases.find(t("r3 b3 v3 r9 b9 J"), 1))
        assertNull(Phases.find(t("r3 b3 v3 r9 b9 b4"), 1))
        assertNotNull(Phases.find(t("r1 r2 r3 r4 r5 r5' J"), 8))
        assertNotNull(Phases.find(t("r7 b7 v7 j7 r7' J r1"), 9)) // la paire : un 1 et un joker
        // Avec une carte de plus, elle prolonge le groupe.
        assertEquals(8, Phases.exact(t("r3 b4 v5 J r7 b8 v9 r10"), 4)!!.sumOf { it.cards.size })
        assertNull(Phases.exact(t("r3 b4 v5 J r7 b8 v9 r12"), 4))
        for (phase in 1..10) assertFalse(Phases.valid(listOf(Group(Kind.SET, t("J K"))), phase))
        assertFalse(Phases.valid(listOf(Group(Kind.RUN, t("r3 b4 v6 r7 b8 v9 r10"), 3)), 4))
        // Ajouts aux deux bouts d'une suite, pas au-delà de 12.
        val g = Group(Kind.RUN, t("r9 r10 r11 r12"), 9)
        assertEquals(listOf(-1, 0, -1, 0), t("b8 b9 J P").map { g.fits(it) })
        assertEquals(8, g.plus(t("J")[0]).low)
        assertEquals(0, Phases.missing(t("r3 b3 v3 r9 b9 J"), 1))
        assertEquals(2, Phases.missing(t("r3 b3 v3 r9 b4 b5"), 1))
    }

    @Test fun `phase 10, poser, completer, passer, finir`() {
        val d = def("phase-10")
        val hand = t("r3 b3 v3 r9 b9 v9 j9 P j1")
        val g = edit(create("phase-10", 10, 2), d) {
            put("turn", 0).put("drawn", true).put("hands", listOf(hand, t("r12 J r1")).json()).put("laid0", JSONArray()).put("laid1", JSONArray())
        }
        val groups = Phases.find(hand, 1)!!
        assertFalse(g.act(0, action("hit") { put("c", hand[0]).put("o", 0).put("g", 0) }))
        assertFalse(g.act(0, action("lay") { put("g", listOf(Group(Kind.SET, t("r3 b3 v3")), Group(Kind.SET, t("r12 J r1"))).array()) }))
        assertTrue(g.act(0, action("lay") { put("g", groups.array()) }))
        val left = g.viewFor(0).list("hand")
        val nine = left.first { it % 12 == 8 }
        assertTrue(g.act(0, action("hit") { put("c", nine).put("o", 0).put("g", groups.indexOfFirst { it.number == 9 }) }))
        // La carte Passe : je rejoue.
        assertTrue(g.act(0, action("discard") { put("c", 104) }))
        assertEquals(0, g.viewFor(0).getInt("turn"))
        assertFalse(g.act(0, action("take")))
        val h = edit(g, d) { put("drawn", true) }
        assertTrue(h.act(0, action("discard") { put("c", t("j1")[0]) }))
        val r = h.viewFor(0).getJSONObject("result")
        assertEquals(listOf(0, 40), r.list("cost"))
        assertEquals(listOf(1, 0), h.viewFor(0).list("scores"))
        assertEquals(listOf(2, 1), h.viewFor(0).list("phases"))
    }

    // ------------------------------------------------------------ Cribbage

    /** « 5p Vc Rt » : rang puis pique, coeur, trèfle ou carreau. */
    private fun k(text: String) = text.split(" ").map { listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "V", "D", "R").indexOf(it.dropLast(1)) + "pctk".indexOf(it.last()) * 13 }
    private fun total(hand: String, cut: String, crib: Boolean = false) = Score.hand(k(hand), k(cut)[0], crib).sumOf { it.points }

    @Test fun `cribbage, decompte des mains`() {
        assertEquals(29, total("5p 5c 5t Vk", "5k"))
        assertEquals(28, total("5p 5c 5t 5k", "Rk"))
        assertEquals(24, total("4p 4c 5t 6k", "5k"))
        assertEquals(14, total("7p 7c 8t 9k", "Ac"))
        assertEquals(4, total("2p 4p 8p Rp", "6c"))
        assertEquals(5, total("2p 4p 8p Rp", "Vp"))
        assertEquals(0, total("2p 4c 6t 8k", "Rc"))
        // Dans le crib, il faut les cinq cartes.
        assertEquals(0, total("2p 4p 8p Rp", "6c", crib = true))
        assertEquals(1, Score.hand(k("Vk 2p 4t 8c"), k("Rk")[0], false).first { "Valet" in it.text }.points)
    }

    @Test fun `cribbage, points en jouant`() {
        fun peg(text: String) = Score.peg(k(text)).sumOf { it.points }
        assertEquals(2, peg("8t 7c"))
        assertEquals(3, peg("8t 7c 6p"))
        assertEquals(4, peg("8t 7c 6p 9c"))
        assertEquals(2, peg("8t 7c 6p 10c"))
        assertEquals(5, peg("4p 6c 5t")) // quinze et suite de 3
        assertEquals(6, peg("3p 3c 3t"))
        assertEquals(12, peg("3p 3c 3t 3k"))
        assertEquals(3, peg("4p 4c 5t 6k"))
        assertEquals(2, peg("2p 4c 9t"))
    }

    @Test fun `cribbage, dernier a poser et trente et un`() {
        val g = edit(create("cribbage", 121, 2), def("cribbage")) {
            put("turn", 0).put("starter", 0).put("cut", k("2k")[0]).put("hands", listOf(k("10p Rc"), k("9t")).json()).put("kept", listOf(k("10p Rc 8c 3c"), k("9t 7c 7p 7t")).json())
                .put("crib", k("Ap Ac At Ak").json()).put("played", k("8c 7c").json()).put("by", listOf(0, 1).json()).put("from", 0)
        }
        // 15 + 10 = 25, personne ne peut plus poser : un point, et on repart de zéro chez l'autre.
        assertTrue(g.act(0, action("card") { put("c", k("10p")[0]) }))
        assertEquals(listOf(1, 0), g.viewFor(0).list("scores"))
        assertEquals(1, g.viewFor(0).getInt("turn"))
        assertEquals(3, g.viewFor(0).getInt("from"))
        assertTrue(g.act(1, action("card") { put("c", k("9t")[0]) }))
        assertTrue(g.act(0, action("card") { put("c", k("Rc")[0]) }))
        val r = g.viewFor(0).getJSONObject("result")
        assertEquals("show", r.getString("type"))
        assertEquals(3, r.getJSONArray("steps").length())
        assertEquals(12, r.getJSONArray("steps").getJSONObject(2).getInt("points"))
    }
}
