package com.kyzer.jeuxa2.ginrami

/** Répartition d'une main : combinaisons, puis cartes isolées. */
data class Arrangement(val melds: List<List<Int>>, val rest: List<Int>) {
    val deadwood get() = rest.sumOf { it.points }
}

/** Défense après une frappe : répartition, plus les cartes ajoutées aux combinaisons adverses. */
data class Defense(val melds: List<List<Int>>, val laidOff: List<Int>, val rest: List<Int>) {
    val deadwood get() = rest.sumOf { it.points }
}

object Melds {

    /** Toutes les combinaisons possibles : brelans, carrés, suites de 3 cartes ou plus. */
    private fun all(hand: List<Int>): List<List<Int>> {
        val out = mutableListOf<List<Int>>()
        for ((_, same) in hand.groupBy { it.rank }) {
            if (same.size >= 3) out += same
            if (same.size == 4) same.forEach { skip -> out += same - skip }
        }
        for ((_, same) in hand.groupBy { it.suit }) {
            val sorted = same.sorted()
            for (i in sorted.indices) {
                var j = i + 1
                while (j < sorted.size && sorted[j] == sorted[j - 1] + 1) {
                    if (j - i >= 2) out += sorted.subList(i, j + 1).toList()
                    j++
                }
            }
        }
        return out
    }

    /** Parcourt toutes les façons de choisir des combinaisons qui ne partagent aucune carte. */
    private fun forEachArrangement(hand: List<Int>, visit: (List<List<Int>>, List<Int>) -> Unit) {
        val melds = all(hand)
        val masks = melds.map { m -> m.fold(0L) { acc, c -> acc or (1L shl c) } }
        fun walk(from: Int, used: Long, chosen: List<List<Int>>) {
            visit(chosen, hand.filter { used and (1L shl it) == 0L })
            for (i in from until melds.size) {
                if (used and masks[i] == 0L) walk(i + 1, used or masks[i], chosen + listOf(melds[i]))
            }
        }
        walk(0, 0L, emptyList())
    }

    /** La répartition qui laisse le moins de points morts. */
    fun best(hand: List<Int>): Arrangement {
        var best = Arrangement(emptyList(), hand)
        forEachArrangement(hand) { melds, rest ->
            if (rest.sumOf { it.points } < best.deadwood) best = Arrangement(melds, rest)
        }
        return best
    }

    /**
     * La meilleure défense face à une frappe : on teste chaque répartition,
     * car casser une de ses combinaisons permet parfois d'en ajouter plus chez l'autre.
     */
    fun bestDefense(hand: List<Int>, knockerMelds: List<List<Int>>): Defense {
        var best: Defense? = null
        forEachArrangement(hand) { melds, rest ->
            val (laid, left) = layOff(rest, knockerMelds)
            val d = Defense(melds, laid, left)
            if (best == null || d.deadwood < best!!.deadwood) best = d
        }
        return best!!
    }

    /** Ajoute le plus de cartes possible aux combinaisons adverses. Renvoie (ajoutées, restantes). */
    private fun layOff(cards: List<Int>, target: List<List<Int>>): Pair<List<Int>, List<Int>> {
        val left = cards.toMutableList()
        val laid = mutableListOf<Int>()
        // Les suites d'abord : une carte posée sur une suite peut en débloquer une autre.
        for (run in target.filter { !isSet(it) }) {
            var low = run.min()
            var high = run.max()
            while (low.rank > 0 && left.remove(low - 1)) laid += --low
            while (high.rank < 12 && left.remove(high + 1)) laid += ++high
        }
        for (set in target.filter { isSet(it) && it.size == 3 }) {
            left.firstOrNull { it.rank == set[0].rank }?.let { left -= it; laid += it }
        }
        return laid to left
    }

    private fun isSet(meld: List<Int>) = meld[0].rank == meld[1].rank
}
