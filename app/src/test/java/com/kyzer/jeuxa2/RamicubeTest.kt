package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.net.SoloSession
import com.kyzer.jeuxa2.ramicube.Board
import com.kyzer.jeuxa2.ramicube.Rack
import com.kyzer.jeuxa2.ramicube.RamiBot
import com.kyzer.jeuxa2.ramicube.RamiGame
import com.kyzer.jeuxa2.ramicube.RamiPhase
import com.kyzer.jeuxa2.ramicube.RamiView
import com.kyzer.jeuxa2.ramicube.RamicubeDef
import com.kyzer.jeuxa2.ramicube.Referee
import com.kyzer.jeuxa2.ramicube.Rows
import com.kyzer.jeuxa2.ramicube.Sets
import com.kyzer.jeuxa2.ramicube.Solver
import com.kyzer.jeuxa2.ramicube.TILES
import com.kyzer.jeuxa2.ramicube.Verdict
import com.kyzer.jeuxa2.ramicube.json
import com.kyzer.jeuxa2.ramicube.penalty
import com.kyzer.jeuxa2.ramicube.sets
import com.kyzer.jeuxa2.ramicube.tiles
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class RamicubeTest {
    /** "n5 r12 J b3' " : couleur et numero, ' pour le second exemplaire, J et K pour les jokers. */
    private fun t(text: String) = text.trim().split(" ").filter { it.isNotEmpty() }.map {
        if (it == "J") 104 else if (it == "K") 105
        else "nrbo".indexOf(it[0]) * 13 + it.drop(1).trimEnd('\'').toInt() - 1 + if (it.endsWith("'")) 52 else 0
    }
    private fun rows(vararg lines: String): Rows = lines.map { l -> l.split("|").map { t(it) } }
    private fun RamiGame.view(p: Int) = RamiView.from(JSONObject(viewFor(p).toString()))
    private fun a(type: String, rows: Rows? = null, n: Int? = null) = JSONObject().put("t", type).apply { rows?.let { put("table", it.json()) }; n?.let { put("n", it) } }

    private fun rigged(r0: List<Int>, r1: List<Int>, table: Rows = emptyList(), opened: Boolean = true, pool: Int = 20, target: Int = 100, scores: List<Int> = listOf(0, 0)): RamiGame {
        val left = (0 until TILES).toList() - r0.toSet() - r1.toSet() - table.tiles.toSet()
        val s = RamiGame(random = Random(1)).save()
            .put("racks", JSONArray(listOf(JSONArray(r0), JSONArray(r1)))).put("table", table.json()).put("pool", JSONArray(left.take(pool)))
            .put("opened", JSONArray(listOf(opened, opened))).put("turn", 0).put("target", target).put("scores", JSONArray(scores))
        return RamiGame.restore(JSONObject(s.toString()))
    }

    @Test fun `combinaisons valables`() {
        for (ok in listOf("r1 r2 r3", "n11 n12 n13", "n7 r7 b7", "n7 r7 b7 o7", "r3 J r5", "J r2 r3", "n7 J K", "o5 o4 o3", "b1 b2 b3 b4 b5 b6 b7 b8 b9 b10 b11 b12 b13"))
            if (!Sets.valid(t(ok))) throw AssertionError(ok)
        for (no in listOf("r1 r2", "r12 r13 r1", "n7 r7 r7'", "r3 r3' r4", "r3 b4 r5", "n7 r7 b7 o7 J", "r3 J r6", "J K", "r1 r2 r4"))
            if (Sets.valid(t(no))) throw AssertionError(no)
    }

    @Test fun `le joker prend la valeur de la tuile remplacee`() {
        assertEquals(33, Sets.read(t("r10 r11 J"))!!.value)
        assertEquals(30, Sets.read(t("J r10 r11"))!!.value)
        // Au bout du jeu, le joker passe devant.
        assertEquals(t("J r12 r13"), Sets.read(t("r12 r13 J"))!!.tiles)
        assertEquals(t("r3 J r5"), Sets.read(t("r5 J r3"))!!.tiles)
        assertEquals(21, Sets.read(t("n7 r7 J"))!!.value)
        // Une tuile deplace le joker qui tenait sa place : on peut alors le reprendre.
        assertEquals(t("r5 r6 r7 J"), Sets.read(t("r5 J r7 r6"))!!.tiles)
    }

    @Test fun `ajouter un double coupe la suite en deux`() {
        assertEquals(listOf(t("r3 r4 r5'"), t("r5 r6 r7")), Sets.split(t("r3 r4 r5 r6 r7 r5'"), t("r5'")[0]))
        assertNull(Sets.split(t("r3 r4 r5 r6 r5'"), t("r5'")[0]))
    }

    private fun one(text: String) = t(text)[0]

    @Test fun `prendre une tuile au milieu d'une suite la coupe en deux`() {
        val table = rows("n1 b1 o1 | r1 r2 r3 r4 r5 r6 r7 | n9 b9 o9", "r9 r10 r11")
        // A part, vers une autre combinaison (avant ou apres dans la meme rangee, ou ailleurs), ou de retour en main.
        assertEquals(rows("n1 b1 o1 | r1 r2 r3 | r5 r6 r7 | n9 b9 o9", "r9 r10 r11 | r4"), Board.moveApart(table, one("r4"), t("r4"), 1, 1))
        assertEquals(rows("n1 b1 o1 | r1 r2 r3 | r5 r6 r7 | r4 | n9 b9 o9", "r9 r10 r11"), Board.moveApart(table, one("r4"), t("r4"), 0, 2))
        assertEquals(rows("n4 r4 b4 | r1 r2 r3 | r5 r6 r7"), Board.move(rows("n4 b4 | r1 r2 r3 r4 r5 r6 r7"), one("r4"), 0, 0, 2))
        assertEquals(rows("r1 r2 r3 | r5 r6 r7 | n4 r4 b4"), Board.move(rows("r1 r2 r3 r4 r5 r6 r7 | n4 b4"), one("r4"), 0, 1, 2))
        assertEquals(rows("r1 r2 r3 | r5 r6 r7"), Board.take(rows("r1 r2 r3 r4 r5 r6 r7"), one("r4")))
        // Meme quand un morceau est trop court pour etre valable.
        assertEquals(rows("r3 r4 | r6 r7"), Board.take(rows("r3 r4 r5 r6 r7"), one("r5")))
        assertEquals(rows("r3 | r5"), Board.take(rows("r3 J r5"), 104))
    }

    @Test fun `pas de coupe au bout d'une suite, dans un groupe, ni si la tuile y revient`() {
        assertEquals(rows("r2 r3 r4"), Board.take(rows("r1 r2 r3 r4"), one("r1")))
        assertEquals(rows("r1 r2 r3"), Board.take(rows("r1 r2 r3 r4"), one("r4")))
        assertEquals(rows("n7 b7 o7"), Board.take(rows("n7 r7 b7 o7"), one("r7")))
        assertEquals(rows("n7 K"), Board.take(rows("n7 J K"), 104))
        for (at in 0..5) assertEquals(rows("r3 r4 r5 r6 r7"), Board.move(rows("r3 r4 r5 r6 r7"), one("r5"), 0, 0, at))
    }

    @Test fun `combler le trou recolle les deux morceaux`() {
        val cut = rows("n1 b1 o1 | r3 r4 | r6 r7")
        for ((set, at) in listOf(1 to 2, 2 to 0)) for (tile in listOf("r5", "r5'"))
            assertEquals(rows("n1 b1 o1 | r3 r4 $tile r6 r7"), Board.insert(cut, one(tile), 0, set, at))
        assertEquals(rows("r3 J r5"), Board.insert(rows("r3 | r5"), 104, 0, 0, 1))
        // Deux suites valables restent separees, et une voisine que rien n'obligeait a rejoindre aussi.
        assertEquals(rows("r1 r2 r3 r4 | r5 r6 r7"), Board.insert(rows("r1 r2 r3 | r5 r6 r7"), one("r4"), 0, 0, 3))
        assertEquals(rows("r2 r3 r4 r5 | r6"), Board.insert(rows("r3 r4 r5 | r6"), one("r2"), 0, 0, 0))
    }

    /** 20 000 deplacements au hasard : aucune tuile perdue ni doublee, et les coupes ne debordent jamais de l'ecran. */
    @Test fun `deplacements au hasard`() {
        val rnd = Random(7)
        repeat(200) {
            var table = rows("r1 r2 r3 r4 r5 r6 r7 | n9 b9 o9", "b3 b4 J b6 b7 b8 | n4 r4' b4' o4", "o1 o2 o3 o4' o5 | K n11 n12 n13")
            val all = table.tiles.sorted()
            repeat(100) {
                val tile = all[rnd.nextInt(all.size)]
                val row = rnd.nextInt(table.size)
                val set = rnd.nextInt(table[row].size + 1)
                table = if (set < table[row].size && rnd.nextBoolean()) Board.move(table, tile, row, set, rnd.nextInt(table[row][set].size + 1))
                else Board.moveApart(table, tile, listOf(tile), row, set)
                assertEquals(all, table.tiles.sorted())
                val (fitted, zoom) = Board.fit(table)
                assertEquals(all, fitted.tiles.sorted())
                assertTrue(fitted.size <= zoom.rows && fitted.all { Board.width(it) <= zoom.columns })
                table = fitted.filter { it.isNotEmpty() }
            }
        }
    }

    @Test fun `combinaisons formees sur le chevalet`() {
        val line: List<Int?> = t("n2 r3 r4 r5") + listOf(null) + t("n7 b7 o7 r1")
        assertEquals(listOf(1..3, 5..7), Sets.formed(line))
        // Une suite dans le desordre n'est pas formee.
        assertTrue(Sets.formed(t("r4 r3 r5")).isEmpty())
    }

    @Test fun `glisser une combinaison entiere`() {
        val group = t("r5 r6 r7")
        // Elle prolonge la suite : tout y entre, dans l'ordre.
        assertEquals(group, Board.accepted(t("r2 r3 r4"), group, group[1]))
        assertEquals(rows("n1 b1 o1", "r2 r3 r4 r5 r6 r7 | n9 b9 o9"), Board.join(rows("n1 b1 o1", "r2 r3 r4 | n9 b9 o9"), group, 1, 0))
        // Seule la tuile tenue y a sa place.
        assertEquals(t("r7"), Board.accepted(t("n7 b7 o7"), group, t("r7")[0]))
        // Rien n'y entre : la combinaison ira a part.
        assertNull(Board.accepted(t("n7 b7 o7"), group, t("r5")[0]))
        assertNull(Board.accepted(t("r7'"), group, t("r5")[0]))
        assertEquals(rows("n7 b7 o7 | r5 r6 r7"), Board.add(rows("n7 b7 o7"), group, 0, 1))
    }

    @Test fun `chevalet`() {
        // Une tuile jouee laisse un trou, et y revient si le coup est annule.
        val rack = t("n1 r5 b9")
        val line = Rack.sync(emptyList(), rack)
        assertEquals(32, line.size)
        assertEquals(listOf(rack[0], null, rack[2]), Rack.sync(line, rack - rack[1]).take(3))
        assertEquals(line, Rack.sync(line, rack))
        // Poser sur une tuile pousse les voisines vers le trou le plus proche.
        assertEquals(listOf(rack[2], rack[0], rack[1], null), Rack.place(line, rack[2], 0).take(4))
        assertEquals(t("n1 n2 n3") + listOf(null) + t("r7 r8"), Rack.byRuns(t("r8 n3 n1 r7 n2")).take(6))
        assertEquals(t("n7 r7 b7"), Rack.byGroups(t("r7 b7 n12 n7 r1")).filterNotNull().drop(1).take(3))
        val random = Random(4)
        repeat(500) {
            val tiles = (0 until TILES).shuffled(random).take(1 + random.nextInt(60))
            for (l in listOf(Rack.byRuns(tiles), Rack.byGroups(tiles), Rack.sync(emptyList(), tiles))) {
                assertEquals(Rack.columns(tiles.size) * 2, l.size)
                assertEquals(tiles.toSet(), l.filterNotNull().toSet())
                assertEquals(tiles.size, l.filterNotNull().size)
                val moved = Rack.place(l, tiles[0], random.nextInt(l.size))
                assertEquals(tiles.toSet(), moved.filterNotNull().toSet())
                assertEquals(l.size, moved.size)
            }
        }
    }

    @Test fun `arbitre`() {
        val table = rows("r3 r4 r5 r6", "n9 b9 o9")
        val rack = t("r7 n10 n11 n12 b1")
        fun check(draft: Rows, opened: Boolean = true) = Referee.check(table, rack, opened, draft)
        assertEquals(Verdict.Fine, check(rows("r3 r4 r5 r6 r7", "n9 b9 o9")))
        assertEquals(Verdict.Nothing, check(table))
        assertTrue(check(rows("r3 r4 r5", "n9 b9 o9")) is Verdict.Wrong) // tuile disparue
        assertTrue(check(rows("r3 r4 r5 r6 r8", "n9 b9 o9")) is Verdict.Wrong) // tuile d'ailleurs
        assertTrue(check(rows("r3 r4 r5 r6 r7 r7", "n9 b9 o9")) is Verdict.Wrong) // tuile doublee
        assertTrue(check(rows("r3 r4 r5 r6 | b1", "n9 b9 o9")) is Verdict.Wrong)
        // Premiere pose : 33 points avec ses tuiles, sans toucher a la table.
        assertEquals(Verdict.Fine, check(rows("r3 r4 r5 r6 | n10 n11 n12", "n9 b9 o9"), opened = false))
        assertTrue(check(rows("r3 r4 r5 r6 r7", "n9 b9 o9"), opened = false) is Verdict.Wrong)
        assertTrue(check(rows("r3 r4 r5 r6 r7 | n10 n11 n12", "n9 b9 o9"), opened = false) is Verdict.Wrong)
        assertEquals(Verdict.Wrong("Première pose : 6 points sur 30."), Referee.check(emptyList(), t("r1 r2 r3"), false, rows("r1 r2 r3")))
    }

    @Test fun `la table tient toujours a l'ecran`() {
        val random = Random(5)
        repeat(300) {
            var rows: Rows = emptyList()
            val bag = (0 until TILES).shuffled(random).toMutableList()
            while (bag.size >= 4) {
                val set = List(3 + random.nextInt(2)) { bag.removeAt(0) }
                val r = random.nextInt(rows.size + 1)
                rows = Board.fit(Board.add(rows, set, r, random.nextInt(4))).first
                val (again, zoom) = Board.fit(rows)
                assertTrue(again.size <= zoom.rows && again.all { Board.width(it) <= zoom.columns })
                assertEquals(rows, again) // Une disposition deja bonne ne bouge pas.
            }
            assertEquals(TILES - bag.size, rows.tiles.toSet().size)
        }
    }

    @Test fun `coup en direct, validation, pioche`() {
        val g = rigged(t("r7 n1 b2"), t("b5 o6"), rows("r3 r4 r5 r6"))
        val n = g.view(0).turnNo
        val draft = rows("r3 r4 r5 r6 r7")
        assertFalse(g.act(1, a("draft", draft, n)))
        assertTrue(g.act(0, a("draft", draft, n)))
        assertEquals(draft, g.view(1).draft)
        assertEquals(2, g.view(1).oppCount)
        assertEquals(3, g.view(0).rack.size)
        assertFalse(g.act(0, a("commit", rows("r3 r4 r5 r6 r7 n1"), n)))
        assertTrue(g.act(0, a("commit", draft, n)))
        assertEquals(1, g.view(0).turn)
        assertEquals(t("n1 b2"), g.view(0).rack)
        assertNull(g.view(1).draft)
        // Un message en retard, du tour d'avant, est ignore.
        assertFalse(g.act(1, a("draw", n = n)))
        assertTrue(g.act(1, a("draw", n = n + 1)))
        assertEquals(3, g.view(1).rack.size)
        assertNotNull(g.view(1).drawn)
        assertNull(g.view(0).drawn)
    }

    @Test fun `temps ecoule`() {
        // Coup en ordre : valide.
        var g = rigged(t("r7 n1"), t("b5"), rows("r3 r4 r5 r6"))
        g.act(0, a("draft", rows("r3 r4 r5 r6 r7")))
        g.playForTimeout()
        assertEquals(5, g.view(0).table.tiles.size)
        assertTrue(g.view(0).eventAuto)
        // Table en desordre : elle revient comme avant, et une tuile de plus.
        g = rigged(t("r7 n1"), t("b5"), rows("r3 r4 r5 r6"))
        g.act(0, a("draft", rows("r3 r4 | r5 r6 r7")))
        g.playForTimeout()
        assertEquals(rows("r3 r4 r5 r6"), g.view(0).table)
        assertEquals(3, g.view(0).rack.size)
        assertEquals(1, g.view(0).turn)
    }

    @Test fun `fin de manche et de partie`() {
        // 5 + 6 + joker 30 = 41 points.
        fun play(target: Int, scores: List<Int> = listOf(0, 0)) = rigged(t("r7"), t("b5 o6 J"), rows("r3 r4 r5 r6"), target = target, scores = scores).apply { act(0, a("commit", rows("r3 r4 r5 r6 r7"))) }
        play(100).view(0).let { v ->
            assertEquals(RamiPhase.HAND_OVER, v.phase)
            assertEquals(listOf(41, 0), v.scores)
            assertEquals(0, v.scoreBefore(0))
            assertEquals(3, v.result!!.racks[1].size)
        }
        assertEquals(RamiPhase.MATCH_OVER, play(100, listOf(60, 90)).view(0).phase)
        assertEquals(RamiPhase.MATCH_OVER, play(1).view(0).phase)
        assertEquals(RamiPhase.HAND_OVER, play(3).view(0).phase)
        // Egalite apres la derniere manche : on en joue une de plus.
        assertEquals(RamiPhase.HAND_OVER, play(1, listOf(0, 41)).view(0).phase)
    }

    @Test fun `pioche vide`() {
        val g = rigged(t("r1"), t("b5 o6"), pool = 0)
        g.act(0, a("draw"))
        assertEquals("pass", g.view(0).eventType)
        g.act(1, a("draw"))
        val r = g.view(0).result!!
        assertFalse(r.out)
        assertEquals(listOf(0, 10), listOf(r.winner, r.points))
    }

    /** Verifie le chercheur contre une recherche exhaustive, sur de petites mains au hasard. */
    @Test fun `le chercheur trouve toujours le mieux`() {
        fun brute(tiles: List<Int>, must: Set<Int>): Int {
            val sets = (1 until (1 shl tiles.size)).filter { Integer.bitCount(it) in 3..tiles.size }
                .filter { m -> Sets.valid(tiles.filterIndexed { i, _ -> m shr i and 1 == 1 }) }
            val need = tiles.indices.filter { tiles[it] in must }.fold(0) { m, i -> m or (1 shl i) }
            var best = -1
            val seen = HashSet<Int>()
            fun walk(used: Int) {
                if (!seen.add(used)) return
                if (used and need == need) best = maxOf(best, Integer.bitCount(used))
                for (s in sets) if (s and used == 0) walk(used or s)
            }
            walk(0)
            return best
        }
        val random = Random(11)
        var rearranged = 0
        repeat(400) { round ->
            // Peu de numeros, pour que les combinaisons soient nombreuses.
            val bag = (0 until 104).filter { it % 13 < 5 }.shuffled(random).toMutableList()
            if (round % 3 == 0) bag.add(0, 104)
            if (round % 9 == 0) bag.add(0, 105)
            val tiles = bag.take(11)
            // Une table qui existe vraiment : des combinaisons tirees de ces tuiles.
            val start = Solver.solve(emptyList(), tiles.take(8), Solver.Goal.TILES)!!
            val table = start.sets.flatten()
            val rack = tiles - table.toSet()
            val plan = Solver.solve(table, rack, Solver.Goal.TILES)!!
            assertTrue(plan.sets.all(Sets::valid))
            assertEquals(table.toSet() + plan.used, plan.sets.flatten().toSet())
            assertEquals(plan.sets.flatten().size, plan.sets.flatten().toSet().size)
            // Le joker peut etre garde expres : on ne compare que sans joker en main.
            if (rack.none { it >= 104 }) {
                assertEquals(brute(tiles, table.toSet()), plan.sets.flatten().size)
                if (plan.used.isNotEmpty()) rearranged++
            }
        }
        assertTrue(rearranged > 20)
    }

    @Test fun `le bot rearrange la table`() {
        // Prendre le 7 rouge du groupe et le 4 au bout de la suite pour finir ses tuiles.
        val table = rows("n7 r7 b7 o7", "r1 r2 r3 r4")
        val next = RamiBot.move(table, t("r5 r6"), true)!!
        assertEquals(10, next.tiles.size)
        assertEquals(Verdict.Fine, Referee.check(table, t("r5 r6"), true, next))
        assertNull(RamiBot.move(table, t("n1 b3"), true))
        assertNull(RamiBot.move(table, t("r5 b1 b2 b3"), false)) // Moins de 30 points : il ne peut pas ouvrir.
        assertNotNull(RamiBot.move(table, t("n10 n11 n12"), false))
    }

    /** Deux bots jouent des parties entieres : toujours des coups legaux, jamais de blocage, jamais de tuile perdue. */
    @Test fun `parties completes entre bots`() {
        var worst = 0L
        var most = 0
        var commits = 0
        repeat(40) { seed ->
            val g = RamiGame(if (seed % 2 == 0) 3 else 200, Random(seed.toLong()))
            var guard = 0
            while (!g.finished) {
                assertTrue(guard++ < 4_000)
                val s = g.save()
                val p = s.getInt("turn")
                if (s.getString("phase") != "PLAY") { g.act(0, a("ready")); g.act(1, a("ready")); continue }
                assertEquals(TILES, List(2) { s.getJSONArray("racks").getJSONArray(it).length() }.sum() + s.getJSONArray("pool").length() + g.view(0).table.tiles.size)
                assertTrue(g.view(0).table.sets.all(Sets::valid))
                most = maxOf(most, g.view(0).table.tiles.size)
                val at = System.nanoTime()
                val move = RamiBot.play(g.viewFor(p))!!
                worst = maxOf(worst, System.nanoTime() - at)
                if (move.getString("t") == "commit") commits++
                assertTrue(g.act(p, move))
                if (seed % 7 == 0) assertEquals(g.view(0), RamiGame.restore(JSONObject(g.save().toString())).view(0))
            }
        }
        println("     le plus long coup du bot : ${worst / 1_000_000} ms ; $most tuiles sur la table ; $commits poses")
    }

    @Test fun `partie contre le bot dans une vraie session`() {
        val views = java.util.concurrent.LinkedBlockingQueue<JSONObject>()
        val solo = SoloSession(RamicubeDef, RamiBot, delayMs = 0, target = 1) { views += (it as SessionState.Playing).view }
        while (true) {
            val v = checkNotNull(views.poll(20, java.util.concurrent.TimeUnit.SECONDS)) { "partie bloquee" }
            if (v.getString("phase") == "MATCH_OVER") break
            RamiBot.play(v)?.let(solo::act)
        }
        solo.stop()
        assertEquals(30, 104.penalty)
    }
}
