package com.kyzer.jeuxa2.ginrami

/** Une carte est un entier de 0 à 51 : couleur = c / 13, rang = c % 13 (0 = as, 12 = roi). */
val Int.rank get() = this % 13
val Int.suit get() = this / 13

/** Valeur en points morts : as = 1, figures = 10. */
val Int.points get() = minOf(rank + 1, 10)

const val PIQUE = 0
const val COEUR = 1
const val TREFLE = 2
const val CARREAU = 3

private val RANKS = listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "V", "D", "R")
private val SUIT_NAMES = listOf("pique", "cœur", "trèfle", "carreau")

val Int.rankLabel get() = RANKS[rank]
val Int.cardName: String
    get() {
        val r = when (rank) {
            0 -> "as"
            10 -> "valet"
            11 -> "dame"
            12 -> "roi"
            else -> rankLabel
        }
        return "$r de ${SUIT_NAMES[suit]}"
    }
