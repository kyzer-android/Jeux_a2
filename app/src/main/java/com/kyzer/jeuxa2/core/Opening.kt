package com.kyzer.jeuxa2.core

/**
 * Début d'une partie : le plateau met un moment à arriver sur chaque téléphone.
 * Le chrono et le bot attendent, comme pour la distribution.
 */
class Opening {
    private var match: String? = null
    private var firstTurn: String? = null

    /** À appeler à chaque changement. Vrai une seule fois par partie, reprise comprise. */
    fun begins(match: String, turnKey: String?): Boolean {
        if (match == this.match) return false
        this.match = match
        firstTurn = turnKey
        return true
    }

    /** Ce qui s'ajoute au chrono de ce tour : seul le premier de la partie est concerné. */
    fun extraMs(turnKey: String?) = if (turnKey != null && turnKey == firstTurn) MS else 0

    companion object {
        /** Le plus long des trois mouvements, avec le temps de tourner le téléphone. */
        const val MS = 3_000L
    }
}
