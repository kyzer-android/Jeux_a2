package com.kyzer.jeuxa2.ramicube

import com.kyzer.jeuxa2.core.GameDef

/** Réglages du jeu, réunis ici pour être faciles à changer. */
object RamiRules {
    const val RACK = 14
    const val OPENING = 30
    const val JOKER_PENALTY = 30

    /** Jusqu'à ce nombre, la partie se joue en manches ; au-delà, en points. */
    const val MAX_ROUNDS = 3
    val TARGETS = listOf(1, 2, 3, 100, 200, 300)

    /** Durée de la distribution à l'écran (voir ui/RamiTable.kt). */
    const val DEAL_MS = 2_600L
}

val RamicubeDef = GameDef(
    id = "ramicube",
    name = "Ramicube",
    tagline = "Des tuiles, des suites, et une table à réarranger",
    rules = listOf(
        "Le but" to "Être le premier à vider son chevalet en formant des combinaisons.",
        "Combinaisons" to "Une suite : 3 numéros ou plus qui se suivent, dans la même couleur (le 1 ne suit pas le 13). " +
            "Un groupe : 3 ou 4 fois le même numéro, dans des couleurs différentes.",
        "Première pose" to "Au moins ${RamiRules.OPENING} points, avec tes propres tuiles seulement. Chaque tuile vaut son numéro.",
        "Ton tour" to "Pose au moins une tuile, ou pioche. Après ta première pose, tu peux réarranger toute la table : " +
            "à la fin du tour, chaque combinaison doit être valable et aucune tuile ne doit avoir quitté la table.",
        "Joker" to "Il remplace n'importe quelle tuile. Pour le reprendre, mets une tuile valable à sa place et rejoue-le dans le même tour.",
        "Temps écoulé" to "Si la table est en ordre, ton coup est validé. Sinon elle revient comme avant et tu pioches une tuile.",
        "Fin" to "Le gagnant de la manche marque le total des tuiles restées chez l'autre, un joker coûtant ${RamiRules.JOKER_PENALTY}. " +
            "Si la pioche est vide et que personne ne peut jouer, le chevalet le plus léger gagne, et marque la différence. " +
            "La partie se joue en 1 à 3 manches (le plus de points l'emporte), ou jusqu'à 100, 200 ou 300 points.",
    ),
    targets = RamiRules.TARGETS,
    defaultTarget = 1,
    create = { RamiGame(it) },
    restore = { RamiGame.restore(it) },
    bot = RamiBot,
    turnChoices = listOf(60, 120, 0),
    targetName = { if (it <= RamiRules.MAX_ROUNDS) (if (it == 1) "1 manche" else "$it manches") else "$it points" },
)
