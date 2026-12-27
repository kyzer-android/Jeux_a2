package com.kyzer.jeuxa2.scene

import kotlin.math.abs
import kotlin.math.tan

/*
 * La main du joueur, la même pour tous les jeux de cartes : son éventail, son ordre et ce que la table en dit.
 * Sans rien d'Android ; ui/CardHand.kt la dessine et suit le doigt.
 */

const val CARD_W = 84f
const val CARD_H = 119f

/** Au-dessus de cette ligne, une carte tenue quitte la main : les voisines ne s'écartent plus pour elle. */
const val LEAVE_Y = 196f

/** Sous cette ligne, une carte venue d'ailleurs entre dans la main. */
const val ENTER_Y = 176f

/** Zone de la main, pour [Layout.drop] : une carte prise sur la table y est lâchée. */
const val HAND = "main"

/** Emplacement des cartes tenues en éventail autour de [center]. Les positions sont le coin haut gauche. */
data class Fan(val center: Float = 430f) {
    data class Slot(val x: Float, val y: Float, val tilt: Float)

    fun slot(i: Int, n: Int): Slot {
        val o = i - (n - 1) / 2f
        return Slot(center + o * GAP - CARD_W / 2, 264f + o * o * .75f, o * 1.7f)
    }

    /** Carte visible au point ([x], [y]) parmi [n], ou la plus proche à moins de [margin]. */
    fun at(x: Float, y: Float, n: Int, margin: Float): Int? {
        if (n == 0) return null
        /** Bord gauche de la carte [i] à la hauteur du doigt, en tenant compte de son inclinaison. */
        fun left(i: Int): Float {
            val s = slot(i, n)
            return s.x + tan(Math.toRadians(s.tilt.toDouble())).toFloat() * (s.y + CARD_H - y)
        }
        if (x < left(0) - margin || x > left(n - 1) + CARD_W + margin) return null
        // Une carte recouvre la précédente : c'est la dernière dont le bord gauche est dépassé.
        val i = (n - 1 downTo 0).firstOrNull { x >= left(it) } ?: 0
        return i.takeIf { y > slot(i, n).y - margin }
    }

    /** Place la plus proche pour une carte dont le bord gauche est en [x]. */
    fun nearest(x: Float, n: Int) = (0 until n).minByOrNull { abs(slot(it, n).x - x) } ?: 0

    companion object {
        const val GAP = 47f
    }
}

/** L'ordre choisi par le joueur. Purement local : l'autre n'en sait rien. */
object HandOrder {
    /** [hand] dans l'ordre [order] ; une carte nouvelle va à la place [place], ou à la fin. */
    fun arrange(order: List<Int>, hand: List<Int>, place: Int? = null): List<Int> {
        val kept = order.filter { it in hand }
        val new = hand - kept.toSet()
        return if (new.size == 1 && place != null) kept.toMutableList().apply { add(place.coerceIn(0, size), new[0]) } else kept + new
    }

    fun move(cards: List<Int>, card: Int, to: Int) = (cards - card).toMutableList().apply { add(to.coerceIn(0, size), card) }.toList()

    /** Le bouton « Ranger » : passe au rangement suivant, ou revient au premier si le joueur a tout changé. */
    fun tidy(cards: List<Int>, sorts: List<Comparator<Int>>): List<Int> {
        val all = sorts.map { cards.sortedWith(it) }
        return all[(all.indexOf(cards) + 1) % all.size]
    }
}

/** Ma main, telle qu'un jeu la décrit. */
class Hand(
    /** Mes cartes, sauf celles que j'ai déjà glissées sur la table sans valider. */
    val cards: List<Int>,
    val back: Look,
    /** D'où viennent les cartes piochées. */
    val deck: From,
    /** Façons de ranger ; la première sert après la distribution. */
    val sorts: List<Comparator<Int>>,
    val fan: Fan = Fan(),
    /** Cartes choisies, relevées. */
    val raised: Set<Int> = emptySet(),
    /** Cartes que l'app signale. */
    val marked: Set<Int> = emptySet(),
    /** Dernière carte piochée. */
    val fresh: Int = -1,
    /** Cartes injouables, estompées. */
    val dim: Set<Int> = emptySet(),
    /** Petit mot au-dessus d'une carte. */
    val tags: Map<Int, String> = emptyMap(),
    /** Temps entre deux cartes à la distribution, en ms, et attente avant la première. */
    val pace: Int = 140,
    val look: (Int) -> Look,
)
