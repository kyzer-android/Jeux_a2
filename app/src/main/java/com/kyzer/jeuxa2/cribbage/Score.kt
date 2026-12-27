package com.kyzer.jeuxa2.cribbage

import com.kyzer.jeuxa2.ginrami.points
import com.kyzer.jeuxa2.ginrami.rank
import com.kyzer.jeuxa2.ginrami.suit

const val VALET = 10

/** Une ligne du décompte : « 2 quinze », 4 points. */
data class Line(val text: String, val points: Int)

object Score {
    /** Compte une main (ou le crib) avec la carte retournée. */
    fun hand(cards: List<Int>, starter: Int, crib: Boolean): List<Line> {
        val all = cards + starter
        val out = mutableListOf<Line>()
        val fifteens = (1 until (1 shl all.size)).count { mask -> all.indices.sumOf { if (mask shr it and 1 == 1) all[it].points else 0 } == 15 }
        if (fifteens > 0) out += Line(if (fifteens == 1) "1 quinze" else "$fifteens quinze", fifteens * 2)
        val same = all.groupBy { it.rank }.values.filter { it.size > 1 }
        for (n in 2..4) {
            val count = same.count { it.size == n }
            if (count > 0) out += Line(listOf("Paire", "Brelan", "Carré")[n - 2] + if (count > 1) " x$count" else "", count * n * (n - 1))
        }
        val by = all.groupBy { it.rank }
        var r = 0
        while (r < 13) {
            var end = r
            while (end < 13 && end in by) end++
            if (end - r >= 3) {
                val ways = (r until end).fold(1) { acc, k -> acc * by.getValue(k).size }
                out += Line("Suite de ${end - r}" + if (ways > 1) " x$ways" else "", (end - r) * ways)
            }
            r = maxOf(end, r) + 1
        }
        // Le crib ne marque une couleur que si les cinq cartes en sont.
        if (cards.all { it.suit == cards[0].suit }) {
            if (starter.suit == cards[0].suit) out += Line("Couleur", 5) else if (!crib) out += Line("Couleur", 4)
        }
        if (cards.any { it.rank == VALET && it.suit == starter.suit }) out += Line("Valet de la couleur", 1)
        return out
    }

    /** Points marqués par la dernière carte de [run], les cartes jouées depuis la remise à zéro. */
    fun peg(run: List<Int>): List<Line> {
        val out = mutableListOf<Line>()
        val sum = run.sumOf { it.points }
        if (sum == 15) out += Line("Quinze", 2)
        if (sum == 31) out += Line("Trente et un", 2)
        val same = run.reversed().takeWhile { it.rank == run.last().rank }.size
        if (same >= 2) out += Line(listOf("Paire", "Brelan", "Carré")[minOf(same, 4) - 2], same * (same - 1))
        for (n in run.size downTo 3) {
            val ranks = run.takeLast(n).map { it.rank }.sorted()
            if (ranks.zipWithNext().all { (a, b) -> b == a + 1 }) {
                out += Line("Suite de $n", n)
                break
            }
        }
        return out
    }
}
