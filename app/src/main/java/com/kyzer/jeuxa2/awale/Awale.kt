package com.kyzer.jeuxa2.awale

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.RoundGame
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random

/**
 * Règles « abapa » de l'awalé. Les trous vont de 0 à 11 dans le sens du semis (inverse des aiguilles d'une montre) :
 * 0 à 5 pour le joueur 0, 6 à 11 pour le joueur 1.
 */
object Awale {
    const val SEEDS = 48
    const val WIN = 25

    fun side(hole: Int) = hole / 6
    fun holes(p: Int) = p * 6 until p * 6 + 6

    /** Les trous où tombent les graines du trou [from] : on saute toujours le trou de départ. */
    fun path(from: Int, seeds: Int): List<Int> {
        val out = mutableListOf<Int>()
        var h = from
        while (out.size < seeds) {
            h = (h + 1) % 12
            if (h != from) out += h
        }
        return out
    }

    /** Trous récoltés après avoir semé [from]. Vide si la récolte prendrait tout à l'autre : le coup est permis mais ne rapporte rien. */
    fun captures(board: IntArray, from: Int): List<Int> {
        val after = board.copyOf()
        val path = path(from, board[from])
        after[from] = 0
        path.forEach { after[it]++ }
        val enemy = 1 - side(from)
        val out = mutableListOf<Int>()
        var h = path.lastOrNull() ?: return emptyList()
        while (h in holes(enemy) && after[h] in 2..3) {
            out += h
            h--
            if (h < 0) break
        }
        return if (holes(enemy).sumOf { after[it] } == out.sumOf { after[it] }) emptyList() else out
    }

    /** Coups permis à [p]. Si l'autre n'a plus rien, il faut le nourrir. */
    fun legal(board: IntArray, p: Int): List<Int> {
        val mine = holes(p).filter { board[it] > 0 }
        if (holes(1 - p).any { board[it] > 0 }) return mine
        return mine.filter { from -> path(from, board[from]).any { side(it) != p } }
    }

    /** Joue [from] sur les nombres seuls ; renvoie les graines récoltées. */
    fun sow(board: IntArray, from: Int): Int {
        val taken = captures(board, from)
        val path = path(from, board[from])
        board[from] = 0
        path.forEach { board[it]++ }
        return taken.sumOf { h -> board[h].also { board[h] = 0 } }
    }
}

class AwaleGame(target: Int = 1, random: Random = Random()) : RoundGame(target, random) {
    /** Chaque graine a son numéro, pour que l'écran la suive d'un trou à l'autre. */
    private var holes = List(12) { mutableListOf<Int>() }
    private var stores = List(2) { mutableListOf<Int>() }

    /** Positions déjà vues depuis la dernière récolte : la troisième fois, la partie tourne en rond. */
    private var seen = mutableListOf<String>()

    init {
        begin()
    }

    private val board get() = IntArray(12) { holes[it].size }
    override val introMs get() = if (event.optString("t") == "sow") event.getJSONArray("path").length() * AwaleRules.SEED_MS + 500L else 0

    override fun deal() {
        val bag = (0 until Awale.SEEDS).toMutableList()
        holes = List(12) { MutableList(4) { bag.removeAt(bag.lastIndex) } }
        stores = List(2) { mutableListOf() }
        seen.clear()
    }

    override fun play(p: Int, type: String, a: JSONObject): Boolean {
        val from = a.optInt("h", -1)
        if (type != "sow" || from !in Awale.legal(board, p)) return false
        val before = board
        val taken = Awale.captures(before, from)
        val path = Awale.path(from, before[from])
        val seeds = holes[from].toList()
        holes[from].clear()
        path.forEachIndexed { i, h -> holes[h] += seeds[i] }
        val won = taken.flatMap { h -> holes[h].toList().also { holes[h].clear() } }
        stores[p] += won
        happened("sow", p) { put("h", from).put("path", path.json()).put("taken", taken.json()).put("won", won.json()).put("seeds", seeds.json()) }
        if (won.isNotEmpty()) seen.clear()
        next()
        val key = "$turn:" + board.joinToString(",")
        seen += key
        val stuck = Awale.legal(board, turn).isEmpty()
        if (stores.any { it.size >= Awale.WIN } || stuck || seen.count { it == key } >= 3 || seen.size > 120) finish(stuck)
        return true
    }

    private fun finish(stuck: Boolean) {
        // Les graines encore en jeu vont à celui qui les a dans son camp.
        if (stores.none { it.size >= Awale.WIN }) for (p in 0..1) for (h in Awale.holes(p)) {
            stores[p] += holes[h]
            holes[h].clear()
        }
        val (a, b) = stores.map { it.size }
        val winner = if (a == b) -1 else if (a > b) 0 else 1
        endRound(winner, 1, if (stuck) "stuck" else if (stores.any { it.size >= Awale.WIN }) "won" else "loop")
    }

    override fun playForTimeout() {
        if (AwaleBot.best(board, turn, 3)?.let { play(turn, "sow", action("sow") { put("h", it) }) } == true) event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("holes", holes.json()).put("stores", stores.json())
        if (player == null) j.put("seen", JSONArray(seen))
    }

    override fun read(j: JSONObject) {
        holes = j.lists("holes").map { it.toMutableList() }
        stores = j.lists("stores").map { it.toMutableList() }
        seen = j.getJSONArray("seen").let { a -> MutableList(a.length()) { a.getString(it) } }
    }

    companion object {
        fun restore(j: JSONObject) = AwaleGame().apply { load(j) }
    }
}

object AwaleRules {
    /** Temps entre deux graines semées à l'écran. */
    const val SEED_MS = 170L
}

/** Le bot regarde quelques coups d'avance. Il ne voit que les nombres de graines, comme le joueur. */
object AwaleBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != "PLAY") return if (me in view.list("ready")) null else action("ready")
        if (view.getInt("turn") != me) return null
        val board = view.lists("holes").map { it.size }.toIntArray()
        return best(board, me, 6)?.let { action("sow") { put("h", it) } }
    }

    fun best(board: IntArray, p: Int, depth: Int): Int? {
        var alpha = -1000
        var best: Int? = null
        // Mélangés : à valeur égale, le bot ne joue pas toujours pareil.
        for (h in Awale.legal(board, p).shuffled()) {
            val next = board.copyOf()
            val won = Awale.sow(next, h)
            val value = won * 10 - search(next, 1 - p, depth - 1, -1000, -(alpha - won * 10))
            if (best == null || value > alpha) {
                alpha = maxOf(alpha, value)
                best = h
            }
        }
        return best
    }

    private fun search(board: IntArray, p: Int, depth: Int, low: Int, high: Int): Int {
        val moves = Awale.legal(board, p)
        if (moves.isEmpty()) return (Awale.holes(p).sumOf { board[it] } - Awale.holes(1 - p).sumOf { board[it] }) * 10
        // À bout de réflexion : mieux vaut avoir des graines chez soi et peu de trous fragiles.
        if (depth <= 0) return Awale.holes(p).sumOf { weight(board[it]) } - Awale.holes(1 - p).sumOf { weight(board[it]) }
        var alpha = low
        for (h in moves) {
            val next = board.copyOf()
            val won = Awale.sow(next, h) * 10
            alpha = maxOf(alpha, won - search(next, 1 - p, depth - 1, won - high, won - alpha))
            if (alpha >= high) break
        }
        return alpha
    }

    private fun weight(seeds: Int) = when (seeds) {
        0 -> -3
        1, 2 -> -5
        else -> minOf(seeds, 14)
    }
}

val AwaleDef = GameDef(
    id = "awale",
    name = "Awalé",
    tagline = "Sème tes graines et récolte celles de l'autre",
    rules = listOf(
        "Le but" to "Récolter plus de graines que l'autre : ${Awale.WIN} sur ${Awale.SEEDS} suffisent pour gagner la manche.",
        "Semer" to "Choisis un de tes trous, en bas. Ses graines sont semées une par une dans les trous suivants, vers la droite puis chez l'autre. " +
            "Avec 12 graines ou plus, on saute le trou de départ.",
        "Récolter" to "Si ta dernière graine tombe chez l'autre et porte le trou à 2 ou 3 graines, tu les récoltes. " +
            "Tu récoltes aussi les trous juste avant, tant qu'ils sont chez lui et contiennent 2 ou 3 graines.",
        "Nourrir" to "Si l'autre n'a plus de graines, tu dois lui en donner quand c'est possible. " +
            "Un coup qui lui prendrait tout est permis, mais ne rapporte rien.",
        "Fin" to "Si un joueur ne peut plus jouer, ou si la partie tourne en rond, chacun garde les graines de son camp. " +
            "À égalité, la manche est rejouée. Il faut gagner 1, 2 ou 3 manches.",
    ),
    targets = listOf(1, 2, 3),
    defaultTarget = 1,
    create = { AwaleGame(it) },
    restore = { AwaleGame.restore(it) },
    bot = AwaleBot,
    targetName = { if (it == 1) "1 manche" else "$it manches" },
)
