package com.kyzer.jeuxa2

import com.kyzer.jeuxa2.ginrami.CARREAU
import com.kyzer.jeuxa2.ginrami.COEUR
import com.kyzer.jeuxa2.ginrami.Melds
import com.kyzer.jeuxa2.ginrami.PIQUE
import com.kyzer.jeuxa2.ginrami.TREFLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeldsTest {
    /** "7c" = 7 de cœur ; p, c, t, k = pique, cœur, trèfle, carreau (k). V/D/R = figures. */
    private fun cards(text: String) = text.split(" ").map { s ->
        val suit = mapOf('p' to PIQUE, 'c' to COEUR, 't' to TREFLE, 'k' to CARREAU).getValue(s.last())
        val rank = listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "V", "D", "R").indexOf(s.dropLast(1))
        suit * 13 + rank
    }

    @Test fun `gin avec suite et brelans`() {
        assertEquals(0, Melds.best(cards("Ap 2p 3p 4p 7c 7t 7k Rc Rt Rk")).deadwood)
    }

    @Test fun `valeur des points morts`() {
        assertEquals(1 + 10 + 10 + 5, Melds.best(cards("Ap Vc Rt 5k")).deadwood)
    }

    @Test fun `l'as ne suit pas le roi`() {
        assertEquals(21, Melds.best(cards("Dp Rp Ap")).deadwood)
    }

    @Test fun `une suite ne passe pas d'une couleur a l'autre`() {
        assertEquals(12, Melds.best(cards("Rp Ac").plus(cards("At"))).deadwood)
    }

    @Test fun `la carte partagee va a la meilleure combinaison`() {
        // Le 7 de coeur sert au brelan de 7 ou a la suite 7-8-9 : la suite economise plus.
        val a = Melds.best(cards("7c 8c 9c 7p 7t"))
        assertEquals(14, a.deadwood)
        // Avec le quatrieme 7, on garde le brelan ET la suite.
        assertEquals(0, Melds.best(cards("7c 8c 9c 7p 7t 7k")).deadwood)
    }

    @Test fun `ajouts en chaine sur une suite`() {
        val d = Melds.bestDefense(cards("5c 4c 9c Rp"), listOf(cards("6c 7c 8c")))
        assertEquals(10, d.deadwood)
        assertEquals(cards("5c 4c 9c").toSet(), d.laidOff.toSet())
    }

    @Test fun `ajout sur un brelan mais pas sur un carre`() {
        assertEquals(0, Melds.bestDefense(cards("6k"), listOf(cards("6c 6p 6t"))).deadwood)
        assertEquals(7, Melds.bestDefense(cards("7k"), listOf(cards("6c 6p 6t 6k"))).deadwood)
    }

    @Test fun `la defense garde toutes les cartes`() {
        val hand = cards("5c 4c 9c Rp Dp Vp 2t 2k 2p 8t")
        val d = Melds.bestDefense(hand, listOf(cards("6c 7c 8c")))
        assertEquals(hand.toSet(), (d.melds.flatten() + d.laidOff + d.rest).toSet())
        assertEquals(8, d.deadwood)
        assertTrue(d.melds.size == 2)
    }

    @Test fun `une combinaison n'est reconnue que si ses cartes sont rangees cote a cote`() {
        assertEquals(listOf(0..2), Melds.arranged(cards("3t 2t At Ap Ac 2c 4c")))
        assertEquals(emptyList<IntRange>(), Melds.arranged(cards("3t Rp 2t At 9k")))
        // Suite dans le desordre : rien. Montante ou descendante : oui.
        assertEquals(emptyList<IntRange>(), Melds.arranged(cards("4c 6c 5c")))
        assertEquals(listOf(0..3, 4..6), Melds.arranged(cards("7c 6c 5c 4c 9p 9k 9t Rt")))
        // Roi et as, ou deux couleurs, ne se suivent pas.
        assertEquals(emptyList<IntRange>(), Melds.arranged(cards("Dp Rp Ac 2c")))
        // Carte partagee : on garde le decoupage qui vaut le plus.
        assertEquals(listOf(0..2), Melds.arranged(cards("9p 9k 9c 8c 7c")).filter { it.first == 0 })
    }

    @Test fun `frapper rejette la plus grosse carte morte`() {
        // La main de la capture : 3-2-A de trefle, quatre valets, et 4 isolees.
        val hand = cards("3t 2t At Ap Ac 2c 4c Vk Vt Vc Vp")
        assertEquals(cards("4c")[0], Melds.knockCard(hand, null))
        assertEquals(cards("2c")[0], Melds.knockCard(hand, cards("4c")[0]))
        assertEquals(null, Melds.knockCard(cards("Rp Dc Vt 9k 8p 7c 5t 4k 2p Ac 6t"), null))
    }
}
