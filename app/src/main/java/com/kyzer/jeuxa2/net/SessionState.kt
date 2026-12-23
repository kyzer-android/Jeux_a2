package com.kyzer.jeuxa2.net

import org.json.JSONObject

/** Où en est la connexion, vu de l'interface. */
sealed interface SessionState {
    /** Hôte : on attend l'autre joueur. */
    data class Waiting(val port: Int) : SessionState

    /** Invité : première connexion en cours. */
    data object Connecting : SessionState

    /** Partie en cours. [connected] passe à false le temps d'une coupure. */
    data class Playing(
        val gameId: String,
        val opponent: String,
        val connected: Boolean,
        val view: JSONObject,
        /** Contre le bot : ni réseau, ni sauvegarde, ni historique. */
        val solo: Boolean = false,
    ) : SessionState

    /** La session est finie, avec une explication à afficher. */
    data class Ended(val reason: String) : SessionState
}

/** Une partie ouverte, côté hôte ou côté invité. L'interface ne voit que ça. */
interface Session {
    fun act(action: JSONObject)
    fun stop()
}

/** Qui je suis, envoyé à l'autre téléphone. */
data class Identity(val id: String, val name: String, val version: Int)
