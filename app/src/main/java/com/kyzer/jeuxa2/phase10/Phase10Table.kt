package com.kyzer.jeuxa2.phase10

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

object Phase10Table : Layout {
    override val def get() = Phase10Def
    private val DECK = From(590f, 170f, 60f)
    private val SEAT = From(56f, 90f, 24f)

    /** Tout ce que la vue contient, rangé. */
    private class State(view: JSONObject, pick: Pick) {
        val c = Common(view)
        val laid = List(2) { view.getJSONArray("laid$it").groups() }
        val drawn = view.getBoolean("drawn")
        val phases = view.list("phases")
        val phase = phases[c.me]
        val down = laid[c.me].isNotEmpty()
        val acting = c.myTurn && drawn
        val hand = view.list("hand")
        val chosen = if (!acting) emptyList() else hand.filter { "c$it" in pick.ids }

        /** La phase posable : avec les cartes choisies, ou proposée par l'app si rien n'est choisi. */
        val ready = if (!acting || down) null else if (chosen.isEmpty()) Phases.find(hand, phase) else Phases.exact(chosen, phase)
        val sorted: List<Int> = ready?.takeIf { chosen.isEmpty() }?.flatMap { it.cards }.orEmpty().let { first ->
            val order = if (pick.sort == 0) compareBy<Int>({ if (it.isSkip) 14 else if (it.isWild) 13 else it.value }, { it.hue }, { it }) else compareBy({ if (it.isSkip) 5 else if (it.isWild) 4 else it.hue }, { it.value }, { it })
            first + (hand - first.toSet()).sortedWith(order)
        }

        /** Groupes où va la carte choisie : (joueur, groupe). */
        val hits = chosen.singleOrNull()?.takeIf { down }?.let { card -> laid.flatMapIndexed { o, l -> l.indices.filter { l[it].fits(card) != 0 }.map { o to it } } }.orEmpty()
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

        // Phases posées : celle de l'autre en haut, la mienne au milieu.
        for (p in listOf(c.opp, c.me)) {
            val y = if (p == c.me) 190f else 82f
            val groups = s.laid[p]
            val label = if (p == c.me) "Ta phase ${s.phases[p]}" else "$opponent, phase ${s.phases[p]}"
            if (groups.isEmpty()) {
                if (p == c.opp) {
                    marks += Mark.Panel(140f, 32f, 370f, 82f)
                    marks += Mark.Text(label, 325f, 58f, 12f, Ink.MIEL)
                    marks += Mark.Text(Phases.text(s.phases[p]), 325f, 82f, 15f)
                } else {
                    marks += Mark.Spot(140f, 124f, 370f, 104f)
                    marks += Mark.Text(label, 325f, 144f, 12f, Ink.MIEL)
                    marks += Mark.Text(Phases.text(s.phase), 325f, 170f, 19f)
                    val all = List(c.target) { Phase10Game.phase(c.target, it) }
                    marks += Mark.Steps(325f, 204f, if (c.target == 5) 44f else 32f, all.map { "$it" }, c.scores[c.me])
                }
                continue
            }
            marks += Mark.Panel(140f, if (p == c.me) 126f else 32f, 370f, if (p == c.me) 100f else 84f)
            marks += Mark.Text(label, 150f, if (p == c.me) 140f else 45f, 11f, Ink.MIEL, left = true)
            // Les deux groupes se partagent la largeur, selon leur nombre de cartes.
            val w = if (p == c.me) 46f else 40f
            val room = 350f - (groups.size - 1) * 14 - groups.size * w
            val gap = minOf(w + 3, room / maxOf(1, groups.sumOf { it.cards.size - 1 }))
            var x = 150f
            groups.forEachIndexed { g, group ->
                val span = (group.cards.size - 1) * gap + w
                group.cards.forEachIndexed { i, id ->
                    sprites += Sprite("c$id", Look.Phase(id), x + w / 2 + i * gap, y, w, z = 10 + i, from = SEAT, delay = if (c.eventType == "lay" && (c.eventMine == (p == c.me))) i * 50 else 0)
                }
                val h = w * Look.CARD
                if (p to g in s.hits) marks += Mark.Halo(x - 3, y - h / 2 - 3, span + 6, h + 6, Ink.VERT)
                zones += Zone("g$p-$g", x - 6, y - h / 2 - 8, span + 12, h + 16, tap = p to g in s.hits)
                x += span + 14
            }
        }

        // Pioche et défausse
        for (i in 0 until minOf(3, (stock + 15) / 16)) sprites += Sprite("pioche$i", Look.Back(Backdrop.PHASE10), 590f - i * 1.4f, 170f + i * 1.6f, 60f, z = 3 - i)
        if (under >= 0) sprites += Sprite("c$under", Look.Phase(under), 670f, 170f, 60f, z = 4, from = SEAT)
        if (top >= 0) sprites += Sprite("c$top", Look.Phase(top), 670f, 170f, 60f, z = 5, from = if (c.eventMine) null else SEAT) else marks += Mark.Spot(640f, 128f, 60f, 85f)
        marks += Mark.Text("Pioche", 590f, 222f, 10.5f)
        marks += Mark.Text("Défausse", 670f, 222f, 10.5f)
        val choose = c.myTurn && !s.drawn
        if (choose) {
            marks += Mark.Halo(559f, 126.5f, 62f, 87f, Ink.VERT)
            if (!top.isSkip) marks += Mark.Halo(639f, 126.5f, 62f, 87f, Ink.VERT)
        } else if (s.chosen.size == 1) marks += Mark.Halo(639f, 126.5f, 62f, 87f, Ink.AMBRE)
        zones += Zone("stock", 552f, 118f, 76f, 112f, tap = choose)
        zones += Zone("defausse", 632f, 118f, 80f, 112f, tap = choose && !top.isSkip || s.chosen.size == 1)
        for (i in 0 until oppHand) sprites += Sprite("o$i", Look.Back(Backdrop.PHASE10), 610f + (i - (oppHand - 1) / 2f) * 10, 68f, 30f, (i - (oppHand - 1) / 2f) * 2.5f, 10 + i, from = DECK, delay = if (c.dealing) i * 140 + 70 else 0)

        // Ma main
        val hand = s.sorted
        val gap = step(hand.size, 76f, 592f, 60f)
        val offered = if (s.chosen.isEmpty()) s.ready?.flatMap { it.cards }.orEmpty() else emptyList()
        val fresh = view.optInt("fresh", -1)
        hand.forEachIndexed { i, id ->
            val o = i - (hand.size - 1) / 2f
            val on = id in s.chosen
            sprites += Sprite(
                "c$id", Look.Phase(id), 424f + o * gap, 322f + o * o * .5f - if (on) 14 else 0, 76f, o * 1.2f, 30 + i,
                edge = if (on) Ink.OR else if (id in offered) Ink.CYAN else if (id == fresh) 0xFF1FA8FF else 0,
                delay = if (c.dealing) i * 140 else 0, from = DECK, tap = s.acting, drag = s.acting,
            )
        }

        val fits = s.ready != null
        val acts = mutableListOf<Act>()
        if (s.hits.isNotEmpty()) acts += Act("hit", "Compléter", Shade.AZUR)
        if (s.chosen.size == 1) acts += Act("discard", "Défausser", Shade.FEU, if (s.chosen[0].isSkip) "fait passer" else "fin du tour")
        if (fits) acts += Act("lay", "Poser", Shade.EMERAUDE, "la phase ${s.phase}")
        fun seat(p: Int, cards: Int) = Seat(c.scores[p], "/ ${c.target} phases", "${view.list("penalty")[p]} pén., ${plural(cards, "carte")}", c.playing && c.turn == p)
        val skipped = c.eventType == "discard" && c.event.getBoolean("skip")
        return Table(
            Backdrop.PHASE10, sprites, marks, zones, seat(c.opp, oppHand), seat(c.me, hand.size),
            prompt = when {
                !c.myTurn -> waitingText(c, opponent)
                !s.drawn -> "Pioche une carte"
                fits && s.chosen.isEmpty() -> "Ta phase est prête !"
                fits -> "Tu peux poser"
                s.chosen.size > 1 -> "Ce n'est pas encore ta phase"
                s.hits.isNotEmpty() -> "Complète ou défausse"
                else -> "Défausse une carte"
            },
            note = when {
                skipped -> if (c.eventMine) "$opponent passe son tour : rejoue" else "$opponent te fait passer ton tour"
                s.acting && s.down && s.chosen.isEmpty() -> "Tu peux aussi compléter les groupes"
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
            tools = listOf(Act("sort", if (pick.sort == 0) "Par couleurs" else "Par numéros", Shade.AZUR)),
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
        val card = s.chosen.singleOrNull()
        return when {
            id == "stock" -> Next(pick.none(), send(s.c, "stock"))
            id == "defausse" -> if (!s.drawn) Next(pick.none(), send(s.c, "take")) else if (card != null) Next(pick.none(), send(s.c, "discard") { put("c", card) }) else Next(pick)
            id.startsWith("g") -> card?.let { drop(view, pick, "c$it", id) } ?: Next(pick)
            // Phase déjà posée : une carte à la fois. Sinon on peut en choisir plusieurs pour la composer soi-même.
            s.down -> Next(pick.only(id))
            else -> Next(pick.toggle(id))
        }
    }

    override fun drop(view: JSONObject, pick: Pick, id: String, zone: String?): Next {
        val s = State(view, pick)
        val card = id.drop(1).toIntOrNull()?.takeIf { it in s.hand && s.acting } ?: return Next(pick)
        if (zone == "defausse") return Next(pick.none(), send(s.c, "discard") { put("c", card) })
        if (zone?.startsWith("g") != true || !s.down) return Next(pick)
        val (owner, group) = zone.drop(1).split("-").map { it.toInt() }
        if (s.laid[owner][group].fits(card) == 0) return Next(pick)
        return Next(pick.none(), send(s.c, "hit") { put("c", card).put("o", owner).put("g", group) })
    }

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        val s = State(view, pick)
        return when (act) {
            "sort" -> Next(pick.copy(sort = 1 - pick.sort))
            "lay" -> s.ready?.let { g -> Next(pick.none(), send(s.c, "lay") { put("g", g.array()) }) } ?: Next(pick)
            "discard" -> s.chosen.singleOrNull()?.let { card -> Next(pick.none(), send(s.c, "discard") { put("c", card) }) } ?: Next(pick)
            "hit" -> s.hits.firstOrNull()?.let { (o, g) -> drop(view, pick, "c${s.chosen[0]}", "g$o-$g") } ?: Next(pick)
            else -> Next(pick)
        }
    }

    override val icon = listOf(Sprite("a", Look.Phase(9), .34f, .5f, .46f, -10f), Sprite("b", Look.Phase(96), .66f, .5f, .46f, 8f, z = 1))
}
