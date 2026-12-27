package com.kyzer.jeuxa2.ramicube

/**
 * Une tuile est un entier de 0 à 105. Les 104 premières forment deux séries identiques de 4 couleurs
 * numérotées de 1 à 13 ; les deux dernières sont les jokers.
 */
const val TILES = 106

val Int.isJoker get() = this >= 104

/** Numéro de 1 à 13 ; 0 pour un joker. */
val Int.number get() = if (isJoker) 0 else this % 13 + 1

/** Couleur de 0 à 3 ; -1 pour un joker. */
val Int.color get() = if (isJoker) -1 else this % 52 / 13

const val NOIR = 0
const val ROUGE = 1
const val BLEU = 2
const val ORANGE = 3

private val COLOR_NAMES = listOf("noir", "rouge", "bleu", "orange")
val Int.tileName get() = if (isJoker) "joker" else "$number $colorName"
private val Int.colorName get() = COLOR_NAMES[color]

/** Points perdus si la tuile reste sur le chevalet. */
val Int.penalty get() = if (isJoker) RamiRules.JOKER_PENALTY else number

/** Une combinaison valable, rangée dans l'ordre, et ce qu'elle vaut (un joker vaut la tuile qu'il remplace). */
data class Reading(val tiles: List<Int>, val value: Int, val run: Boolean)

object Sets {
    /** Lit une combinaison quel que soit l'ordre de ses tuiles ; null si elle n'est pas valable. */
    fun read(tiles: List<Int>): Reading? {
        if (tiles.size < 3) return null
        return listOfNotNull(group(tiles), run(tiles)).maxByOrNull { it.value }
    }

    fun valid(tiles: List<Int>) = read(tiles) != null

    /** 3 ou 4 fois le même numéro, dans des couleurs différentes. */
    private fun group(tiles: List<Int>): Reading? {
        if (tiles.size > 4) return null
        val real = tiles.filter { !it.isJoker }
        val number = real.firstOrNull()?.number ?: return null
        if (real.any { it.number != number } || real.distinctBy { it.color }.size != real.size) return null
        return Reading(real.sortedBy { it.color } + tiles.filter { it.isJoker }, number * tiles.size, run = false)
    }

    /** Au moins 3 numéros qui se suivent dans une couleur. Le 1 ne suit pas le 13. */
    private fun run(tiles: List<Int>): Reading? {
        if (tiles.size > 13) return null
        val real = tiles.filter { !it.isJoker }.sortedBy { it.number }
        if (real.isEmpty() || real.any { it.color != real[0].color } || real.distinctBy { it.number }.size != real.size) return null
        val n = tiles.size
        fun from(first: Int) = Reading(tiles, (first until first + n).sum(), run = true)

        // L'ordre du joueur d'abord : c'est lui qui choisit de quel côté va un joker.
        val at = tiles.indexOfFirst { !it.isJoker }
        val first = tiles[at].number - at
        if (first >= 1 && first + n - 1 <= 13 && tiles.withIndex().all { (i, t) -> t.isJoker || t.number == first + i }) return from(first)

        // Sinon on range : les jokers bouchent les trous, puis prolongent la suite, vers le haut si possible.
        val jokers = tiles.filter { it.isJoker }.toMutableList()
        val out = mutableListOf(real[0])
        for (t in real.drop(1)) {
            while (out.first().number + out.size < t.number) out += jokers.removeLastOrNull() ?: return null
            out += t
        }
        var low = real[0].number
        while (jokers.isNotEmpty()) {
            val j = jokers.removeAt(jokers.lastIndex)
            if (low + out.size <= 13) out += j else {
                out.add(0, j)
                low--
            }
        }
        return if (low < 1) null else Reading(out, (low until low + n).sum(), run = true)
    }

    /** Range une combinaison si elle est valable, ou si elle est en bonne voie ; sinon la laisse comme le joueur l'a posée. */
    fun tidy(tiles: List<Int>): List<Int> {
        read(tiles)?.let { return it.tiles }
        if (tiles.any { it.isJoker }) return tiles
        return if (tiles.distinctBy { it.color }.size == 1) tiles.sortedBy { it.number } else tiles
    }

    /**
     * Coupe en deux une suite où l'on vient d'ajouter un numéro déjà présent : 3-4-5-6-7 et 5 donnent 3-4-5 et 5-6-7.
     * Null si cela ne donne pas deux combinaisons valables.
     */
    fun split(tiles: List<Int>, added: Int): List<List<Int>>? {
        if (added.isJoker) return null
        val twin = tiles.indexOfFirst { it != added && it.number == added.number && it.color == added.color }
        if (twin < 0) return null
        val rest = tiles - added
        val i = rest.indexOf(tiles[twin])
        val low = rest.take(i) + added
        val high = rest.drop(i)
        return listOf(low, high).takeIf { valid(low) && valid(high) }
    }

    /** Les deux morceaux d'une suite dont on retire [taken] au milieu. Null si la tuile est à un bout, ou dans un groupe. */
    fun cut(tiles: List<Int>, taken: Int): List<List<Int>>? {
        // Avec une seule vraie tuile et des jokers, rien ne dit que c'est une suite.
        if (tiles.count { !it.isJoker } < 2 || read(tiles)?.run != true) return null
        val i = tiles.indexOf(taken)
        return if (i <= 0 || i == tiles.lastIndex) null else listOf(tiles.take(i), tiles.drop(i + 1))
    }

    /** Combinaisons formées par des tuiles voisines, dans l'ordre : les positions occupées par chacune. */
    fun formed(line: List<Int?>): List<IntRange> {
        val best = MutableList(line.size + 1) { 0 to emptyList<IntRange>() }
        for (end in 1..line.size) {
            best[end] = best[end - 1]
            for (start in 0..end - 3) {
                val part = line.subList(start, end)
                if (part.any { it == null }) continue
                val tiles = part.filterNotNull()
                val r = read(tiles) ?: continue
                // Une suite doit déjà être dans l'ordre : c'est le joueur qui la forme.
                if (r.run && r.tiles != tiles) continue
                val total = best[start].first + r.value
                if (total > best[end].first) best[end] = total to best[start].second + listOf(start until end)
            }
        }
        return best[line.size].second
    }
}
