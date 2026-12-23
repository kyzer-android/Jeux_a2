package com.kyzer.jeuxa2.core

import org.json.JSONObject

/**
 * Contrat que chaque jeu de la collection doit remplir.
 *
 * Le jeu ne tourne que chez l'hôte. Il ne connaît ni le réseau ni l'interface :
 * il reçoit des actions, les valide, et fournit à chaque joueur SA vue de la partie
 * (jamais les cartes cachées de l'autre).
 *
 * Joueur 0 = l'hôte, joueur 1 = l'invité.
 */
interface TwoPlayerGame {
    /** Applique une action. Renvoie false, sans rien changer, si elle est interdite. */
    fun act(player: Int, action: JSONObject): Boolean

    /**
     * Ce que ce joueur a le droit de voir. Champs communs à tous les jeux, utilisés
     * par l'historique : "match" (identifiant), "me" (0 ou 1), "scores" ([hôte, invité])
     * et "phase", qui vaut "MATCH_OVER" en fin de partie.
     */
    fun viewFor(player: Int): JSONObject

    /** État complet, pour reprendre la partie plus tard. */
    fun save(): JSONObject

    /** Vrai quand la partie est terminée (plus rien à reprendre). */
    val finished: Boolean

    /** Identifie le tour en cours, pour le chrono ; null quand personne n'a à jouer. */
    val turnKey: String?

    /** Temps écoulé : joue un coup raisonnable et légal à la place du joueur dont c'est le tour. */
    fun playForTimeout()
}

/** Adversaire automatique : choisit une action d'après sa seule vue, ou null s'il n'a rien à faire. */
fun interface Bot {
    fun play(view: JSONObject): JSONObject?
}

/** Fiche d'un jeu dans le catalogue. */
class GameDef(
    val id: String,
    val name: String,
    val tagline: String,
    val rules: List<Pair<String, String>>,
    val create: () -> TwoPlayerGame,
    val restore: (JSONObject) -> TwoPlayerGame,
    /** Null si le jeu ne se joue qu'à deux. */
    val bot: Bot? = null,
)
