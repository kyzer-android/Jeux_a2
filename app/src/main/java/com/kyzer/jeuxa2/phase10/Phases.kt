package com.kyzer.jeuxa2.phase10

/** 96 cartes de 1 à 12 en quatre couleurs (deux fois), 8 jokers, 4 cartes « Passe ». */
const val PHASE_CARDS = 108

val Int.isWild get() = this in 96..103
val Int.isSkip get() = this >= 104

/** De 1 à 12 ; 0 pour un joker ou une carte Passe. */
val Int.value get() = if (this >= 96) 0 else this % 12 + 1

/** Couleur de 0 à 3 ; -1 pour un joker ou une carte Passe. */
val Int.hue get() = if (this >= 96) -1 else this % 48 / 12

/** Points perdus si la carte reste en main. */
val Int.cost get() = if (isWild) 25 else if (isSkip) 15 else if (value >= 10) 10 else 5

enum class Kind { SET, RUN, COLOR }

/** Ce qu'il faut réunir : un brelan de 3, une suite de 4… */
data class Need(val kind: Kind, val size: Int) {
    val text get() = when (kind) {
        Kind.SET -> if (size == 2) "une paire" else "$size pareilles"
        Kind.RUN -> "une suite de $size"
        Kind.COLOR -> "$size d'une couleur"
    }
}

/** Un groupe posé sur la table. Dans une suite, les cartes sont dans l'ordre et [low] est le premier numéro. */
data class Group(val kind: Kind, val cards: List<Int>, val low: Int = 0) {
    val high get() = low + cards.size - 1

    /** Où ajouter [card] : 1 à la fin, -1 au début, 0 si elle ne va pas ici. */
    fun fits(card: Int): Int = when {
        card.isSkip -> 0
        kind == Kind.SET -> if (card.isWild || card.value == number) 1 else 0
        kind == Kind.COLOR -> if (card.isWild || card.hue == cards.first { !it.isWild }.hue) 1 else 0
        card.isWild -> if (high < 12) 1 else if (low > 1) -1 else 0
        card.value == high + 1 && high < 12 -> 1
        card.value == low - 1 -> -1
        else -> 0
    }

    /** Côtés où [card] peut aller : un joker peut prolonger une suite par les deux bouts. */
    fun sides(card: Int): List<Int> =
        if (kind == Kind.RUN && card.isWild) listOf(1, -1).filter { if (it == 1) high < 12 else low > 1 } else listOf(fits(card)).filter { it != 0 }

    /** Numéro commun d'un brelan. */
    val number get() = cards.firstOrNull { !it.isWild }?.value ?: 0

    /** Le groupe avec [card] en plus, du côté [side] si elle peut y aller. */
    fun plus(card: Int, side: Int = 0) = when (if (side in sides(card)) side else fits(card)) {
        1 -> copy(cards = cards + card)
        -1 -> copy(cards = listOf(card) + cards, low = low - 1)
        else -> this
    }
}

object Phases {
    private fun set(n: Int) = Need(Kind.SET, n)
    private fun run(n: Int) = Need(Kind.RUN, n)

    /** Les dix phases, dans l'ordre. */
    val ALL = listOf(
        listOf(set(3), set(3)), listOf(set(3), run(4)), listOf(set(4), run(4)), listOf(run(7)), listOf(run(8)),
        listOf(run(9)), listOf(set(4), set(4)), listOf(Need(Kind.COLOR, 7)), listOf(set(5), set(2)), listOf(set(5), set(3)),
    )

    /** « 2 fois 3 pareilles », « 3 pareilles + une suite de 4 »… */
    fun text(phase: Int): String {
        val needs = ALL[phase - 1]
        return if (needs.size == 2 && needs[0] == needs[1]) "2 fois ${needs[0].text}" else needs.joinToString(" + ") { it.text }
    }

    /** Toutes les façons utiles de remplir un besoin. [full] : complètes ; sinon les meilleures ébauches. */
    private fun candidates(cards: List<Int>, need: Need): List<Group> {
        val wild = cards.filter { it.isWild }
        val real = cards.filter { !it.isWild && !it.isSkip }
        val out = mutableListOf<Group>()
        when (need.kind) {
            Kind.SET -> for ((_, same) in real.groupBy { it.value }) {
                val use = same.take(need.size)
                if (use.size + wild.size >= need.size) out += Group(Kind.SET, use + wild.take(need.size - use.size))
            }
            Kind.COLOR -> for ((_, same) in real.groupBy { it.hue }) {
                val use = same.sortedByDescending { it.cost }.take(need.size)
                if (use.size + wild.size >= need.size) out += Group(Kind.COLOR, use + wild.take(need.size - use.size))
            }
            Kind.RUN -> for (low in 1..13 - need.size) {
                val left = wild.toMutableList()
                val line = mutableListOf<Int>()
                for (n in low until low + need.size) line += real.firstOrNull { it.value == n } ?: left.removeFirstOrNull() ?: break
                if (line.size == need.size && line.any { !it.isWild }) out += Group(Kind.RUN, line, low)
            }
        }
        return out
    }

    /** La meilleure façon de poser la phase avec ces cartes : le moins de jokers possible, puis les cartes les plus chères. */
    fun find(cards: List<Int>, phase: Int): List<Group>? {
        val needs = ALL[phase - 1]
        val all = candidates(cards, needs[0]).flatMap { a ->
            if (needs.size == 1) listOf(listOf(a)) else candidates(cards - a.cards.toSet(), needs[1]).map { listOf(a, it) }
        }
        return all.minByOrNull { groups -> groups.sumOf { g -> g.cards.sumOf { if (it.isWild) 100_000 else -it.cost * 100 - it.value } } }
    }

    /** Pose la phase avec exactement ces cartes, celles en plus prolongeant les groupes. Null si c'est impossible. */
    fun exact(cards: List<Int>, phase: Int): List<Group>? {
        var groups = find(cards, phase) ?: return null
        val left = (cards - groups.flatMap { it.cards }.toSet()).toMutableList()
        while (left.isNotEmpty()) {
            val card = left.firstOrNull { c -> groups.any { it.fits(c) != 0 } } ?: return null
            val at = groups.indexOfFirst { it.fits(card) != 0 }
            groups = groups.mapIndexed { i, g -> if (i == at) g.plus(card) else g }
            left -= card
        }
        return groups
    }

    /** Ces groupes remplissent-ils la phase ? Vérifie ce que le téléphone de l'autre envoie. */
    fun valid(groups: List<Group>, phase: Int): Boolean {
        val needs = ALL[phase - 1]
        return groups.size == needs.size && groups.indices.all { i ->
            val g = groups[i]
            g.kind == needs[i].kind && g.cards.size >= needs[i].size && g.cards.any { !it.isWild } && g.cards.none { it.isSkip } && when (g.kind) {
                Kind.SET -> g.cards.filter { !it.isWild }.distinctBy { it.value }.size == 1
                Kind.COLOR -> g.cards.filter { !it.isWild }.distinctBy { it.hue }.size == 1
                Kind.RUN -> g.low >= 1 && g.high <= 12 && g.cards.withIndex().all { (k, c) -> c.isWild || c.value == g.low + k }
            }
        }
    }

    /** Nombre de cartes qui manquent pour la phase. Sert au bot. */
    fun missing(cards: List<Int>, phase: Int): Int {
        val wild = cards.count { it.isWild }
        val real = cards.filter { !it.isWild && !it.isSkip }
        /** Meilleures ébauches d'un besoin : les vraies cartes qui serviraient. */
        fun parts(from: List<Int>, need: Need): List<List<Int>> = when (need.kind) {
            Kind.SET -> from.groupBy { it.value }.values.map { it.take(need.size) }
            Kind.COLOR -> from.groupBy { it.hue }.values.map { it.take(need.size) }
            Kind.RUN -> (1..13 - need.size).map { low -> (low until low + need.size).mapNotNull { n -> from.firstOrNull { it.value == n } } }
        }.ifEmpty { listOf(emptyList()) }
        val needs = ALL[phase - 1]
        val total = needs.sumOf { it.size }
        val best = parts(real, needs[0]).maxOf { a -> a.size + if (needs.size == 1) 0 else parts(real - a.toSet(), needs[1]).maxOf { it.size } }
        return maxOf(0, total - best - wild)
    }
}
