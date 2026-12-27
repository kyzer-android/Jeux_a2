package com.kyzer.jeuxa2.skipbo

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.RoundGame
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import org.json.JSONObject
import java.util.Random

object SkipBo {
    /** 144 cartes de 1 à 12, puis 18 jokers. */
    const val CARDS = 162
    const val TOP = 12
    const val HAND = 5
    const val POINTS = 500

    /** Valeurs proposées : la taille du talon pour une seule manche, ou une partie en 500 points. */
    val TARGETS = listOf(10, 20, 30, POINTS)
    fun stockFor(target: Int) = if (target == POINTS) 30 else target
}

val Int.isWild get() = this >= 144

/** De 1 à 12 ; 0 pour un joker. */
val Int.value get() = if (isWild) 0 else this % 12 + 1

/** D'où vient une carte jouée : le talon, la main ou le dessus d'une défausse. */
class SkipBoGame(target: Int = 10, random: Random = Random()) : RoundGame(target, random) {
    private var draw = mutableListOf<Int>()

    /** Suites terminées, remélangées quand la pioche est vide. */
    private var done = mutableListOf<Int>()
    private var stocks = List(2) { mutableListOf<Int>() }
    private var hands = List(2) { mutableListOf<Int>() }
    private var discards = List(2) { List(4) { mutableListOf<Int>() } }

    /** Une pile de n cartes attend le n + 1. */
    private var piles = List(4) { mutableListOf<Int>() }

    /** Tours terminés sans pouvoir jouer ni piocher. */
    private var stuck = 0

    init {
        begin()
    }

    override fun won() = if (target == SkipBo.POINTS) super.won() else scores.any { it >= 1 }

    override val dealMs get() = 1200L

    override fun deal() {
        draw = (0 until SkipBo.CARDS).toMutableList().apply { shuffle(random) }
        done.clear()
        stuck = 0
        stocks = List(2) { MutableList(SkipBo.stockFor(target)) { draw.removeAt(draw.lastIndex) } }
        hands = List(2) { mutableListOf() }
        discards = List(2) { List(4) { mutableListOf() } }
        piles = List(4) { mutableListOf() }
        fill(turn)
    }

    /** Complète la main à cinq cartes. */
    private fun fill(p: Int) {
        while (hands[p].size < SkipBo.HAND) {
            if (draw.isEmpty()) {
                if (done.isEmpty()) return
                draw = done.toMutableList().apply { shuffle(random) }
                done.clear()
            }
            hands[p] += draw.removeAt(draw.lastIndex)
        }
    }

    override fun play(p: Int, type: String, a: JSONObject): Boolean = when (type) {
        "play" -> lay(p, a.optInt("c", -1), a.optInt("p", -1))
        "discard" -> discard(p, a.optInt("c", -1), a.optInt("d", -1))
        "pass" -> hands[p].isEmpty() && pass(p)
        else -> false
    }

    private fun lay(p: Int, card: Int, pile: Int): Boolean {
        if (pile !in 0..3 || card < 0 || !(card.isWild || card.value == piles[pile].size + 1)) return false
        val from = when {
            stocks[p].lastOrNull() == card -> stocks[p]
            card in hands[p] -> hands[p]
            else -> discards[p].firstOrNull { it.lastOrNull() == card } ?: return false
        }
        from.remove(card)
        piles[pile] += card
        val full = piles[pile].size == SkipBo.TOP
        happened("play", p) { put("c", card).put("p", pile).put("stock", from === stocks[p]).put("full", full) }
        stuck = 0
        if (stocks[p].isEmpty()) {
            val left = stocks[1 - p].size
            endRound(p, if (target == SkipBo.POINTS) 25 + 5 * left else 1, "out") { put("left", left) }
            return true
        }
        if (full) {
            done += piles[pile]
            piles[pile].clear()
        }
        if (hands[p].isEmpty()) fill(p)
        return true
    }

    private fun discard(p: Int, card: Int, to: Int): Boolean {
        if (card !in hands[p] || to !in 0..3) return false
        hands[p].remove(card)
        discards[p][to] += card
        happened("discard", p) { put("c", card).put("d", to) }
        stuck = 0
        next()
        fill(turn)
        return true
    }

    /** Main vide et plus rien à piocher : cela n'arrive presque jamais, mais la partie doit pouvoir continuer. */
    private fun pass(p: Int): Boolean {
        happened("pass", p)
        if (++stuck >= 2) {
            val (a, b) = stocks.map { it.size }
            endRound(if (a == b) -1 else if (a < b) 0 else 1, if (target == SkipBo.POINTS) 25 else 1, "stuck") { put("left", maxOf(a, b)) }
            return true
        }
        next()
        fill(turn)
        return true
    }

    override fun playForTimeout() {
        val p = turn
        val a = SkipBoBot.discard(hands[p], discards[p])
        if (if (a == null) pass(p) else play(p, "discard", a)) event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("piles", piles.json()).put("draw", draw.size).put("stockCount", stocks.map { it.size }.json())
            .put("tops", stocks.map { it.lastOrNull() ?: -1 }.json()).put("discard0", discards[0].json()).put("discard1", discards[1].json())
        if (player == null) j.put("cards", draw.json()).put("done", done.json()).put("stocks", stocks.json()).put("hands", hands.json()).put("stuck", stuck)
        else j.put("hand", hands[player].json()).put("oppHand", hands[1 - player].size)
    }

    override fun read(j: JSONObject) {
        draw = j.list("cards").toMutableList()
        done = j.list("done").toMutableList()
        stocks = j.lists("stocks").map { it.toMutableList() }
        hands = j.lists("hands").map { it.toMutableList() }
        discards = List(2) { p -> j.lists("discard$p").map { it.toMutableList() } }
        piles = j.lists("piles").map { it.toMutableList() }
        stuck = j.getInt("stuck")
    }

    companion object {
        fun restore(j: JSONObject) = SkipBoGame().apply { load(j) }
    }
}

object SkipBoBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != "PLAY") return if (me in view.list("ready")) null else action("ready")
        if (view.getInt("turn") != me) return null
        val hand = view.list("hand")
        val mine = view.lists("discard$me")
        val piles = view.lists("piles").map { it.size }
        val stock = view.list("tops")[me]
        val his = view.list("tops")[1 - me].takeIf { it >= 0 }?.takeIf { !it.isWild }?.value ?: 0
        fun lay(card: Int, pile: Int) = action("play") { put("c", card).put("p", pile) }

        // 1. Se débarrasser de la carte du talon, en préparant une pile s'il le faut.
        if (stock.isWild) return lay(stock, piles.indices.minBy { i -> if (piles[i] + 1 == his - 1) 50 else 12 - piles[i] })
        piles.indices.firstOrNull { piles[it] + 1 == stock.value }?.let { return lay(stock, it) }
        val plan = piles.indices.mapNotNull { i -> bridge(piles[i], stock.value, hand, mine)?.let { i to it } }
            .minByOrNull { (_, cards) -> cards.count { it.isWild } * 10 + cards.size }
        if (plan != null) return lay(plan.second.first(), plan.first)

        // 2. Vider sa main ou ses défausses, sans servir la carte dont l'autre a besoin.
        val tops = mine.mapNotNull { it.lastOrNull() }
        for (card in tops + hand) if (!card.isWild) {
            val pile = piles.indices.firstOrNull { piles[it] + 1 == card.value } ?: continue
            if (card.value != his - 1 || hand.size == 1) return lay(card, pile)
        }
        return discard(hand, mine) ?: action("pass")
    }

    /** Cartes à jouer, dans l'ordre, pour amener une pile de [from] à la carte juste avant [to]. Null si c'est impossible. */
    private fun bridge(from: Int, to: Int, hand: List<Int>, discards: List<List<Int>>): List<Int>? {
        if (from >= to) return null
        val cards = hand.toMutableList()
        val left = discards.map { it.toMutableList() }
        val out = mutableListOf<Int>()
        for (n in from + 1 until to) {
            val pile = left.firstOrNull { it.lastOrNull()?.value == n && it.last().isWild.not() }
            val card = pile?.last() ?: cards.firstOrNull { it.value == n && !it.isWild } ?: cards.firstOrNull { it.isWild } ?: left.mapNotNull { it.lastOrNull() }.firstOrNull { it.isWild } ?: return null
            if (!cards.remove(card)) left.first { it.lastOrNull() == card }.removeAt(left.first { it.lastOrNull() == card }.lastIndex)
            out += card
        }
        return out
    }

    /** Finir le tour : la défausse qui cache le moins de cartes utiles. */
    fun discard(hand: List<Int>, discards: List<List<Int>>): JSONObject? {
        var best: JSONObject? = null
        var top = -1e9
        for (card in hand) for (d in 0..3) {
            val pile = discards[d]
            val under = pile.lastOrNull()
            val v = (if (card.isWild) -60.0 else card.value * .4) + when {
                under == null -> if (discards.count { it.isEmpty() } > 1) 4.0 else 1.0
                under.isWild -> -50.0
                under.value == card.value -> 9.0
                under.value == card.value + 1 -> 8.0
                under.value > card.value -> 3.0
                else -> -2.0 - pile.size * .3
            }
            if (v > top) {
                top = v
                best = action("discard") { put("c", card).put("d", d) }
            }
        }
        return best
    }
}

val SkipBoDef = GameDef(
    id = "skip-bo",
    name = "Skip-Bo",
    tagline = "Vide ton talon en construisant des suites de 1 à 12",
    rules = listOf(
        "Le but" to "Être le premier à jouer toutes les cartes de son talon.",
        "Ton tour" to "Ta main est complétée à 5 cartes. Joue autant de cartes que tu veux sur les quatre piles du milieu, qui montent de 1 à 12, " +
            "puis défausse une carte pour finir.",
        "Tes cartes" to "Tu peux jouer la carte visible de ton talon, celles de ta main et le dessus de tes quatre défausses. " +
            "Si tu joues tes 5 cartes, tu en repioches 5 et tu continues.",
        "Joker" to "Il remplace n'importe quelle carte.",
        "Parties" to "Une seule manche, avec un talon de 10, 20 ou 30 cartes. Ou 500 points avec des talons de 30 : " +
            "le gagnant de la manche marque 25, plus 5 par carte restée dans le talon de l'autre.",
        "Temps écoulé" to "Une carte de ta main est défaussée à ta place.",
    ),
    targets = SkipBo.TARGETS,
    defaultTarget = 20,
    create = { SkipBoGame(it) },
    restore = { SkipBoGame.restore(it) },
    bot = SkipBoBot,
    targetName = { if (it == SkipBo.POINTS) "$it points" else "$it cartes" },
)
