package com.kyzer.jeuxa2.net

import com.kyzer.jeuxa2.core.Clock
import org.json.JSONObject

/** Où en est la connexion, vu de l'interface. */
sealed interface SessionState {
    /** Hôte : on attend l'autre joueur. */
    data object Waiting : SessionState

    /** Invité : première connexion en cours. */
    data object Connecting : SessionState

    /** Partie en cours. [connected] passe à false le temps d'une coupure. */
    data class Playing(
        val gameId: String,
        val opponent: String,
        val opponentAvatar: String,
        val connected: Boolean,
        val view: JSONObject,
        /** Null si les tours ne sont pas limités. */
        val clock: Clock? = null,
        /** Contre le bot : ni réseau, ni historique. */
        val solo: Boolean = false,
        /** L'adversaire a ouvert le menu alors que c'est à lui de jouer : le chrono est arrêté. */
        val opponentInMenu: Boolean = false,
    ) : SessionState

    /** La session est finie, avec une explication à afficher. */
    data class Ended(val reason: String) : SessionState
}

/** Ce qu'on dit à celui qui reste quand l'autre s'en va. */
fun leftMessage(playing: SessionState.Playing?): String {
    val name = playing?.opponent?.ifBlank { null } ?: "L'autre joueur"
    return if (playing == null || playing.view.optString("phase") == "MATCH_OVER") "$name a quitté la table."
    else "$name a quitté la table. La partie est gardée : chacun de vous peut la reprendre depuis l'accueil."
}

/** Une partie ouverte, côté hôte ou côté invité. L'interface ne voit que ça. */
interface Session {
    fun act(action: JSONObject)
    fun stop()

    /** L'app passe à l'arrière-plan ou en revient. Sans effet en réseau : voir [setAsleep]. */
    fun setPaused(paused: Boolean) = Unit

    /** Partie à deux : ferme les connexions quand l'app est restée à l'arrière-plan, et les rouvre à son retour. */
    fun setAsleep(asleep: Boolean) = Unit

    /** J'ouvre ou je ferme le menu de la table : mon chrono s'arrête tant que je le lis, mais pas celui de l'autre. */
    fun setMenu(open: Boolean)
}

/** Un autre joueur. */
data class Peer(val id: String, val name: String, val avatar: String)

/** Qui je suis, envoyé à l'autre téléphone. */
data class Identity(val id: String, val name: String, val avatar: String, val version: Int) {
    /** Remplit un message avec mon identité. */
    fun into(m: JSONObject): JSONObject = m.put("v", version).put("id", id).put("name", name).put("avatar", avatar)
}
