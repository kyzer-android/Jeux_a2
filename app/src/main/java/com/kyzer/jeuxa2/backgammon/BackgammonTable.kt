package com.kyzer.jeuxa2.backgammon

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

object BackgammonTable : Layout {
    override val def get() = BackgammonDef

    // Mesures du plateau 3D.
    private const val PITCH = .47f
    private const val BAR = .36f
    private const val DEEP = 2.12f
    private const val MAN = .213f
    private const val THICK = .085f
    private const val LEFT = -(12 * PITCH + BAR) / 2 - .27f
    private const val RIGHT = LEFT + 12 * PITCH + BAR
    private const val BAR_X = LEFT + 6 * PITCH + BAR / 2
    private const val TRAY = RIGHT + .37f

    /** Abscisse de la flèche [x], numérotée depuis ma sortie, en bas à droite. */
    private fun px(x: Int): Float {
        val i = if (x <= 12) x - 1 else 24 - x
        return if (i < 6) RIGHT - (i + .5f) * PITCH else LEFT + 6 * PITCH - (i - 5.5f) * PITCH
    }

    /** Place du pion n° [i] sur [count], pour moi ([mine]) ou l'autre ; [x] est la flèche vue de son propriétaire. */
    private fun place(mine: Boolean, x: Int, i: Int, count: Int): Triple<Float, Float, Float> {
        val s = if (mine) -1f else 1f
        return when (x) {
            0 -> Triple(TRAY, s * (DEEP - MAN - .02f - i * .105f), THICK / 2 + i * .012f)
            25 -> Triple(BAR_X, s * (.62f + i * .3f), .14f + THICK / 2)
            else -> {
                val at = if (mine) x else 25 - x
                val side = if (at <= 12) -1f else 1f
                val gap = if (count < 2) 0f else minOf(.42f, (1.86f - 2 * MAN) / (count - 1))
                Triple(px(at), side * (DEEP - MAN - .015f - i * gap), THICK / 2 + if (gap < .3f) i * .02f else 0f)
            }
        }
    }

    private fun zone(x: Int): Zone {
        val s = if (x <= 12) -1f else 1f
        val a = Camera.at(px(x), s * DEEP)
        val b = Camera.at(px(x), s * .2f)
        val w = PITCH * 87.5f
        val top = minOf(a.y, b.y) - if (s > 0) 10 else 0
        return Zone("p$x", (a.x + b.x) / 2 - w / 2, top, w, kotlin.math.abs(a.y - b.y) + 10)
    }

    /** Pion du joueur [p] : chacun garde sa couleur, la même sur les deux téléphones. */
    private fun man(p: Int) = Look.Piece(if (p == 0) Art.IVOIRE else Art.BORDEAUX)

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val c = Common(view)
        val b = Board(view)
        val sprites = mutableListOf<Sprite>()
        val marks = mutableListOf<Mark>()
        val moving = c.myTurn && b.step == Todo.MOVE
        val legal = if (moving) Moves.legal(b.pos, c.me, b.left) else emptyList()
        val starts = legal.map { it.from }.toSet()
        // Un pion sur la barre doit rentrer : il est choisi d'office.
        val chosen = (if (25 in starts) 25 else pick.ids.firstOrNull()?.drop(1)?.toIntOrNull())?.takeIf { it in starts }
        val targets = chosen?.let { Moves.targets(b.pos, c.me, b.left, it) }.orEmpty()

        for (p in 0..1) {
            val mine = p == c.me
            view.lists("stacks$p").forEachIndexed { x, ids ->
                ids.forEachIndexed { i, id ->
                    val (wx, wy, wz) = place(mine, x, i, ids.size)
                    val at = Camera.at(wx, wy, wz)
                    val top = i == ids.lastIndex
                    sprites += Sprite(
                        "m$p-$id", man(p), at.x, at.y, 2 * MAN * Camera.scale(wy, wz) * 1.03f,
                        z = 20 + i, drag = mine && top && x in starts,
                    )
                    if (mine && top && x == chosen) marks += Mark.Ring(at.x, at.y, 19f, 18f, Ink.OR, over = true)
                    else if (mine && top && x in starts && chosen == null) marks += Mark.Ring(at.x, at.y, 18.5f, 17.5f, Ink.VERT, thin = true, over = true)
                }
            }
            for (x in listOf(0, 25)) {
                val n = b.pos.men[p][x]
                if (n > (if (x == 0) 0 else 1)) place(mine, x, n, n).let { (wx, wy, wz) ->
                    val at = Camera.at(wx, if (x == 0) wy + (if (mine) .25f else -.25f) else wy, wz)
                    marks += Mark.Chip("$n", at.x, at.y, 13f)
                }
            }
        }
        for (x in 1..24) Camera.at(px(x), if (x <= 12) -2.2f else 2.2f, .16f).let { marks += Mark.Text("$x", it.x, it.y + 1, 8.5f, 0xFFFFE3B0) }

        for ((to, way) in targets) {
            if (to == 0) {
                val at = Camera.at(TRAY, -1.1f)
                marks += Mark.Ring(at.x, at.y, 20f, 20f, Ink.VERT, fill = true)
                marks += Mark.Chip("sortir", at.x, at.y, 11f, Ink.SAPIN)
                continue
            }
            val n = b.pos.men[c.me][to]
            val hit = b.pos.men[c.opp][25 - to] == 1
            val (wx, wy, wz) = place(true, to, if (hit) 0 else n, if (hit) 1 else n + 1)
            val at = Camera.at(wx, wy, if (hit) wz else 0f)
            marks += Mark.Ring(at.x, at.y, 18f, 17f, if (hit) Ink.ROSE else Ink.VERT, fill = !hit, over = true)
            val label = if (hit) "touche" else way.joinToString("+") { "${it.die}" }.let { if (it.length > 3) "${way.sumOf { s -> s.die }}" else it }
            marks += Mark.Chip(label, at.x, at.y + if (to <= 12) -25 else 25, 11f, if (hit) Ink.FUCHSIA else Ink.SAPIN)
        }

        // Les dés du joueur qui joue : les siens à droite pour moi, à gauche pour l'autre.
        if (b.step == Todo.MOVE && c.playing || c.stage != Stage.PLAY && b.rolled.isNotEmpty()) {
            // Un double se joue quatre fois : chacun des deux dés sert deux fois, l'un après l'autre.
            val double = b.rolled[0] == b.rolled[1]
            val used = 4 - b.left.size
            val left = b.left.toMutableList()
            val fresh = c.eventType in listOf("roll", "deal")
            b.rolled.forEachIndexed { i, d ->
                val middle = if (c.turn == c.me) RIGHT - 3 * PITCH + .1f else LEFT + 3 * PITCH + .1f
                val wx = middle + (i - .5f) * .56f
                val at = Camera.at(wx, 0f, .19f)
                sprites += Sprite(
                    "d${c.turnNo}-$i", Look.Piece(Art.entries[Art.DE1.ordinal + d - 1]), at.x, at.y, .60f * 87.5f, z = 60,
                    dim = if (double) used >= 2 * i + 2 else !left.remove(d), half = double && used == 2 * i + 1, tilt = if (i == 0) 8f else -10f, from = From(at.x + (if (c.turn == c.me) 120 else -120), at.y - 60, 30f).takeIf { fresh },
                )
            }
        }
        if (c.target > 1) {
            val wy = if (b.owner < 0) 0f else if (b.owner == c.me) -1.86f else 1.86f
            Camera.at(BAR_X, wy, .3f).let { sprites += Sprite("videau", Look.Cube(b.cube), it.x, it.y, 28f, z = 50) }
        }

        val zones = targets.keys.filter { it in 1..24 }.map { zone(it) } + starts.filter { it in 1..24 && it !in targets.keys }.map { zone(it) } +
            listOfNotNull(Camera.at(TRAY, -1.1f).let { Zone("p0", it.x - 26, it.y - 90, 52f, 180f) }.takeIf { 0 in targets.keys })
        val done = moving && legal.isEmpty()
        val none = done && b.undo == 0
        fun seat(p: Int) = Seat(c.scores[p], "/ ${c.target}", "${b.pos.pips(p)} pas à faire", c.playing && c.turn == p)
        val rolled = b.rolled.joinToString("\u00A0et\u00A0") // insécables : le tirage reste sur une seule ligne
        val value = if (b.cube > 1) " La manche vaut ${b.cube}." else ""
        return Table(
            Backdrop.BACKGAMMON, sprites, marks, zones, seat(c.opp), seat(c.me),
            prompt = when {
                !c.playing -> "Fin de la manche"
                b.step == Todo.ANSWER -> if (c.myTurn) "$opponent propose de doubler" else "$opponent réfléchit"
                !c.myTurn -> "Au tour de $opponent"
                b.step == Todo.ROLL -> "À toi de lancer"
                none -> "$rolled : aucun coup possible"
                done -> "Valide ton coup"
                chosen == 25 -> "Rentre ton pion"
                chosen != null -> "Choisis où aller"
                else -> "Tu as fait $rolled"
            },
            note = when {
                b.step == Todo.ANSWER && c.myTurn -> "Accepter : la manche vaut ${b.cube * 2}. Refuser : il marque ${b.cube}."
                c.dealing -> (if (c.turn == c.me) "Tu as le plus grand dé : tu commences." else "$opponent a le plus grand dé.") + if (b.crawford) " On ne double pas dans cette manche." else ""
                c.eventType == "accept" -> c.said(opponent, "accepté.$value")
                c.eventType == "move" && c.event.getBoolean("hit") -> c.said(opponent, "touché un pion")
                c.eventType == "roll" && !c.eventMine -> "$opponent a fait $rolled"
                moving && chosen == null && !done -> "Choisis un pion"
                value.isNotEmpty() -> value.trim()
                else -> null
            },
            acts = when {
                !c.myTurn -> emptyList()
                b.step == Todo.ROLL -> listOf(Act("roll", "Lancer", Shade.EMERAUDE))
                b.step == Todo.ANSWER -> listOf(Act("refuse", "Refuser", Shade.ROSE), Act("accept", "Accepter", Shade.EMERAUDE, "vaut ${b.cube * 2}"))
                else -> listOfNotNull(
                    Act("undo", "Annuler", Shade.ROSE).takeIf { b.undo > 0 },
                    Act("commit", if (none) "Passer" else "Valider", Shade.EMERAUDE, on = done).takeIf { b.undo > 0 || none },
                )
            },
            tools = if (c.myTurn && b.step == Todo.ROLL && view.optBoolean("mayDouble")) listOf(Act("double", "Doubler", Shade.AZUR, "vaudrait ${b.cube * 2}")) else emptyList(),
            banner = if (c.eventType == "double") "On double ?" else if (c.eventType == "move" && c.event.getBoolean("hit")) "Touché !" else null,
            cue = if (c.dealing || c.eventType == "roll" || c.eventType == "double") Cue.KNOCK else Cue.CARD,
            end = c.result?.let { r ->
                val win = c.won()
                val type = r.getString("type")
                End(
                    title = c.matchTitle(opponent) ?: if (win > 0) "Tu gagnes la manche" else "$opponent gagne la manche",
                    lines = listOf(c.opp to "Pions sortis par $opponent", c.me to "Pions que tu as sortis").map { (p, l) ->
                        EndLine(l, listOf(man(p)), "", "${b.pos.men[p][0]}")
                    },
                    gain = "+${r.getInt("points")}",
                    summary = when (type) {
                        "refused" -> "Le double a été refusé. "
                        "gammon" -> "Aucun pion sorti en face : la manche compte double. "
                        "backgammon" -> "Un pion en face n'était même pas rentré : la manche compte triple. "
                        else -> ""
                    } + "Toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}" + if (c.stage == Stage.MATCH_OVER) "." else ". Le premier à ${c.target} gagne.",
                    winner = win, over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready,
                )
            },
        )
    }

    /** Flèche où se trouve le pion touché, ou celle de la zone. */
    private fun spot(view: JSONObject, id: String): Int? {
        if (id.startsWith("p")) return id.drop(1).toIntOrNull()
        val me = view.getInt("me")
        val man = id.substringAfter("-").toIntOrNull() ?: return null
        return view.lists("stacks$me").indexOfFirst { man in it }.takeIf { it >= 0 && id.startsWith("m$me-") }
    }

    private fun go(view: JSONObject, pick: Pick, from: Int, to: Int): Next? {
        val c = Common(view)
        val b = Board(view)
        if (!c.myTurn || b.step != Todo.MOVE || to !in Moves.targets(b.pos, c.me, b.left, from)) return null
        return Next(pick.none(), send(c, "move") { put("from", from).put("to", to) })
    }

    override fun tap(view: JSONObject, pick: Pick, id: String): Next {
        val x = spot(view, id) ?: return Next(pick)
        val me = view.getInt("me")
        val from = if (Board(view).pos.men[me][25] > 0) 25 else pick.ids.firstOrNull()?.drop(1)?.toIntOrNull()
        return from?.let { go(view, pick, it, x) } ?: Next(pick.only("p$x"))
    }

    override fun drop(view: JSONObject, pick: Pick, id: String, zone: String?): Next {
        val from = spot(view, id) ?: return Next(pick)
        return zone?.drop(1)?.toIntOrNull()?.let { go(view, pick, from, it) } ?: Next(pick.copy(ids = listOf("p$from")))
    }

    override fun press(view: JSONObject, pick: Pick, act: String) = Next(pick.none(), send(Common(view), act))

    override val icon = listOf(
        Sprite("a", Look.Piece(Art.IVOIRE), .34f, .36f, .5f), Sprite("b", Look.Piece(Art.BORDEAUX), .3f, .7f, .5f, z = 1), Sprite("c", Look.Piece(Art.DE5), .72f, .52f, .56f, z = 2),
    )
}
