package com.kyzer.jeuxa2.phase10

import com.kyzer.jeuxa2.core.Common
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import com.kyzer.jeuxa2.scene.Act
import com.kyzer.jeuxa2.scene.Art
import com.kyzer.jeuxa2.scene.Backdrop
import com.kyzer.jeuxa2.scene.Cue
import com.kyzer.jeuxa2.scene.End
import com.kyzer.jeuxa2.scene.EndLine
import com.kyzer.jeuxa2.scene.From
import com.kyzer.jeuxa2.scene.HAND
import com.kyzer.jeuxa2.scene.Hand
import com.kyzer.jeuxa2.scene.Ink
import com.kyzer.jeuxa2.scene.Layout
import com.kyzer.jeuxa2.scene.Look
import com.kyzer.jeuxa2.scene.Mark
import com.kyzer.jeuxa2.scene.Next
import com.kyzer.jeuxa2.scene.Pick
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

object Phase10Table : Layout {
    override val def get() = Phase10Def
    private const val STOCK_X = 607f
    private const val DISCARD_X = 681f
    private const val PILE_Y = 158f
    private const val PILE_W = 66f
    private val DECK = From(STOCK_X, PILE_Y, PILE_W)
    private val DISCARD = From(DISCARD_X, PILE_Y, PILE_W)

    /** La main de l'autre : ses cartes en partent et y reviennent. */
    private val SEAT = From(643f, 62f, 34f)
    private const val LEFT = 136f
    private const val ROOM = 424f

    private val BY_NUMBER = compareBy<Int>({ if (it.isSkip) 14 else if (it.isWild) 13 else it.value }, { it.hue }, { it })
    private val BY_COLOR = compareBy<Int>({ if (it.isSkip) 5 else if (it.isWild) 4 else it.hue }, { it.value }, { it })

    /** Tout ce que la vue contient, rangé. */
    private class State(view: JSONObject, pick: Pick) {
        val c = Common(view)
        val laid = List(2) { view.getJSONArray("laid$it").groups() }
        val drawn = view.getBoolean("drawn")
        val phases = view.list("phases")
        val phase = phases[c.me]
        val needs = Phases.ALL[phase - 1]
        val down = laid[c.me].isNotEmpty()
        val acting = c.myTurn && drawn
        val all = view.list("hand")

        /** Cartes glissées dans chaque casier de ma phase, pas encore posées. */
        val draft = List(needs.size) { i -> if (down || !c.playing) emptyMap() else pick.draft.getOrNull(i).orEmpty().filterKeys { it in all } }
        val placed = draft.flatMap { it.keys }.toSet()
        val hand = all - placed

        // On prépare sa phase quand on veut ; pour le reste, il faut avoir pioché.
        val chosen = if (!c.playing || !acting && down) null else pick.ids.firstOrNull()?.drop(1)?.toIntOrNull()?.takeIf { it in hand }

        /** Mes casiers, une fois tous complets. */
        val made = if (placed.isEmpty()) null else needs.indices.map { Draft.group(needs[it], draft[it]) }.takeIf { g -> g.all { it != null } }?.filterNotNull()

        /** La phase posable : celle des casiers, ou celle que l'app trouve si je n'ai rien préparé. */
        val ready = if (!acting || down) null else if (placed.isEmpty()) Phases.find(all, phase) else made

        /** Groupes où va la carte choisie : (joueur, groupe). */
        val hits = chosen?.takeIf { down }?.let { card -> laid.flatMapIndexed { o, l -> l.indices.filter { l[it].fits(card) != 0 }.map { o to it } } }.orEmpty()

        /** Range [card] dans le casier [tray] ; null si elle n'y va pas. */
        fun put(card: Int, tray: Int, at: Int?): List<Map<Int, Int>>? {
            val now = Draft.add(needs[tray], draft[tray], card, at) ?: return null
            return draft.mapIndexed { i, m -> if (i == tray) now else m - card }
        }
    }

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val s = State(view, pick)
        val c = s.c
        val sprites = mutableListOf<Sprite>()
        val marks = mutableListOf<Mark>()
        val zones = mutableListOf<Zone>()
        val top = view.getInt("top")
        val under = view.getInt("under")
        val stock = view.getInt("stockCount")
        val oppHand = view.getInt("oppHand")

        /** Partage la largeur entre les groupes, selon leur nombre de places : (gauche, largeur) de chacun. */
        fun split(sizes: List<Int>): List<Pair<Float, Float>> {
            if (sizes.size == 1) return listOf(LEFT to ROOM)
            val first = ((ROOM - 10) * sizes[0] / sizes.sum()).coerceIn(150f, ROOM - 160f)
            return listOf(LEFT to first, LEFT + first + 10 to ROOM - 10 - first)
        }

        fun title(g: Group) = Need(g.kind, g.cards.size).text

        /** Un groupe posé, dans son casier. */
        fun group(p: Int, g: Int, box: Pair<Float, Float>, title: String) {
            val group = s.laid[p][g]
            val mine = p == c.me
            val (x, w) = box
            val y = if (mine) 156f else 77f
            val cardW = if (mine) 54f else 36f
            val gap = minOf(cardW + 4, (w - 18 - cardW) / maxOf(1, group.cards.size - 1))
            val (up, tall) = if (mine) 108f to 92f else 42f to 62f
            marks += Mark.Tray(x, up, w, tall, title, ok = mine, hot = p to g in s.hits)
            group.cards.forEachIndexed { i, id ->
                sprites += Sprite(
                    "c$id", Look.Phase(id), x + 9 + cardW / 2 + i * gap, y, cardW, z = 10 + i, from = SEAT, delay = if (c.eventType == "lay" && c.eventMine == mine) i * 50 else 0,
                    tag = if (id.isWild && group.kind == Kind.RUN) "${group.low + i}" else "",
                )
            }
            // Deux moitiés : pour un joker, le côté où on le lâche choisit le bout de la suite.
            for (side in 0..1) zones += Zone("g$p-$g-${side * 2 - 1}", x + side * w / 2, up - 4, w / 2, tall + 4, tap = p to g in s.hits)
        }

        // Ce que l'autre a posé, en haut
        val his = s.laid[c.opp]
        if (his.isEmpty()) {
            marks += Mark.Panel(150f, 50f, 396f, 32f)
            marks += Mark.Text("$opponent, phase ${s.phases[c.opp]} : ${Phases.text(s.phases[c.opp])}", 348f, 66f, 12.5f, Ink.CIEL)
        } else split(his.map { it.cards.size }).forEachIndexed { g, box -> group(c.opp, g, box, (if (g == 0) "$opponent : " else "") + title(his[g])) }

        // Ma phase, au milieu : posée, ou en préparation dans ses casiers
        if (s.down) split(s.laid[c.me].map { it.cards.size }).forEachIndexed { g, box -> group(c.me, g, box, title(s.laid[c.me][g])) }
        else {
            val cells = s.needs.mapIndexed { i, need -> Draft.cells(need, s.draft[i]) }
            split(cells.map { it.size }).forEachIndexed { t, (x, w) ->
                val list = cells[t]
                val ok = Draft.group(s.needs[t], s.draft[t]) != null
                marks += Mark.Tray(x, 108f, w, 92f, s.needs[t].text + if (ok) " ✓" else "", ok, hot = s.chosen != null && !ok && s.put(s.chosen, t, null) != null)
                val step = minOf(58f, (w - 10) / list.size)
                val cardW = minOf(54f, step - 3)
                val left = x + (w - step * list.size) / 2
                list.forEachIndexed { i, cell ->
                    val cx = left + step * (i + .5f)
                    val number = if (cell.number > 0) "${cell.number}" else ""
                    if (cell.card < 0) marks += Mark.Spot(cx - cardW / 2, 156f - cardW * .709f, cardW, cardW * Look.CARD, number)
                    else sprites += Sprite(
                        "c${cell.card}", Look.Phase(cell.card), cx, 156f, cardW, z = 10 + i, from = DECK, tap = true, drag = true, hold = true,
                        tag = if (cell.card.isWild && s.needs[t].kind == Kind.RUN) number else "",
                    )
                    zones += Zone("d$t-$i", cx - step / 2, 100f, step, 104f, tap = s.chosen != null)
                }
                // De part et d'autre : pour prolonger une suite.
                if (left - x > 2) zones += Zone("d$t--1", x, 100f, left - x, 104f, tap = s.chosen != null)
                if (left - x > 2) zones += Zone("d$t-${list.size}", x + w - (left - x), 100f, left - x, 104f, tap = s.chosen != null)
            }
        }
        val steps = List(c.target) { Phase10Game.phase(c.target, it) }
        marks += Mark.Steps(348f, 222f, if (c.target == 5) 36f else 27f, steps.map { "$it" }, c.scores[c.me])

        // Pioche et défausse. Le dessus de chaque pile se touche, ou se glisse dans la main.
        val choose = c.myTurn && !s.drawn
        for (i in 0 until minOf(3, (stock + 15) / 16)) sprites += Sprite(
            "pioche$i", Look.Back(Backdrop.PHASE10), STOCK_X - i * 1.4f, PILE_Y + i * 1.6f, PILE_W, z = 3 - i, tap = i == 0 && choose, drag = i == 0 && choose, hold = i == 0,
        )
        if (under >= 0) sprites += Sprite("c$under", Look.Phase(under), DISCARD_X, PILE_Y, PILE_W, z = 4)
        if (top >= 0) sprites += Sprite(
            "c$top", Look.Phase(top), DISCARD_X, PILE_Y, PILE_W, z = 5, from = if (c.eventType == "discard" && !c.eventMine) SEAT else if (c.dealing) DECK else null,
            tap = choose && !top.isSkip, drag = choose && !top.isSkip, hold = true,
        ) else marks += Mark.Spot(DISCARD_X - 33, PILE_Y - 47, PILE_W, 94f)
        marks += Mark.Text("Pioche", STOCK_X, 215f, 10.5f)
        marks += Mark.Text("Défausse", DISCARD_X, 215f, 10.5f)
        if (choose) {
            marks += Mark.Halo(STOCK_X - 34, PILE_Y - 48, 68f, 96f, Ink.VERT)
            if (!top.isSkip) marks += Mark.Halo(DISCARD_X - 34, PILE_Y - 48, 68f, 96f, Ink.VERT)
        } else if (s.acting && s.chosen != null) marks += Mark.Halo(DISCARD_X - 34, PILE_Y - 48, 68f, 96f, Ink.AMBRE)
        zones += Zone("stock", STOCK_X - 37, 104f, 73f, 118f, tap = choose)
        zones += Zone("defausse", DISCARD_X - 37, 104f, 74f, 118f, tap = choose && !top.isSkip || s.acting && s.chosen != null)

        val spread = minOf(11f, 110f / maxOf(1, oppHand - 1))
        for (i in 0 until oppHand) {
            val o = i - (oppHand - 1) / 2f
            sprites += Sprite(
                "o$i", Look.Back(Backdrop.PHASE10), SEAT.x + o * spread, SEAT.y + o * o * .15f, SEAT.w, o * 2.6f, 10 + i,
                from = if (c.eventType == "take") DISCARD else DECK, delay = if (c.dealing) i * 140 + 70 else 0,
            )
        }

        // Ma main
        val offered = if (s.placed.isEmpty()) s.ready?.flatMap { it.cards }.orEmpty().toSet() else emptySet()
        val hand = Hand(
            s.hand, Look.Back(Backdrop.PHASE10), DECK, listOf(BY_NUMBER, BY_COLOR), raised = setOfNotNull(s.chosen), marked = offered, fresh = view.optInt("fresh", -1),
        ) { Look.Phase(it) }
        val lacking = if (s.down || s.placed.isNotEmpty() || s.ready != null) 0 else maxOf(1, Phases.missing(s.all, s.phase))

        val fits = s.ready != null
        val acts = mutableListOf<Act>()
        if (s.hits.isNotEmpty()) acts += Act("hit", "Compléter", Shade.AZUR)
        if (s.chosen != null && s.acting) acts += Act("discard", "Défausser", Shade.FEU, if (s.chosen.isSkip) "fait passer" else "fin du tour")
        if (fits) acts += Act("lay", "Poser", Shade.EMERAUDE, "la phase ${s.phase}")
        fun seat(p: Int, cards: Int) = Seat(c.scores[p], "/ ${c.target} phases", "${view.list("penalty")[p]} pén., ${plural(cards, "carte")}", c.playing && c.turn == p)
        val skipped = c.eventType == "discard" && c.event.getBoolean("skip")
        return Table(
            Backdrop.PHASE10, sprites, marks, zones, seat(c.opp, oppHand), seat(c.me, s.all.size),
            prompt = when {
                !c.myTurn -> waitingText(c, opponent)
                !s.drawn -> "Pioche une carte"
                fits && s.placed.isEmpty() -> "Ta phase est prête !"
                fits -> "Tu peux poser ta phase"
                s.hits.isNotEmpty() -> "Complète ou défausse"
                else -> "Défausse une carte"
            },
            note = when {
                skipped -> if (c.eventMine) "$opponent passe son tour : rejoue" else "$opponent te fait passer ton tour"
                s.acting && s.down && s.chosen == null -> "Tu peux aussi compléter les groupes"
                s.acting && lacking > 0 -> "Il te manque ${plural(lacking, "carte")} pour ta phase"
                s.acting && s.placed.isNotEmpty() && !fits -> "Ta phase n'est pas complète"
                c.dealing && top.isSkip -> "Une carte Passe : " + if (c.starter == c.me) "tu passes ton tour" else "$opponent passe son tour"
                c.dealing -> if (c.starter == c.me) "Tu commences" else "$opponent commence"
                c.eventType == "stock" && !c.eventMine -> "$opponent a pioché"
                c.eventType == "take" -> c.said(opponent, "pris la défausse")
                c.eventType == "lay" -> c.said(opponent, "posé sa phase".replace("sa", if (c.eventMine) "ta" else "sa"))
                c.eventType == "hit" -> c.said(opponent, "complété un groupe")
                c.eventType == "discard" -> c.said(opponent, "défaussé")
                else -> null
            },
            acts = acts,
            hand = hand,
            // Préparer sa phase est possible à tout moment.
            free = c.playing && !s.down,
            banner = if (skipped) "Passe !" else if (c.eventType == "lay") (if (c.eventMine) "Phase ${c.event.getInt("phase")} posée !" else "$opponent pose sa phase !") else null,
            cue = if (c.eventType == "lay" || skipped) Cue.KNOCK else Cue.CARD,
            intro = if (c.dealing) 1900 else 0,
            end = c.result?.let { r ->
                val out = r.getInt("out")
                val cost = r.list("cost")
                val done = r.list("done")
                val left = r.lists("hands")
                End(
                    title = c.matchWinner(opponent) ?: if (out < 0) "Plus de cartes à piocher" else if (out == c.me) "Tu as tout posé !" else "$opponent a tout posé",
                    lines = listOf(c.opp, c.me).map { p ->
                        val who = if (p == c.me) "Toi" else opponent
                        EndLine(who, left[p].sortedBy { it.value }.map { Look.Phase(it) }, "Phase ${r.list("phases")[p]} " + if (done[p] == 1) "réussie" else "à refaire", if (cost[p] == 0) "0" else "+${cost[p]}")
                    },
                    gain = "",
                    summary = "Pénalités : toi ${view.list("penalty")[c.me]}, $opponent ${view.list("penalty")[c.opp]}. Phases réussies : toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}, sur ${c.target}.",
                    winner = if (c.stage == Stage.MATCH_OVER) c.won() else if (done[c.me] > done[c.opp]) 1 else if (done[c.me] < done[c.opp]) -1 else 0,
                    over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready,
                )
            },
        )
    }

    private fun Common.matchWinner(opponent: String) = if (stage != Stage.MATCH_OVER) null else if (won() > 0) "Tu gagnes la partie !" else "$opponent gagne la partie"

    override fun tap(view: JSONObject, pick: Pick, id: String): Next {
        val s = State(view, pick)
        val card = id.drop(1).toIntOrNull()
        return when {
            id == "stock" || id == "pioche0" -> if (s.c.myTurn && !s.drawn) Next(pick.none(), send(s.c, "stock")) else Next(pick)
            s.c.myTurn && !s.drawn && (id == "defausse" || id == "c${view.getInt("top")}") -> Next(pick.none(), send(s.c, "take"))
            // Une carte choisie, puis l'endroit où elle va.
            !id.startsWith("c") -> s.chosen?.let { drop(view, pick, "c$it", id) } ?: Next(pick)
            // Une carte d'un casier retourne dans la main.
            card in s.placed -> Next(pick.none().copy(draft = s.draft.map { it - card!! }))
            card in s.hand -> Next(pick.only(id))
            else -> Next(pick)
        }
    }

    override fun drop(view: JSONObject, pick: Pick, id: String, zone: String?): Next {
        val s = State(view, pick)
        if (zone == HAND) return when {
            id == "pioche0" || id == "c${view.getInt("top")}" -> Next(pick.none(), send(s.c, if (id == "pioche0") "stock" else "take"), into = true)
            else -> id.drop(1).toIntOrNull()?.takeIf { it in s.placed }?.let { card -> Next(pick.none().copy(draft = s.draft.map { it - card }), into = true) } ?: Next(pick)
        }
        val card = id.drop(1).toIntOrNull()?.takeIf { id.startsWith("c") && it in s.all } ?: return Next(pick)
        val where = zone.orEmpty().drop(1).split("-", limit = 3)
        return when {
            zone == "defausse" && s.acting -> Next(pick.none().copy(draft = s.draft.map { it - card }), send(s.c, "discard") { put("c", card) })
            zone?.matches(TRAY) == true && !s.down && s.c.playing -> s.put(card, where[0].toInt(), zone.substringAfter('-').toInt())?.let { Next(pick.none().copy(draft = it)) } ?: Next(pick)
            zone?.matches(GROUP) == true && s.down && s.acting -> {
                val (owner, group) = where.take(2).map { it.toInt() }
                if (s.laid[owner][group].fits(card) == 0) Next(pick)
                else Next(pick.none(), send(s.c, "hit") { put("c", card).put("o", owner).put("g", group).put("s", if (zone.endsWith("--1")) -1 else 1) })
            }
            else -> Next(pick)
        }
    }

    private val TRAY = Regex("d\\d--?\\d+")
    private val GROUP = Regex("g\\d-\\d--?1")

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        val s = State(view, pick)
        return when (act) {
            "lay" -> s.ready?.let { g -> Next(Pick(), send(s.c, "lay") { put("g", g.array()) }) } ?: Next(pick)
            "discard" -> s.chosen?.let { drop(view, pick, "c$it", "defausse") } ?: Next(pick)
            "hit" -> s.hits.firstOrNull()?.let { (o, g) -> drop(view, pick, "c${s.chosen}", "g$o-$g-1") } ?: Next(pick)
            else -> Next(pick)
        }
    }

    override val icon = listOf(Sprite("a", Look.Phase(9), .34f, .5f, .46f, -10f), Sprite("b", Look.Phase(96), .66f, .5f, .46f, 8f, z = 1))
}
