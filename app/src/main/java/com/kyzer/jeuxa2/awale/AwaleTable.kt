package com.kyzer.jeuxa2.awale

import com.kyzer.jeuxa2.core.Common
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import com.kyzer.jeuxa2.scene.Act
import com.kyzer.jeuxa2.scene.Art
import com.kyzer.jeuxa2.scene.Backdrop
import com.kyzer.jeuxa2.scene.Camera
import com.kyzer.jeuxa2.scene.Cue
import com.kyzer.jeuxa2.scene.End
import com.kyzer.jeuxa2.scene.EndLine
import com.kyzer.jeuxa2.scene.Ink
import com.kyzer.jeuxa2.scene.Layout
import com.kyzer.jeuxa2.scene.Look
import com.kyzer.jeuxa2.scene.Mark
import com.kyzer.jeuxa2.scene.Next
import com.kyzer.jeuxa2.scene.Pick
import com.kyzer.jeuxa2.scene.Pt
import com.kyzer.jeuxa2.scene.Seat
import com.kyzer.jeuxa2.scene.Shade
import com.kyzer.jeuxa2.scene.Sprite
import com.kyzer.jeuxa2.scene.Table
import com.kyzer.jeuxa2.scene.Zone
import com.kyzer.jeuxa2.scene.matchTitle
import com.kyzer.jeuxa2.scene.plural
import com.kyzer.jeuxa2.scene.said
import com.kyzer.jeuxa2.scene.send
import com.kyzer.jeuxa2.scene.waitingText
import com.kyzer.jeuxa2.scene.won
import org.json.JSONObject
import java.util.Random
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

object AwaleTable : Layout {
    override val def get() = AwaleDef

    // Mesures du plateau 3D.
    private const val GAP = .9f
    private const val ROW = .64f
    private const val HOLE = .415f
    private const val DEEP = .33f
    private const val STORE = 3.09f
    private const val SEED = .122f

    /** Place [r] vue par le joueur : 0 à 5 en bas de gauche à droite, 6 à 11 en haut de droite à gauche. */
    private fun x(r: Int) = ((if (r < 6) r else 11 - r) - 2.5f) * GAP
    private fun y(r: Int) = if (r < 6) -ROW else ROW

    /** Graines posées dans un trou : elles tombent au fond et se poussent, toujours pareil pour un même nombre. */
    private val piles = HashMap<Int, List<FloatArray>>()

    @Synchronized
    private fun pile(n: Int) = piles.getOrPut(n) {
        val rnd = Random(n * 7L + 3)
        val p = List(n) { FloatArray(3).also { a -> a[0] = rnd.nextFloat() * .4f - .2f; a[1] = rnd.nextFloat() * .4f - .2f; a[2] = .1f + it * .05f } }
        repeat(if (n < 20) 500 else 200) {
            for (a in p.indices) {
                p[a][2] -= .007f
                for (b in 0 until a) {
                    val dx = p[a][0] - p[b][0]
                    val dy = p[a][1] - p[b][1]
                    val dz = p[a][2] - p[b][2]
                    val l = sqrt(dx * dx + dy * dy + dz * dz) + 1e-5f
                    if (l < 2 * SEED) {
                        val k = (2 * SEED - l) / l / 2
                        p[a][0] += dx * k; p[a][1] += dy * k; p[a][2] += dz * k
                        p[b][0] -= dx * k; p[b][1] -= dy * k; p[b][2] -= dz * k
                    }
                }
                var d = hypot(p[a][0], p[a][1])
                val most = HOLE - SEED * .95f
                if (d > most) {
                    p[a][0] *= most / d
                    p[a][1] *= most / d
                    d = most
                }
                val floor = -DEEP * (1 - (d / HOLE).pow(2.6f)) + SEED * (1 + .35f * (d / HOLE) * (d / HOLE))
                p[a][2] = maxOf(p[a][2], floor)
            }
        }
        p
    }

    /** Dans le grenier, chaque graine garde sa place : deux par rangée, puis une deuxième couche. */
    private fun shelf(k: Int): FloatArray {
        val layer = k / 14
        val i = k % 14
        return floatArrayOf((if (i % 2 == 0) -.13f else .13f) + (i * 37 % 5 - 2) * .012f + layer * .03f, -.72f + (i / 2) * .235f + (i % 2) * .06f + layer * .07f, -.16f + layer * .19f)
    }

    private fun seed(id: Int, x: Float, y: Float, z: Float, delay: Int): Sprite {
        val at = Camera.at(x, y, z)
        val art = listOf(Art.GRAINE1, Art.GRAINE2, Art.GRAINE1, Art.GRAINE3)[id % 4]
        return Sprite("s$id", Look.Piece(art), at.x, at.y, 2 * SEED * Camera.scale(y, z) * 1.03f, tilt = id * 47f % 360, z = 100 + (z * 100).toInt() - (y * 10).toInt(), delay = delay)
    }

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val c = Common(view)
        val holes = view.lists("holes")
        val stores = view.lists("stores")
        val board = holes.map { it.size }.toIntArray()
        val rel = { h: Int -> (h - c.me * 6 + 12) % 12 }
        val abs = { r: Int -> (r + c.me * 6) % 12 }

        val sown = if (c.eventType == "sow") c.event.list("seeds") else emptyList()
        val taken = if (c.eventType == "sow") c.event.list("won") else emptyList()
        val sowMs = sown.size * AwaleRules.SEED_MS.toInt()
        fun delay(id: Int) = if (id in taken) sowMs + 250 else sown.indexOf(id).let { if (it < 0) 0 else it * AwaleRules.SEED_MS.toInt() }
        val sprites = mutableListOf<Sprite>()
        for (h in 0..11) pile(board[h]).forEachIndexed { i, s -> sprites += seed(holes[h][i], x(rel(h)) + s[0], y(rel(h)) + s[1], s[2], delay(holes[h][i])) }
        for (p in 0..1) stores[p].forEachIndexed { i, id -> shelf(i).let { s -> sprites += seed(id, (if (p == c.me) STORE else -STORE) + s[0], s[1], s[2], delay(id)) } }

        val marks = mutableListOf<Mark>()
        val legal = if (c.myTurn) Awale.legal(board, c.me).map(rel) else emptyList()
        val chosen = pick.ids.firstOrNull()?.drop(1)?.toIntOrNull()?.takeIf { it in legal }
        val gain = chosen?.let { Awale.captures(board, abs(it)) }.orEmpty().map(rel)
        fun ring(r: Int, color: Long, thin: Boolean) {
            val at = Camera.at(x(r), y(r))
            val k = Camera.scale(y(r)) * HOLE
            marks += Mark.Ring(at.x, at.y, k + 2, k * Camera.FLAT + 1, color, thin = thin)
        }
        for (r in legal) if (r != chosen) ring(r, Ink.VERT, thin = true)
        for (r in gain) ring(r, Ink.ROSE, thin = false)
        var won = 0
        if (chosen != null) {
            ring(chosen, Ink.OR, thin = false)
            val path = Awale.path(chosen, board[abs(chosen)])
            won = board.copyOf().let { Awale.sow(it, abs(chosen)) }
            val ways = listOf(chosen) + path.take(11)
            marks += Mark.Trail(ways.flatMap { r ->
                val at = Camera.at(x(r), y(r))
                // On contourne les greniers aux deux bouts.
                if (r == 5 || r == 11) listOf(at, Camera.at(x(r) + if (r == 5) .52f else -.52f, 0f)) else listOf(at)
            }.let { if (ways.last() == 5 || ways.last() == 11) it.dropLast(1) else it })
            for ((r, n) in path.groupingBy { it }.eachCount()) Camera.at(x(r), y(r)).let { marks += Mark.Chip("+$n", it.x, it.y, 12f) }
        }
        for (r in 0..11) {
            val at = Camera.at(x(r), if (r < 6) -1.27f else 1.27f)
            marks += Mark.Chip("${board[abs(r)]}", at.x, at.y, 15f, if (r == chosen) Ink.ORANGE else if (r in gain) Ink.FUCHSIA else Ink.NUIT)
        }
        Camera.at(STORE, -1.28f).let { marks += Mark.Chip("${stores[c.me].size}", it.x, it.y, 17f) }
        Camera.at(-STORE, 1.24f).let { marks += Mark.Chip("${stores[c.opp].size}", it.x, it.y, 17f) }

        val zones = legal.map { r ->
            val at = Camera.at(x(r), y(r))
            Zone("h$r", at.x - 39, at.y - 40, 78f, 104f)
        }
        val starving = c.myTurn && Awale.holes(c.opp).all { board[it] == 0 }
        val note = when {
            chosen != null && gain.isEmpty() -> "Touche encore le trou, ou Semer"
            c.dealing -> if (c.starter == c.me) "Tu commences" else "$opponent commence"
            c.eventType == "sow" -> c.said(opponent, if (taken.isEmpty()) "semé ${plural(sown.size, "graine")}" else "récolté ${plural(taken.size, "graine")}")
            else -> null
        }
        return Table(
            Backdrop.AWALE, sprites, marks, zones, seat(c, stores, c.opp), seat(c, stores, c.me),
            prompt = when {
                chosen != null && won > 0 -> "Tu récoltes ${plural(won, "graine")}"
                chosen != null -> "Pas de récolte"
                starving -> "Nourris $opponent"
                c.myTurn -> "Choisis un trou"
                else -> waitingText(c, opponent)
            },
            note = note,
            acts = if (chosen == null) emptyList() else listOf(Act("sow", "Semer", Shade.EMERAUDE, if (won > 0) "récolte +$won" else plural(board[abs(chosen)], "graine"))),
            banner = if (taken.size >= 2) "+${taken.size}" else null,
            cue = if (c.dealing) Cue.NONE else if (taken.isEmpty()) Cue.CARD else Cue.KNOCK,
            end = end(c, stores, opponent, sowMs),
        )
    }

    private fun seat(c: Common, stores: List<List<Int>>, p: Int) = Seat(
        stores[p].size, "/ ${Awale.WIN}", if (c.target == 1) "graines récoltées" else plural(c.scores[p], "manche") + " sur ${c.target}", c.playing && c.turn == p, Look.Piece(Art.GRAINE1),
    )

    private fun end(c: Common, stores: List<List<Int>>, opponent: String, sowMs: Int): End? {
        if (c.result == null) return null
        val win = c.won()
        return End(
            title = c.matchTitle(opponent) ?: if (win == 0) "Égalité" else if (win > 0) "Tu gagnes la manche" else "$opponent gagne la manche",
            lines = listOf(c.opp to "Récolte de $opponent", c.me to "Ta récolte").map { (p, label) -> EndLine(label, emptyList(), "", "${stores[p].size}") },
            gain = "",
            summary = when {
                c.stage == Stage.MATCH_OVER && c.target == 1 -> "Il fallait ${Awale.WIN} graines sur ${Awale.SEEDS}."
                win == 0 -> "Personne ne marque : on rejoue la manche."
                else -> "Manches gagnées : toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}."
            },
            winner = win, over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready, delay = sowMs + 1500,
        )
    }

    override fun tap(view: JSONObject, pick: Pick, id: String) =
        if (pick.ids == listOf(id)) press(view, pick, "sow") else Next(pick.only(id))

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        val r = pick.ids.firstOrNull()?.drop(1)?.toIntOrNull() ?: return Next(pick)
        val c = Common(view)
        return Next(pick.none(), send(c, "sow") { put("h", (r + c.me * 6) % 12) })
    }

    override val icon = listOf(
        Triple(.3f, .36f, Art.GRAINE1), Triple(.62f, .3f, Art.GRAINE2), Triple(.46f, .62f, Art.GRAINE3), Triple(.76f, .62f, Art.GRAINE1), Triple(.2f, .7f, Art.GRAINE2),
    ).mapIndexed { i, (x, y, art) -> Sprite("$i", Look.Piece(art), x, y, .36f, z = i) }
}
