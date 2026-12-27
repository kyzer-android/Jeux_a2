package com.kyzer.jeuxa2.skipbo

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
import com.kyzer.jeuxa2.scene.Fan
import com.kyzer.jeuxa2.scene.From
import com.kyzer.jeuxa2.scene.Hand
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

object SkipBoTable : Layout {
    override val def get() = SkipBoDef
    private const val PILE_W = 60f
    private const val PILE_X = 320f
    private const val PILE_GAP = 92f
    private const val PILE_Y = 155f
    private const val STEP = .35f
    private val DECK = From(180f, 155f, 60f)
    private val SEAT = From(610f, 58f, 30f)
    private val BY_NUMBER = compareBy<Int>({ if (it.isWild) 13 else it.value }, { it })

    private fun face(card: Int) = Look.Number(card.value, card.isWild)

    /** Piles où [card] peut aller. */
    private fun homes(piles: List<List<Int>>, card: Int) = piles.indices.filter { card.isWild || piles[it].size + 1 == card.value }

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val c = Common(view)
        val piles = view.lists("piles")
        val tops = view.list("tops")
        val stocks = view.list("stockCount")
        val hand = view.list("hand")
        val mine = view.lists("discard${c.me}")
        val his = view.lists("discard${c.opp}")
        val oppHand = view.getInt("oppHand")
        val draw = view.getInt("draw")
        val sprites = mutableListOf<Sprite>()
        val marks = mutableListOf<Mark>()
        val able = hand + tops[c.me] + mine.mapNotNull { it.lastOrNull() }
        val chosen = pick.ids.firstOrNull()?.drop(1)?.toIntOrNull()?.takeIf { c.myTurn && it in able && it >= 0 }
        val targets = chosen?.let { homes(piles, it) }.orEmpty()
        val throwable = chosen != null && chosen in hand
        val last = if (c.eventType in listOf("play", "discard")) c.event.getInt("c") else -1

        fun card(id: Int, x: Float, y: Float, w: Float, z: Int, tilt: Float = 0f, live: Boolean = false, delay: Int = 0, from: From? = null, look: Look = face(id)): Sprite {
            val on = id == chosen
            return Sprite("c$id", look, x, if (on) y - 12 else y, w, tilt, z, edge = if (on) Ink.OR else 0, delay = delay, from = from, tap = live, drag = live)
        }

        /** Une défausse : ses trois dernières cartes, étagées vers le bas pour qu'on lise leurs numéros. */
        fun heap(cards: List<Int>, x: Float, y: Float, w: Float, live: Boolean, from: From?) {
            val shown = cards.takeLast(3)
            if (cards.isEmpty()) marks += Mark.Spot(x - w / 2, y - w * .71f, w, w * Look.CARD)
            shown.forEachIndexed { i, id -> sprites += card(id, x, y + i * w * STEP, w, 10 + i, live = live && i == shown.lastIndex, from = from) }
        }

        // L'autre joueur, en haut
        if (stocks[c.opp] > 0) {
            for (i in 1..minOf(2, stocks[c.opp] - 1)) sprites += Sprite("ho$i", Look.Back(Backdrop.SKIPBO), 233f - i * 1.4f, 63f + i * 1.6f, 42f, z = 3 - i)
            sprites += card(tops[c.opp], 233f, 63f, 42f, 5, from = From(233f, 63f, 40f))
            marks += Mark.Chip("${stocks[c.opp]}", 233f, 99f, 13f, Ink.ROUGE)
        }
        his.forEachIndexed { i, cards -> heap(cards, 318f + i * 66, 50f, 40f, false, SEAT) }
        for (i in 0 until oppHand) sprites += Sprite("o$i", Look.Back(Backdrop.SKIPBO), 606f + (i - (oppHand - 1) / 2f) * 13, 58f + kotlin.math.abs(i - (oppHand - 1) / 2f) * 1.5f, 32f, (i - (oppHand - 1) / 2f) * 4, 10 + i, from = DECK)

        // Les piles du milieu
        for (i in 0 until minOf(3, (draw + 24) / 25)) sprites += Sprite("pioche$i", Look.Back(Backdrop.SKIPBO), DECK.x - i * 1.4f, DECK.y + i * 1.6f, 60f, z = 3 - i)
        marks += Mark.Text("Pioche", DECK.x, 206f, 10.5f)
        piles.forEachIndexed { i, cards ->
            val x = PILE_X + i * PILE_GAP
            if (cards.isEmpty()) marks += Mark.Spot(x - 30, PILE_Y - 42.5f, 60f, 85f, "1")
            // Un joker posé montre la valeur qu'il prend.
            cards.takeLast(3).forEachIndexed { k, id ->
                val n = cards.size - minOf(3, cards.size) + k + 1
                val up = minOf(3, cards.size) - 1 - k
                sprites += card(id, x - up * 1.4f, PILE_Y + up * 1.6f, PILE_W, 20 + n, look = Look.Number(n, id.isWild), from = if (c.eventMine) null else SEAT)
            }
            val hot = i in targets
            if (hot) marks += Mark.Halo(x - 31, PILE_Y - 43.5f, 62f, 87f, Ink.VERT)
            marks += if (cards.isEmpty()) Mark.Text("Nouvelle", x, 206f, 10.5f) else Mark.Chip("attend ${cards.size + 1}", x, 206f, 11f, if (hot) Ink.SAPIN else Ink.NUIT)
        }

        // Mes cartes, en bas
        if (stocks[c.me] > 0) {
            marks += Mark.Text("Ton talon", 167f, 245f, 11f)
            for (i in 1..minOf(3, stocks[c.me] - 1)) sprites += Sprite("mo$i", Look.Back(Backdrop.SKIPBO), 167f - i * 1.4f, 312f + i * 1.6f, 78f, z = 4 - i)
            sprites += card(tops[c.me], 167f, 312f, 78f, 6, live = c.myTurn, from = From(167f, 312f, 76f))
            if (chosen == null && c.myTurn && homes(piles, tops[c.me]).isNotEmpty()) marks += Mark.Halo(127f, 255.5f, 80f, 113f, Ink.VERT)
            marks += Mark.Chip("${stocks[c.me]}", 167f, 372f, 15f, Ink.ORANGE)
        }
        marks += Mark.Text("Tes défausses", 606f, 258f, 11f)
        mine.forEachIndexed { i, cards ->
            val x = 512f + i * 62
            heap(cards, x, 298f, 42f, c.myTurn, null)
            if (throwable) marks += Mark.Halo(x - 23, 266f, 46f, 64f + (minOf(3, maxOf(1, cards.size)) - 1) * 42f * STEP, Ink.AMBRE)
        }

        val zones = piles.indices.map { Zone("p$it", PILE_X + it * PILE_GAP - 44, 108f, 88f, 112f, tap = chosen != null) } +
            mine.indices.map { Zone("d$it", 512f + it * 62 - 31, 246f, 62f, 118f, tap = throwable) }
        fun seat(p: Int) = Seat(
            stocks[p], "à finir", if (c.target == SkipBo.POINTS) "${c.scores[p]} points sur ${c.target}" else "talon de ${c.target}", c.playing && c.turn == p,
        )
        val first = targets.firstOrNull()
        return Table(
            Backdrop.SKIPBO, sprites, marks, zones, seat(c.opp), seat(c.me),
            prompt = when {
                !c.myTurn -> waitingText(c, opponent)
                hand.isEmpty() -> "Plus de carte à piocher"
                chosen != null && first != null -> "Choisis une pile"
                chosen != null && throwable -> "Choisis une défausse"
                chosen != null -> "Cette carte ne va nulle part"
                else -> "Joue une carte"
            },
            note = when {
                c.myTurn && throwable && first == null -> "Défausser finit ton tour"
                c.myTurn && c.eventMine && c.eventType == "play" -> "Défausse une carte pour finir"
                c.dealing -> if (c.starter == c.me) "Tu commences" else "$opponent commence"
                c.eventType == "discard" -> c.said(opponent, "défaussé " + name(last))
                c.eventType == "play" -> c.said(opponent, if (c.event.getBoolean("stock")) "joué une carte de son talon".replace("son", if (c.eventMine) "ton" else "son") else "joué " + name(last))
                else -> null
            },
            acts = if (c.myTurn && hand.isEmpty()) listOf(Act("pass", "Passer", Shade.AZUR))
            else if (first != null) listOf(Act("play", "Jouer", Shade.EMERAUDE, if (piles[first].isEmpty()) "nouvelle pile" else "sur le ${piles[first].size}")) else emptyList(),
            hand = Hand(
                hand, Look.Back(Backdrop.SKIPBO), DECK, listOf(BY_NUMBER), Fan(346f), raised = setOfNotNull(chosen?.takeIf { it in hand }), pace = 160, look = ::face,
            ),
            banner = if (c.eventType == "play" && c.event.getBoolean("full")) "Pile terminée !" else null,
            intro = if (c.dealing) 1100 else 0,
            end = c.result?.let { r ->
                val win = c.won()
                End(
                    title = c.matchTitle(opponent) ?: if (win == 0) "Plus aucune carte à jouer" else if (win > 0) "Tu as vidé ton talon !" else "$opponent a vidé son talon",
                    lines = listOf(c.opp to "Talon de $opponent", c.me to "Ton talon").map { (p, l) -> EndLine(l, if (tops[p] >= 0) listOf(face(tops[p])) else emptyList(), "", plural(stocks[p], "carte")) },
                    gain = if (c.target == SkipBo.POINTS && win != 0) "+${r.getInt("points")}" else "",
                    summary = if (c.target == SkipBo.POINTS) "Toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}." + (if (c.stage == Stage.MATCH_OVER) "" else " Le premier à ${c.target} gagne.")
                    else if (win == 0) "On rejoue la manche." else "Talons de ${c.target} cartes.",
                    winner = win, over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready,
                )
            },
        )
    }

    private fun name(card: Int) = if (card < 0) "une carte" else if (card.isWild) "un joker" else "un ${card.value}"

    override fun tap(view: JSONObject, pick: Pick, id: String): Next {
        val chosen = pick.ids.firstOrNull() ?: return if (id.startsWith("c")) Next(pick.only(id)) else Next(pick)
        if (id == chosen) return Next(pick.none())
        // Une carte choisie, puis une de mes défausses : c'est la place qui compte, même s'il y a déjà une carte.
        val c = Common(view)
        val heap = view.lists("discard${c.me}").indexOfFirst { it.isNotEmpty() && "c${it.last()}" == id }
        val inHand = view.list("hand").any { "c$it" == chosen }
        val zone = if (heap >= 0 && inHand) "d$heap" else id
        return if (zone.startsWith("c")) Next(pick.only(zone)) else drop(view, pick, chosen, zone)
    }

    override fun drop(view: JSONObject, pick: Pick, id: String, zone: String?): Next {
        val c = Common(view)
        val card = id.drop(1).toIntOrNull() ?: return Next(pick)
        val at = zone?.drop(1)?.toIntOrNull()
        return when {
            !c.myTurn || at == null -> Next(pick.none())
            zone.startsWith("p") -> if (at in homes(view.lists("piles"), card)) Next(pick.none(), send(c, "play") { put("c", card).put("p", at) }) else Next(pick.copy(ids = listOf(id)))
            card in view.list("hand") -> Next(pick.none(), send(c, "discard") { put("c", card).put("d", at) })
            else -> Next(pick.none())
        }
    }

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        if (act == "pass") return Next(pick.none(), send(Common(view), "pass"))
        val id = pick.ids.firstOrNull() ?: return Next(pick)
        val first = homes(view.lists("piles"), id.drop(1).toInt()).firstOrNull() ?: return Next(pick)
        return drop(view, pick, id, "p$first")
    }

    override val icon = listOf(Sprite("a", Look.Number(11), .34f, .5f, .46f, -10f), Sprite("b", Look.Number(0, true), .66f, .5f, .46f, 8f, z = 1))
}
