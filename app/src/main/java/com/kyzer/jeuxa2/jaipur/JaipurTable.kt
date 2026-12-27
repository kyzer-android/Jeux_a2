package com.kyzer.jeuxa2.jaipur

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
import com.kyzer.jeuxa2.scene.waitingText
import com.kyzer.jeuxa2.scene.won
import org.json.JSONObject

object JaipurTable : Layout {
    override val def get() = JaipurDef
    private const val DECK_X = 594f
    private val DECK = From(DECK_X, 137f, 64f)

    /** La main de l'autre : ses cartes en partent et y reviennent. */
    private val SEAT = From(672f, 139f, 28f)
    private val BY_KIND = compareBy<Int>({ it.kind }, { it })

    /** Sélection lue dans [pick] : cartes du marché, puis cartes données. */
    private class Choice(view: JSONObject, pick: Pick) {
        private val ids = pick.ids.mapNotNull { it.drop(1).toIntOrNull() }
        val market = view.list("market")
        val hand = view.list("hand")
        val herd = view.list("herd")
        val take = market.filter { it in ids && it.kind != CHAMEAU }
        val camels = market.any { it in ids && it.kind == CHAMEAU }
        val give = (hand + herd).filter { it in ids }
        val sellKind = give.map { it.kind }.distinct().singleOrNull()?.takeIf { it != CHAMEAU && take.isEmpty() && !camels }
    }

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val c = Common(view)
        val t = Choice(view, if (c.myTurn) pick else Pick())
        val tokens = view.lists("tokens")
        val bonus = view.list("bonus")
        val sprites = mutableListOf<Sprite>()
        val marks = mutableListOf<Mark>()
        val deck = view.getInt("deck")
        val herds = view.list("herdCount")
        fun card(id: Int, x: Float, y: Float, w: Float, z: Int, tilt: Float = 0f, on: Boolean = false, delay: Int = 0, from: From? = DECK, tap: Boolean = c.myTurn) =
            Sprite("c$id", Look.Ware(id.kind), x, y, w, tilt, z, edge = if (on) Ink.OR else 0, delay = delay, from = from, tap = tap)

        for (k in DIAMANT..CUIR) {
            val left = tokens[k]
            val x = 158f + k * 62
            if (left.isEmpty()) marks += Mark.Spot(x - 19, 33f, 38f, 38f) else sprites += Sprite("t$k", Look.Token(k, left[0], left.size), x, 52f, 42f, z = 1)
        }
        for (i in 0..2) {
            val x = 552f + i * 56
            if (bonus[i] > 0) sprites += Sprite("b$i", Look.Bonus("×${i + 3}", listOf("1 à 3", "4 à 6", "8 à 10")[i], bonus[i]), x, 50f, 38f, z = 1)
            else marks += Mark.Spot(x - 18, 32f, 36f, 36f)
        }
        // La pioche et le marché
        for (i in 0 until minOf(3, (deck + 7) / 8)) sprites += Sprite("pioche$i", Look.Back(Backdrop.JAIPUR), DECK_X - i * 1.4f, 137f + i * 1.6f, 64f, z = 3 - i)
        marks += Mark.Chip("$deck", DECK_X, 186f, 13f)
        t.market.forEachIndexed { i, id ->
            val on = "c$id" in pick.ids && c.myTurn
            sprites += card(id, 201f + i * 76, if (on) 131f else 137f, 66f, 10 + i, on = on, delay = if (c.dealing) 700 + i * 90 else 0)
        }
        // La main de l'autre
        val opp = view.getInt("oppHand")
        for (i in 0 until opp) {
            val o = i - (opp - 1) / 2f
            sprites += Sprite("o$i", Look.Back(Backdrop.JAIPUR), SEAT.x + o * 6, SEAT.y, SEAT.w, o * 3f, 10 + i, from = DECK, delay = if (c.dealing) i * 110 + 55 else 0)
        }
        // Mes chameaux, à côté de ma main
        t.herd.forEachIndexed { i, id ->
            val on = id in t.give
            val shift = minOf(9f, 60f / maxOf(1, t.herd.size))
            sprites += card(id, 646f + i * shift, 322f - i * 1.2f - if (on) 16 else 0, 62f, 50 + i, i * 2f - 3, on, delay = if (c.dealing) 1000 else 0)
        }
        if (t.herd.isEmpty()) marks += Mark.Spot(615f, 278f, 62f, 88f) else marks += Mark.Chip("×${t.herd.size}", 662f, 375f, 14f)

        // Ce que l'autre vient de prendre part vers lui ; ce qui est vendu part vers les jetons.
        val seen = (sprites.map { it.key } + t.hand.map { "c$it" }).toSet()
        fun ghosts(ids: List<Int>, x: Float, y: Float) = ids.filter { "c$it" !in seen }.forEachIndexed { i, id ->
            sprites += Sprite("c$id", Look.Ware(id.kind), x, y, 24f, z = 80 + i, alpha = 0f, delay = i * 90, from = SEAT)
        }
        val e = c.event
        when (c.eventType) {
            "take" -> ghosts(listOf(e.getInt("c")), SEAT.x, SEAT.y)
            "camels" -> ghosts(e.list("cards"), SEAT.x, SEAT.y)
            "swap" -> ghosts(e.list("take"), SEAT.x, SEAT.y)
            "sell" -> ghosts(e.list("cards"), 158f + e.getInt("k") * 62, 52f)
        }

        val won = view.list("won")
        val extra = view.list("extraCount")
        val why = if (t.take.isEmpty()) null else Trade.why(t.market, t.hand, t.herd, t.take, t.give)
        val sell = t.sellKind
        val sellPoints = sell?.let { tokens[it].take(t.give.size).sum() } ?: 0
        val acts = mutableListOf<Act>()
        if (c.myTurn) when {
            t.camels -> acts += Act("camels", "Prendre", Shade.EMERAUDE, "tous les chameaux")
            t.take.size == 1 && t.give.isEmpty() -> acts += Act("take", "Prendre", Shade.EMERAUDE, if (t.hand.size >= Jaipur.HAND_MAX) "main pleine" else "1 carte", t.hand.size < Jaipur.HAND_MAX)
            t.take.isNotEmpty() -> acts += Act("swap", "Échanger", Shade.EMERAUDE, "${t.give.size} contre ${t.take.size}", why == null)
            sell != null -> acts += Act("sell", "Vendre", Shade.EMERAUDE, "$sellPoints${if (t.give.size >= 3) " + bonus" else ""}", t.give.size >= Jaipur.least(sell))
        }
        if (acts.isNotEmpty()) acts.add(0, Act("none", "Annuler", Shade.ROSE))
        fun seat(p: Int, sub: String) = Seat(won[p], if (extra[p] > 0) "+ ${extra[p]} bonus" else "points", sub, c.playing && c.turn == p)
        return Table(
            Backdrop.JAIPUR, sprites, marks, emptyList(),
            opp = seat(c.opp, "$opp cartes, ${herds[c.opp]} cham."), me = seat(c.me, "${t.hand.size} cartes sur ${Jaipur.HAND_MAX}"),
            prompt = when {
                !c.myTurn -> waitingText(c, opponent)
                t.camels -> "Prendre les chameaux"
                t.take.size == 1 && t.give.isEmpty() -> "Prendre : ${Jaipur.NAMES[t.take[0].kind]}"
                t.take.isNotEmpty() -> if (why == null) "Échange possible" else why
                sell != null -> if (t.give.size < Jaipur.least(sell)) "Il en faut au moins 2" else "${t.give.size} × ${Jaipur.NAMES[sell]}"
                t.give.isNotEmpty() -> "Choisis au marché"
                else -> "Prends ou vends"
            },
            note = when {
                sell != null && t.give.size >= Jaipur.least(sell) -> tokens[sell].take(t.give.size).joinToString(" + ").ifEmpty { "Plus de jetons" }
                t.take.isNotEmpty() && t.give.size < t.take.size && t.take.size > 1 -> "Touche les cartes ou les chameaux à donner"
                c.dealing -> if (c.starter == c.me) "Tu commences" else "$opponent commence"
                c.eventType == "take" -> c.said(opponent, "pris : ${Jaipur.NAMES[e.getInt("c").kind]}")
                c.eventType == "camels" -> c.said(opponent, "pris ${plural(e.list("cards").size, "chameau", "chameaux")}")
                c.eventType == "swap" -> c.said(opponent, "échangé ${e.list("take").size} cartes")
                c.eventType == "sell" -> c.said(opponent, "vendu ${e.getInt("count")} × ${Jaipur.NAMES[e.getInt("k")]} : +${e.getInt("gain")}")
                else -> null
            },
            acts = acts,
            hand = Hand(t.hand, Look.Back(Backdrop.JAIPUR), DECK, listOf(BY_KIND), Fan(356f), raised = t.give.toSet(), pace = 110) { Look.Ware(it.kind) },
            banner = if (c.eventType == "sell") "+${e.getInt("gain")}" + if (e.getBoolean("bonus")) " et un bonus" else "" else null,
            cue = if (c.eventType == "sell") Cue.KNOCK else Cue.CARD,
            intro = if (c.dealing) 1300 else 0,
            end = c.result?.let { r ->
                val win = c.won()
                val goods = r.list("goods")
                val more = r.list("extra")
                val camel = r.getInt("camel")
                End(
                    title = c.matchTitle(opponent) ?: if (win == 0) "Égalité parfaite" else if (win > 0) "Tu gagnes un sceau" else "$opponent gagne un sceau",
                    lines = listOf(c.opp, c.me).map { p ->
                        EndLine(
                            if (p == c.me) "Toi" else opponent, if (camel == p) listOf(Look.Ware(CHAMEAU)) else emptyList(),
                            "Ventes ${goods[p]}, bonus ${more[p]}" + if (camel == p) ", chameaux ${Jaipur.HERD}" else "", "${r.list("total")[p]}",
                        )
                    },
                    gain = "",
                    summary = (if (r.getString("type") == "deck") "La pioche est vide. " else "Trois sortes de jetons sont épuisées. ") +
                        "Sceaux : toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}" + if (c.stage == Stage.MATCH_OVER) "." else ", sur ${c.target}.",
                    winner = win, over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready,
                )
            },
        )
    }

    override fun tap(view: JSONObject, pick: Pick, id: String): Next {
        val t = Choice(view, pick)
        val card = id.drop(1).toIntOrNull() ?: return Next(pick)
        val ids = pick.ids.filter { k -> k.drop(1).toIntOrNull().let { it in t.market || it in t.hand || it in t.herd } }
        val now = pick.copy(ids = ids)
        return Next(
            when {
                // Les chameaux du marché se prennent tous ensemble, et rien d'autre avec.
                card in t.market && card.kind == CHAMEAU -> if (t.camels) pick.none() else pick.copy(ids = t.market.filter { it.kind == CHAMEAU }.map { "c$it" })
                t.camels -> pick.copy(ids = listOf(id))
                card in t.herd -> {
                    // Un appui de plus, un chameau de plus.
                    val next = t.herd.firstOrNull { it !in t.give }
                    if (next != null) now.toggle("c$next") else now.copy(ids = ids - t.herd.map { "c$it" }.toSet())
                }
                // Pour vendre : le premier appui prend toutes les cartes de cette marchandise.
                card in t.hand && t.take.isEmpty() && card !in t.give && t.give.none { it.kind == CHAMEAU } && t.give.none { it.kind == card.kind } ->
                    pick.copy(ids = t.hand.filter { it.kind == card.kind }.map { "c$it" })
                else -> now.toggle(id)
            }
        )
    }

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        val c = Common(view)
        val t = Choice(view, pick)
        return Next(
            pick.none(),
            when (act) {
                "take" -> send(c, "take") { put("c", t.take.first()) }
                "camels" -> send(c, "camels")
                "swap" -> send(c, "swap") { put("take", t.take.json()).put("give", t.give.json()) }
                "sell" -> send(c, "sell") { put("k", t.sellKind).put("n0", t.give.size) }
                else -> null
            },
        )
    }

    override val icon = listOf(Sprite("a", Look.Ware(DIAMANT), .34f, .5f, .46f, -10f), Sprite("b", Look.Ware(CHAMEAU), .66f, .5f, .46f, 8f, z = 1))
}
