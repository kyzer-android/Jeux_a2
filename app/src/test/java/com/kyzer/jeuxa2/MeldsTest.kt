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
}
