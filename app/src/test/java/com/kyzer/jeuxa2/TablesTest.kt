package com.kyzer.jeuxa2

import org.json.JSONArray
import com.kyzer.jeuxa2.core.Catalogue
import com.kyzer.jeuxa2.scene.CARD_W
import com.kyzer.jeuxa2.scene.Camera
import com.kyzer.jeuxa2.scene.HAND
import com.kyzer.jeuxa2.scene.Mark
import com.kyzer.jeuxa2.scene.Pick
import com.kyzer.jeuxa2.scene.Pt
import com.kyzer.jeuxa2.scene.SCENE_H
import com.kyzer.jeuxa2.scene.SCENE_W
import com.kyzer.jeuxa2.scene.Table
import com.kyzer.jeuxa2.scene.Tables
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs

/** Vérifie les écrans des nouveaux jeux sans téléphone : un joueur touche l'écran au hasard, contre le bot. */
class TablesTest {
    private val defs = Catalogue.games.drop(2)
    private val NULL = Regex("\\bnull\\b")

    private fun tidy(id: String, t: Table) {
        val keys = t.sprites.map { it.key }
        assertEquals("$id : objets en double ${keys.groupBy { it }.filter { it.value.size > 1 }.keys}", keys.size, keys.toSet().size)
        for (s in t.sprites) {
            assertTrue("$id : ${s.key} hors de l'écran (${s.x}, ${s.y})", s.x - s.w / 2 > -8 && s.x + s.w / 2 < SCENE_W + 8 && s.y - s.h / 2 > -8 && s.y + s.h / 2 < SCENE_H + 14)
            // Les plaques à gauche et les boutons à droite doivent rester libres.
            if (s.alpha > 0) assertTrue("$id : ${s.key} sous les plaques (${s.x})", s.x - s.w / 2 > 101 && s.x + s.w / 2 < 748)
        }
        t.hand?.let { h ->
            assertTrue("$id : carte en double dans la main", h.cards.toSet().size == h.cards.size && h.cards.none { "c$it" in keys })
            for (i in h.cards.indices) {
                val at = h.fan.slot(i, h.cards.size)
                assertTrue("$id : main de ${h.cards.size} cartes trop large", at.x > 101 && at.x + CARD_W < 740)
                for (s in t.sprites) if (s.alpha > 0 && (s.tap || s.drag)) assertTrue("$id : ${s.key} sous ma main", s.x + s.w / 2 < at.x + 4 || s.x - s.w / 2 > at.x + CARD_W - 4 || s.y + s.h / 2 < at.y + 4)
            }
        }
        for (m in t.marks) if (m is Mark.Chip) assertTrue("$id : ${m.text} hors de l'écran", m.x in 100f..748f && m.y in 6f..386f)
        assertTrue("$id : trop de boutons", t.acts.size + t.tools.size <= 4)
        for (text in listOf(t.prompt, t.note.orEmpty(), t.opp.sub, t.me.sub) + t.acts.flatMap { listOf(it.label, it.detail.orEmpty()) }) assertTrue("$id : texte vide ou null : $text", !NULL.containsMatchIn(text))
        t.end?.let { e -> assertTrue(e.lines.size in 0..3 && !NULL.containsMatchIn(e.summary + e.title + e.lines.joinToString { it.detail + it.label })) }
    }

    @Test fun `un joueur qui touche au hasard finit chaque partie, sans coup refuse`() {
        for (def in defs) for (seed in 1L..4L) {
            val layout = Tables.find(def.id)!!
            val rnd = Random(seed * 97)
            val g = def.create(def.targets.first())
            var pick = Pick()
            var touches = 0
            var turn = -1
            while (!g.finished) {
                check(++touches < 60_000) { "${def.id} : bloqué, ${layout.table(g.viewFor(0), pick, "Charlie").prompt}" }
                val v = JSONObject(g.viewFor(0).toString())
                if (v.getInt("turnNo") != turn) {
                    turn = v.getInt("turnNo")
                    pick = pick.none()
                }
                val t = layout.table(v, pick, "Charlie")
                tidy(def.id, t)
                // Le bot d'abord, s'il a quelque chose à faire.
                val bot = def.bot!!.play(JSONObject(g.viewFor(1).toString()))
                if (bot != null && (v.getInt("turn") == 1 || v.getString("phase") != "PLAY" || rnd.nextInt(4) == 0)) {
                    assertTrue(g.act(1, bot))
                    continue
                }
                if (t.end != null) {
                    g.act(0, JSONObject().put("t", "ready"))
                    continue
                }
                val able = t.sprites.filter { it.tap || it.drag }
                val next = when {
                    // Un joueur maladroit, mais qui finit par appuyer sur les boutons.
                    t.acts.any { it.on } && rnd.nextInt(3) == 0 -> layout.press(v, pick, t.acts.filter { it.on }.let { it[rnd.nextInt(it.size)] }.id)
                    t.tools.isNotEmpty() && rnd.nextInt(12) == 0 -> layout.press(v, pick, t.tools[rnd.nextInt(t.tools.size)].id)
                    t.hand != null && t.hand!!.cards.isNotEmpty() && rnd.nextInt(3) > 0 -> {
                        // Une carte de la main : touchée, ou glissée sur une zone.
                        val id = "c${t.hand!!.cards.let { it[rnd.nextInt(it.size)] }}"
                        val z = t.zones.takeIf { it.isNotEmpty() && rnd.nextBoolean() }?.let { it[rnd.nextInt(it.size)] }
                        if (z != null) layout.drop(v, pick, id, z.id) else layout.tap(v, pick, id)
                    }
                    rnd.nextInt(5) == 0 && able.any { it.drag } -> {
                        val s = able.filter { it.drag }.let { it[rnd.nextInt(it.size)] }
                        val id = t.hit(Pt(s.x, s.y), dragOnly = true) ?: continue
                        val z = t.zones.takeIf { it.isNotEmpty() }?.let { it[rnd.nextInt(it.size)] }
                        layout.drop(v, pick, id, z?.let { t.drop(Pt(it.x + it.w / 2, it.y + it.h / 2)) } ?: HAND.takeIf { s.hold })
                    }
                    else -> {
                        val spots = able.map { Pt(it.x, it.y) } + t.zones.filter { it.tap }.map { Pt(it.x + it.w / 2, it.y + it.h / 2) }
                        val p = if (spots.isEmpty() || rnd.nextInt(10) == 0) Pt(rnd.nextFloat() * SCENE_W, rnd.nextFloat() * SCENE_H) else spots[rnd.nextInt(spots.size)]
                        layout.tap(v, pick, t.hit(p) ?: continue)
                    }
                }
                pick = next.pick
                next.send?.let { assertTrue("${def.id} : l'écran envoie un coup refusé : $it", g.act(0, it)) }
            }
            tidy(def.id, layout.table(g.viewFor(0), pick, "Charlie"))
            tidy(def.id, layout.table(g.viewFor(1), Pick(), "Charlie"))
        }
    }

    @Test fun `la camera est celle des images 3D`() {
        // Positions relevées dans Blender (outils/decor/plateaux.py).
        for ((world, screen) in listOf(
            Triple(0f, 0f, 0f) to (422f to 195f), Triple(-2.25f, -.64f, 0f) to (222.45f to 248.05f), Triple(3.09f, 1.28f, 0f) to (684.5f to 93.6f), Triple(-1.6975f, 1.6975f, .036f) to (278.8f to 60.3f),
        )) {
            val p = Camera.at(world.first, world.second, world.third)
            assertTrue("$world : $p au lieu de $screen", abs(p.x - screen.first) < 1.2f && abs(p.y - screen.second) < 1.2f)
        }
        assertEquals(null, Tables.find("gin-rami"))
    }

    @Test fun `backgammon, une couleur par joueur et deux des pour un double`() {
        val game = Catalogue.games.first { it.id == "backgammon" }.create(5)
        fun colors(player: Int) = Tables.find("backgammon")!!.table(game.viewFor(player), Pick(), "Charlie").sprites
            .filter { it.key.startsWith("m") }.associate { it.key to it.look }
        val mine = colors(0)
        assertTrue("les deux ecrans montrent les memes couleurs", mine.isNotEmpty() && mine == colors(1))
        assertTrue("une couleur par joueur", (0..1).map { p -> mine.filterKeys { it.startsWith("m$p-") }.values.toSet() }.let { (a, b) -> a.size == 1 && b.size == 1 && a != b })
        // Un double : deux des, utilises moitie par moitie.
        val expected = listOf("..", "/.", "X.", "X/", "XX")
        for (used in 0..4) {
            val v = JSONObject(game.viewFor(0).toString()).put("turn", 0).put("step", "MOVE").put("rolled", JSONArray(listOf(3, 3))).put("left", JSONArray(List(4 - used) { 3 }))
            val dice = Tables.find("backgammon")!!.table(v, Pick(), "Charlie").sprites.filter { it.key.startsWith("d") }.sortedBy { it.key }
            assertTrue("$used coups", dice.joinToString("") { if (it.dim) "X" else if (it.half) "/" else "." } == expected[used])
        }
        val v = JSONObject(game.viewFor(0).toString()).put("turn", 0).put("step", "MOVE").put("rolled", JSONArray(listOf(3, 5))).put("left", JSONArray(listOf(5)))
        val dice = Tables.find("backgammon")!!.table(v, Pick(), "Charlie").sprites.filter { it.key.startsWith("d") }.sortedBy { it.key }
        assertTrue(dice.map { it.dim } == listOf(true, false) && dice.none { it.half })
    }
}
