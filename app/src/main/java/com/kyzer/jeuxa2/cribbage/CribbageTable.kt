package com.kyzer.jeuxa2.cribbage

import com.kyzer.jeuxa2.core.Common
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import com.kyzer.jeuxa2.scene.Act
import com.kyzer.jeuxa2.scene.Art
import com.kyzer.jeuxa2.scene.Backdrop
import com.kyzer.jeuxa2.scene.Camera
import com.kyzer.jeuxa2.scene.Cue
import com.kyzer.jeuxa2.scene.End
import com.kyzer.jeuxa2.scene.EndLine
import com.kyzer.jeuxa2.scene.From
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
import com.kyzer.jeuxa2.scene.step
import com.kyzer.jeuxa2.scene.waitingText
import com.kyzer.jeuxa2.scene.won
import org.json.JSONObject
import com.kyzer.jeuxa2.ginrami.points
import com.kyzer.jeuxa2.ginrami.rank

object CribbageTable : Layout {
    override val def get() = CribbageDef
    private val DECK = From(183f, 181f, 58f)
    private val SEAT = From(56f, 90f, 24f)
    private const val BOARD_Y = 1.32f
    private const val WOOD = .16f

    /** Trou n° [n] de la planche : deux allers-retours de 60, puis le trou final. [row] : 1 pour ma piste, -1 pour l'autre. */
    private fun hole(n: Int, row: Int, target: Int, behind: Boolean): Pair<Float, Float> {
        fun x(i: Int) = -2.72f + i * .176f + i / 5 * .11f
        if (n >= target) return x(0) - .24f to BOARD_Y
        // Avant le départ, les fiches attendent sur le bord.
        if (n <= 0) return x(0) - (if (behind) .46f else .33f) to BOARD_Y + row * .225f
        val k = (n - 1) % 60
        val back = k >= 30
        return x(if (back) 59 - k else k) to BOARD_Y + row * (if (back) .16f else .29f)
    }

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val c = Common(view)
        val cut = view.getInt("cut")
        val hand = view.list("hand").sortedWith(compareBy({ it.rank }, { it }))
        val played = view.list("played")
        val by = view.list("by")
        val from = view.getInt("from")
        val back = view.list("back")
        val waiting = view.list("waiting")
        val run = played.drop(from)
        val sum = run.sumOf { it.points }
        val dealer = c.opp == c.starter
        val throwing = c.playing && cut < 0 && waiting[c.me] == 1
        val laying = c.playing && cut >= 0 && c.turn == c.me
        val chosen = hand.filter { "c$it" in pick.ids && (throwing || laying && sum + it.points <= 31) }
        val sprites = mutableListOf<Sprite>()
        val marks = mutableListOf<Mark>()
        val e = c.event

        // Fiches : celle de devant montre le score, l'autre le score d'avant.
        for ((p, row, art) in listOf(Triple(c.me, 1, Art.FICHE_BLEUE), Triple(c.opp, -1, Art.FICHE_ROUGE))) for (behind in listOf(true, false)) {
            val (wx, wy) = hole(if (behind) back[p] else c.scores[p], row, c.target, behind)
            val at = Camera.at(wx, wy, WOOD)
            val w = 14f
            sprites += Sprite("f$p$behind", Look.Piece(art), at.x + 1, at.y - w * .82f, w, z = if (row > 0) 5 else 6)
            if (!behind) marks += Mark.Chip("${c.scores[p]}", at.x - 19, at.y - 5, 12f, if (p == c.me) Ink.BLEU else Ink.ROUGE)
        }

        // Pioche et carte retournée, crib du côté du donneur
        for (i in 0..2) sprites += Sprite("pioche$i", Look.Back(Backdrop.CRIBBAGE), 183f - i * 1.4f, 181f + i * 1.6f, 58f, z = 3 - i)
        if (cut >= 0) sprites += Sprite("c$cut", Look.Playing(cut), 195f, 176f, 58f, 4f, z = 4, edge = Ink.OR, from = DECK, delay = if (c.eventType == "cut") 350 else 0)
        marks += Mark.Text(if (cut >= 0) "Retournée" else "Pioche", 190f, 234f, 11f)
        val crib = view.getInt("cribCount")
        for (i in 0 until crib) sprites += Sprite("crib$i", Look.Back(Backdrop.CRIBBAGE), 675f - i * 1.6f, 181f + i * 1.4f, 58f, z = 8 - i, from = if (c.eventType == "crib" && c.eventMine) From(424f, 320f, 80f) else SEAT, delay = i % 2 * 90)
        if (crib == 0) marks += Mark.Spot(646f, 140f, 58f, 82f)
        marks += Mark.Text(if (dealer) "Ton crib" else "Crib de $opponent", 675f, 234f, 11f)

        // Cartes jouées : la série en cours au milieu, les précédentes à gauche, estompées.
        played.take(from).forEachIndexed { i, id -> sprites += Sprite("c$id", Look.Playing(id), 262f + i * 12f, 186f, 36f, z = 10 + i, dim = true, from = SEAT) }
        val gap = step(run.size, 66f, 230f, 42f)
        val left = if (from > 0) 392f else 340f
        run.forEachIndexed { i, id ->
            sprites += Sprite("c$id", Look.Playing(id), left + i * gap, if (by[from + i] == c.me) 188f else 176f, 66f, (i % 3 - 1) * 4f, z = 20 + i, from = if (by[from + i] == c.me) null else SEAT)
        }
        if (cut >= 0 && c.playing) marks += Mark.Dial(590f, 182f, 30f, "$sum", "sur 31", sum / 31f)

        // Ma main
        val wide = step(hand.size, 84f, 560f, if (hand.size > 4) 88f else 106f)
        hand.forEachIndexed { i, id ->
            val o = i - (hand.size - 1) / 2f
            val ok = throwing || laying && sum + id.points <= 31
            val x = 424f + o * wide
            val on = id in chosen
            sprites += Sprite("c$id", Look.Playing(id), x, 326f + o * o * .6f - if (on) 12 else 0, 84f, o * 1.4f, 40 + i, edge = if (on) Ink.OR else 0, dim = laying && !ok, delay = if (c.dealing) i * 160 else 0, from = DECK, tap = ok, drag = ok && laying)
            if (laying && ok) Score.peg(run + id).sumOf { it.points }.let { pts -> if (pts > 0) marks += Mark.Chip("+$pts", x, 262f - if (on) 12 else 0, 13f, if (on) Ink.ORANGE else Ink.SAPIN) }
        }

        val one = chosen.singleOrNull()?.takeIf { laying }
        val gain = one?.let { Score.peg(run + it) }.orEmpty()
        val pts = e.optInt("pts")
        fun seat(p: Int, cards: Int) = Seat(c.scores[p], "/ ${c.target}", plural(cards, "carte") + if ((p == c.starter)) "" else ", donne", c.playing && if (cut < 0) waiting[p] == 1 else c.turn == p)
        val why = e.optJSONArray("why")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
        return Table(
            Backdrop.CRIBBAGE, sprites, marks, if (laying) listOf(Zone("tapis", 250f, 126f, 400f, 116f, tap = one != null)) else emptyList(), seat(c.opp, view.getInt("oppHand")), seat(c.me, hand.size),
            prompt = when {
                throwing -> if (chosen.size == 2) "Écarte ces deux cartes" else "Choisis 2 cartes pour le crib"
                c.playing && cut < 0 -> "$opponent choisit ses cartes"
                one != null -> gain.joinToString(", ") { it.text }.ifEmpty { "Total ${sum + one.points}" }
                laying -> "Joue une carte"
                else -> waitingText(c, opponent)
            },
            note = when {
                throwing -> if (dealer) "Le crib comptera pour toi" else "Le crib comptera pour $opponent"
                c.eventType == "cut" -> if (pts > 0) (if (c.eventMine) "Un valet : tu marques 2" else "Un valet : $opponent marque 2") else if (c.starter == c.me) "Tu joues le premier" else "$opponent joue le premier"
                c.eventType == "card" -> when {
                    pts > 0 -> (if (c.eventMine) "Toi : " else "$opponent : ") + why.joinToString(", ") + ", +$pts"
                    e.getBoolean("go") -> if (c.eventMine) "$opponent ne peut pas poser" else "Tu ne peux pas poser"
                    else -> null
                }
                else -> null
            },
            acts = when {
                throwing && chosen.isNotEmpty() -> listOf(Act("crib", "Écarter", Shade.EMERAUDE, "${chosen.size} sur 2", chosen.size == 2))
                one != null -> listOf(Act("card", "Jouer", Shade.EMERAUDE, gain.sumOf { it.points }.let { if (it > 0) "+$it" else "total ${sum + one.points}" }))
                else -> emptyList()
            },
            banner = if (pts >= 2) "+$pts" else null,
            cue = if (pts >= 2) Cue.KNOCK else Cue.CARD,
            intro = if (c.dealing) 1300 else 0,
            end = c.result?.let { r ->
                val steps = r.getJSONArray("steps")
                val win = c.won()
                End(
                    title = c.matchTitle(opponent) ?: "Le décompte",
                    lines = List(steps.length()) { steps.getJSONObject(it) }.map { s ->
                        val mine = s.getInt("who") == c.me
                        val lines = s.getJSONArray("lines")
                        EndLine(
                            if (s.getBoolean("crib")) (if (mine) "Ton crib" else "Crib de $opponent") else if (mine) "Ta main" else "Main de $opponent",
                            s.list("cards").map { Look.Playing(it) } + Look.Playing(cut),
                            List(lines.length()) { lines.getString(it) }.joinToString(", ").ifEmpty { "Rien" }, "+${s.getInt("points")}",
                        )
                    },
                    gain = "", summary = "Toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}" + if (c.stage == Stage.MATCH_OVER) "." else ". Le premier à ${c.target} gagne.",
                    winner = win, over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready,
                )
            },
        )
    }

    override fun tap(view: JSONObject, pick: Pick, id: String): Next {
        if (view.getInt("cut") < 0) {
            val left = pick.ids.filter { k -> view.list("hand").any { "c$it" == k } }
            // Une troisième carte remplace la plus ancienne.
            return Next(pick.copy(ids = if (id in left) left - id else (left + id).takeLast(2)))
        }
        return if (id == "tapis" || pick.ids == listOf(id)) press(view, pick, "card") else Next(pick.only(id))
    }

    override fun drop(view: JSONObject, pick: Pick, id: String, zone: String?) =
        if (zone == "tapis") press(view, pick.copy(ids = listOf(id)), "card") else Next(pick)

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        val c = Common(view)
        val cards = pick.ids.mapNotNull { it.drop(1).toIntOrNull() }.filter { it in view.list("hand") }
        return when {
            act == "crib" && cards.size == 2 -> Next(pick.none(), send(c, "crib") { put("c", cards.json()) })
            act == "card" && cards.size == 1 -> Next(pick.none(), send(c, "card") { put("c", cards[0]) })
            else -> Next(pick)
        }
    }

    override val icon = listOf(Sprite("a", Look.Playing(4), .34f, .5f, .46f, -10f), Sprite("b", Look.Playing(23), .66f, .5f, .46f, 8f, z = 1))
}
