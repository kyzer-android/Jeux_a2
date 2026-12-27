package com.kyzer.jeuxa2.phase10

/** Une place d'un casier : son numéro (0 si on ne le connaît pas encore) et la carte posée dessus, ou -1. */
data class Cell(val number: Int, val card: Int)

/**
 * La phase qu'on compose en glissant ses cartes, avant de la poser. Un casier par groupe demandé ; chacun retient ses cartes
 * et, pour une suite, le numéro que chacune y tient : c'est ce qui permet de choisir la place d'un joker.
 */
object Draft {
    private fun known(put: Map<Int, Int>) = put.keys.any { !it.isWild }

    /** Les places à montrer, dans l'ordre : celles qui sont prises, et celles qui manquent encore. */
    fun cells(need: Need, put: Map<Int, Int>): List<Cell> {
        if (need.kind != Kind.RUN) {
            val number = if (need.kind == Kind.SET) put.keys.firstOrNull { !it.isWild }?.value ?: 0 else 0
            return put.keys.sortedBy { it.isWild }.map { Cell(number, it) } + List(maxOf(0, need.size - put.size)) { Cell(number, -1) }
        }
        val at = put.entries.associate { it.value to it.key }
        if (!known(put)) return (1..maxOf(need.size, at.keys.maxOrNull() ?: 0)).map { Cell(0, at[it] ?: -1) }
        var low = at.keys.min()
        var high = at.keys.max()
        while (high - low + 1 < need.size) if (high < 12) high++ else low--
        return (low..high).map { Cell(it, at[it] ?: -1) }
    }

    /** Ajoute [card], à la place [at] si elle est donnée. Null si elle ne peut pas aller dans ce casier. */
    fun add(need: Need, put: Map<Int, Int>, card: Int, at: Int? = null): Map<Int, Int>? {
        if (card.isSkip) return null
        val rest = put - card
        if (need.kind != Kind.RUN) {
            val first = rest.keys.firstOrNull { !it.isWild }
            val same = card.isWild || first == null || if (need.kind == Kind.SET) card.value == first.value else card.hue == first.hue
            return if (same) rest + (card to 0) else null
        }
        val cells = cells(need, rest)
        if (card.isWild) {
            // Un joker va à la place libre la plus proche, ou prolonge la suite.
            val base = if (known(rest)) cells[0].number else 1
            val free = cells.indices.filter { cells[it].card < 0 }.map { it + base }
            val ends = listOf(base + cells.size, base - 1).filter { it in 1..12 && (known(rest) || it > base) }
            val wish = at?.plus(base)
            val number = when {
                wish == null -> free.firstOrNull() ?: ends.firstOrNull()
                wish in free || wish in ends -> wish
                free.isNotEmpty() -> free.minBy { kotlin.math.abs(it - wish) }
                else -> ends.minByOrNull { kotlin.math.abs(it - wish) }
            } ?: return null
            return rest + (card to number)
        }
        if (known(rest)) {
            val there = rest.entries.firstOrNull { it.value == card.value }?.key
            // Un joker laisse sa place à la vraie carte et retourne dans la main.
            return if (there == null) rest + (card to card.value) else if (there.isWild) rest - there + (card to card.value) else null
        }
        // Première vraie carte : elle donne leur numéro aux jokers déjà posés, selon la place où on la lâche.
        val slot = (at ?: cells.indexOfFirst { it.card < 0 }).let { if (it < 0) cells.size else it } + 1
        val out = mutableMapOf(card to card.value)
        for ((wild, number) in rest.entries.sortedBy { it.value }) {
            val n = (number + card.value - slot).takeIf { it in 1..12 && it !in out.values }
                ?: (1..12).filter { it !in out.values }.minBy { kotlin.math.abs(it - card.value) }
            out[wild] = n
        }
        return out
    }

    /** Le groupe, s'il est complet et sans trou. */
    fun group(need: Need, put: Map<Int, Int>): Group? {
        if (put.size < need.size || !known(put)) return null
        if (need.kind != Kind.RUN) return Group(need.kind, put.keys.sortedBy { it.isWild })
        val line = put.entries.sortedBy { it.value }
        return if (line.last().value - line.first().value + 1 == line.size) Group(Kind.RUN, line.map { it.key }, line.first().value) else null
    }
}
