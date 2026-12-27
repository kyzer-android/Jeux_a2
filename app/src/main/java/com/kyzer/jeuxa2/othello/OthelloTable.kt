package com.kyzer.jeuxa2.othello

import com.kyzer.jeuxa2.core.Common
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.list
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
import com.kyzer.jeuxa2.scene.waitingText
import com.kyzer.jeuxa2.scene.won
import org.json.JSONObject
import kotlin.math.abs

object OthelloTable : Layout {
    override val def get() = OthelloDef
    private const val CELL = .485f
    private const val DISC = .195f

    private fun wx(cell: Int) = (cell % 8 - 3.5f) * CELL
    private fun wy(cell: Int) = (3.5f - cell / 8) * CELL
    private fun at(cell: Int, z: Float = 0f): Pt = Camera.at(wx(cell), wy(cell), z)
    private fun look(color: Int) = Look.Piece(if (color == Othello.NOIR) Art.NOIR else Art.BLANC)

    override fun table(view: JSONObject, pick: Pick, opponent: String): Table {
        val c = Common(view)
        val board = view.list("board").toIntArray()
        val mine = if (c.starter == c.me) Othello.NOIR else Othello.BLANC
        val last = if (c.eventType == "put") c.event.getInt("c") else -1
        val flips = if (last >= 0) c.event.list("flips") else emptyList()
        val legal = if (c.myTurn) Othello.legal(board, mine) else emptyList()
        val chosen = pick.ids.firstOrNull()?.drop(1)?.toIntOrNull()?.takeIf { it in legal }
        val turned = chosen?.let { Othello.flips(board, it, mine) }.orEmpty()

        fun disc(cell: Int, color: Int, key: String, alpha: Float = 1f): Sprite {
            val p = at(cell, .036f)
            val w = 2 * DISC * Camera.scale(wy(cell), .036f) * 1.02f
            // Les pions se retournent l'un après l'autre, en partant du pion posé.
            val wait = if (cell in flips) 90 + 70 * maxOf(abs(cell / 8 - last / 8), abs(cell % 8 - last % 8)) else 0
            return Sprite(key, look(color), p.x, p.y, w, z = 10 + cell / 8, alpha = alpha, delay = wait, from = From(p.x, p.y - 26, w * 1.35f))
        }
        val sprites = (0 until 64).filter { board[it] != 0 }.map { disc(it, board[it], "c$it") }.toMutableList()
        val marks = mutableListOf<Mark>()
        val rx = { cell: Int -> DISC * Camera.scale(wy(cell)) }
        for (cell in legal) if (cell != chosen) at(cell).let { marks += Mark.Dot(it.x, it.y, 4.2f) }
        if (last >= 0) at(last, .06f).let { marks += Mark.Ring(it.x, it.y, rx(last), rx(last) * Camera.FLAT, Ink.CYAN, thin = true, over = true) }
        if (chosen != null) {
            sprites += disc(chosen, mine, "apercu", alpha = .72f)
            val p = at(chosen, .05f)
            marks += Mark.Ring(p.x, p.y, rx(chosen) + 1, rx(chosen) * Camera.FLAT + 1, Ink.OR, over = true)
            for (cell in turned) at(cell, .05f).let { marks += Mark.Ring(it.x, it.y, rx(cell), rx(cell) * Camera.FLAT, Ink.ROSE, thin = true, over = true) }
            marks += Mark.Chip("+${turned.size}", p.x + 15, p.y - 15, 12f, Ink.ORANGE)
        }
        val count = List(2) { p -> board.count { it == if (p == c.me) mine else 3 - mine } }
        marks += Mark.Share(676f, 72f, 246f, count[c.opp] / (count[0] + count[1]).toFloat(), dark = mine == Othello.BLANC)
        sprites += Sprite("haut", look(3 - mine), 676f, 40f, 30f)
        sprites += Sprite("bas", look(mine), 676f, 350f, 30f)

        val half = CELL / 2 * 87.5f
        val zones = legal.map { cell -> at(cell).let { Zone("p$cell", it.x - half, it.y - half, 2 * half, 2 * half) } }
        val passed = last >= 0 && c.event.optBoolean("passed")
        fun seat(p: Int) = Seat(
            count[p], if (count[p] > 1) "pions" else "pion", if (c.target > 1) plural(c.scores[p], "manche") + " sur ${c.target}" else if ((p == c.me) == (mine == Othello.NOIR)) "joue les noirs" else "joue les blancs",
            c.playing && c.turn == p, look(if (p == c.me) mine else 3 - mine),
        )
        return Table(
            Backdrop.OTHELLO, sprites, marks, zones, seat(c.opp), seat(c.me),
            prompt = when {
                passed && c.myTurn -> "$opponent ne peut pas jouer : rejoue"
                passed && c.playing -> "Tu ne peux pas jouer : $opponent rejoue"
                c.myTurn -> if (chosen == null) "Choisis une case" else "Tu retournes ${plural(turned.size, "pion")}"
                else -> waitingText(c, opponent)
            },
            note = when {
                chosen != null -> "Touche encore la case, ou Poser"
                c.dealing -> if (c.starter == c.me) "Tu as les noirs et tu commences" else "Tu as les blancs"
                last >= 0 -> c.said(opponent, "retourné ${plural(flips.size, "pion")}")
                else -> null
            },
            acts = if (chosen == null) emptyList() else listOf(Act("put", "Poser", Shade.EMERAUDE, "retourne ${turned.size}")),
            cue = if (c.dealing) Cue.NONE else Cue.CARD,
            end = c.result?.let {
                val win = c.won()
                End(
                    title = c.matchTitle(opponent) ?: if (win == 0) "Égalité" else if (win > 0) "Tu gagnes la manche" else "$opponent gagne la manche",
                    lines = listOf(
                        EndLine("Pions de $opponent", listOf(look(3 - mine)), "", "${count[c.opp]}"),
                        EndLine("Tes pions", listOf(look(mine)), "", "${count[c.me]}"),
                    ),
                    gain = "",
                    summary = when {
                        win == 0 -> "Personne ne marque : on rejoue la manche."
                        c.target == 1 -> "Plus personne ne peut jouer."
                        else -> "Manches gagnées : toi ${c.scores[c.me]}, $opponent ${c.scores[c.opp]}."
                    },
                    winner = win, over = c.stage == Stage.MATCH_OVER, waiting = c.me in c.ready, delay = 2200,
                )
            },
        )
    }

    override fun tap(view: JSONObject, pick: Pick, id: String) = if (pick.ids == listOf(id)) press(view, pick, "put") else Next(pick.only(id))

    override fun press(view: JSONObject, pick: Pick, act: String): Next {
        val cell = pick.ids.firstOrNull()?.drop(1)?.toIntOrNull() ?: return Next(pick)
        return Next(pick.none(), send(Common(view), "put") { put("c", cell) })
    }

    override val icon = listOf(Sprite("a", look(Othello.NOIR), .36f, .42f, .56f), Sprite("b", look(Othello.BLANC), .66f, .6f, .56f, z = 1))
}
