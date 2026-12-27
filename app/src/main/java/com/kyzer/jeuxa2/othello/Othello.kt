package com.kyzer.jeuxa2.othello

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.RoundGame
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import org.json.JSONObject
import java.util.Random

/** Le plateau : 64 cases, 0 = vide, 1 = noir, 2 = blanc. Case = rangée x 8 + colonne. */
object Othello {
    const val NOIR = 1
    const val BLANC = 2
    private val DIRS = listOf(-1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1)

    fun start() = IntArray(64).also {
        it[3 * 8 + 3] = BLANC
        it[4 * 8 + 4] = BLANC
        it[3 * 8 + 4] = NOIR
        it[4 * 8 + 3] = NOIR
    }

    /** Pions retournés si [color] joue en [cell] ; vide si le coup est interdit. */
    fun flips(b: IntArray, cell: Int, color: Int): List<Int> {
        if (b[cell] != 0) return emptyList()
        val out = mutableListOf<Int>()
        for ((dr, dc) in DIRS) {
            var r = cell / 8 + dr
            var c = cell % 8 + dc
            val line = mutableListOf<Int>()
            while (r in 0..7 && c in 0..7 && b[r * 8 + c] == 3 - color) {
                line += r * 8 + c
                r += dr
                c += dc
            }
            if (line.isNotEmpty() && r in 0..7 && c in 0..7 && b[r * 8 + c] == color) out += line
        }
        return out
    }

    fun legal(b: IntArray, color: Int) = (0 until 64).filter { flips(b, it, color).isNotEmpty() }

    fun put(b: IntArray, cell: Int, color: Int): IntArray {
        val out = b.copyOf()
        flips(b, cell, color).forEach { out[it] = color }
        out[cell] = color
        return out
    }
}

class OthelloGame(target: Int = 1, random: Random = Random()) : RoundGame(target, random) {
    private var board = Othello.start()

    init {
        begin()
    }

    /** Les noirs commencent toujours. */
    private fun color(p: Int) = if (p == starter) Othello.NOIR else Othello.BLANC

    override val introMs get() = if (event.optString("t") == "put") 500L else 0

    override fun deal() {
        board = Othello.start()
    }

    override fun play(p: Int, type: String, a: JSONObject): Boolean {
        val cell = a.optInt("c", -1)
        if (type != "put" || cell !in 0..63) return false
        val flipped = Othello.flips(board, cell, color(p))
        if (flipped.isEmpty()) return false
        board = Othello.put(board, cell, color(p))
        val other = 1 - p
        val otherCan = Othello.legal(board, color(other)).isNotEmpty()
        val iCan = Othello.legal(board, color(p)).isNotEmpty()
        happened("put", p) { put("c", cell).put("flips", flipped.json()).put("passed", !otherCan && iCan) }
        when {
            otherCan -> next()
            iCan -> next(p) // L'autre ne peut pas jouer : il passe.
            else -> finish()
        }
        return true
    }

    private fun finish() {
        val count = List(2) { p -> board.count { it == color(p) } }
        endRound(if (count[0] == count[1]) -1 else if (count[0] > count[1]) 0 else 1, 1, "full") { put("count", count.json()) }
    }

    override fun playForTimeout() {
        val cell = OthelloBot.best(board, color(turn), 2) ?: return
        if (play(turn, "put", action("put") { put("c", cell) })) event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("board", board.toList().json())
    }

    override fun read(j: JSONObject) {
        board = j.list("board").toIntArray()
    }

    companion object {
        fun restore(j: JSONObject) = OthelloGame().apply { load(j) }
    }
}

object OthelloBot : Bot {
    /** Valeur des cases : les coins sont précieux, leurs voisines dangereuses. */
    private val WEIGHT = intArrayOf(
        120, -20, 20, 5, 5, 20, -20, 120,
        -20, -40, -5, -5, -5, -5, -40, -20,
        20, -5, 15, 3, 3, 15, -5, 20,
        5, -5, 3, 3, 3, 3, -5, 5,
        5, -5, 3, 3, 3, 3, -5, 5,
        20, -5, 15, 3, 3, 15, -5, 20,
        -20, -40, -5, -5, -5, -5, -40, -20,
        120, -20, 20, 5, 5, 20, -20, 120,
    )

    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != "PLAY") return if (me in view.list("ready")) null else action("ready")
        if (view.getInt("turn") != me) return null
        val board = view.list("board").toIntArray()
        val color = if (view.getInt("starter") == me) Othello.NOIR else Othello.BLANC
        return best(board, color, if (board.count { it == 0 } <= 8) 8 else 3)?.let { action("put") { put("c", it) } }
    }

    fun best(b: IntArray, color: Int, depth: Int): Int? {
        var alpha = -100_000
        var best: Int? = null
        // Mélangés : à valeur égale, le bot ne joue pas toujours pareil.
        for (cell in Othello.legal(b, color).shuffled().sortedByDescending { WEIGHT[it] }) {
            val v = -search(Othello.put(b, cell, color), 3 - color, depth - 1, -100_000, -alpha, false)
            if (best == null || v > alpha) {
                alpha = maxOf(alpha, v)
                best = cell
            }
        }
        return best
    }

    private fun search(b: IntArray, color: Int, depth: Int, low: Int, high: Int, passed: Boolean): Int {
        val moves = Othello.legal(b, color)
        if (moves.isEmpty()) {
            if (passed) return b.sumOf { diff(it, color) } * 1000
            return -search(b, 3 - color, depth, -high, -low, true)
        }
        if (depth <= 0) return b.indices.sumOf { WEIGHT[it] * diff(b[it], color) } + (moves.size - Othello.legal(b, 3 - color).size) * 6
        var alpha = low
        for (cell in moves.sortedByDescending { WEIGHT[it] }) {
            alpha = maxOf(alpha, -search(Othello.put(b, cell, color), 3 - color, depth - 1, -high, -alpha, false))
            if (alpha >= high) break
        }
        return alpha
    }

    private fun diff(disc: Int, color: Int) = if (disc == 0) 0 else if (disc == color) 1 else -1
}

val OthelloDef = GameDef(
    id = "othello",
    name = "Othello",
    tagline = "Encadre les pions de l'autre pour les retourner",
    rules = listOf(
        "Le but" to "Avoir le plus de pions de ta couleur à la fin.",
        "Jouer" to "Pose un pion pour encadrer un ou plusieurs pions adverses, en ligne droite ou en diagonale, entre lui et un autre de tes pions. " +
            "Tous les pions encadrés se retournent. Les cases possibles sont marquées d'un point.",
        "Passer" to "Si tu ne peux rien retourner, ton tour est passé automatiquement. Si tu peux jouer, tu dois jouer.",
        "Couleurs" to "Les noirs commencent. On change de couleur à chaque manche.",
        "Fin" to "La manche se termine quand plus personne ne peut jouer. À égalité, elle est rejouée. Il faut gagner 1, 2 ou 3 manches.",
    ),
    targets = listOf(1, 2, 3),
    defaultTarget = 1,
    create = { OthelloGame(it) },
    restore = { OthelloGame.restore(it) },
    bot = OthelloBot,
    targetName = { if (it == 1) "1 manche" else "$it manches" },
)
