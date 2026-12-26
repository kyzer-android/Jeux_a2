package com.kyzer.jeuxa2.ginrami

import com.kyzer.jeuxa2.core.GameDef

/** Barème et réglages du jeu, réunis ici pour être faciles à changer. */
object GinRules {
    const val HAND_SIZE = 10
    const val KNOCK_MAX = 10
    const val GIN_BONUS = 25
    const val UNDERCUT_BONUS = 25
    val TARGETS = listOf(50, 100, 150, 200)
    const val TARGET = 100

    /** Durée de la distribution à l'écran (voir ui/Deal.kt). */
    const val DEAL_MS = 5_500L

    /** La main est nulle quand il ne reste que 2 cartes au talon. */
    const val STOCK_MIN = 2
}

val GinRamiDef = GameDef(
    id = "gin-rami",
    name = "Gin rami",
    tagline = "10 cartes, des combinaisons, et le bon moment pour frapper",
    rules = listOf(
        "Le but" to "Former des brelans, des carrés ou des suites de même couleur (3 cartes ou plus). " +
            "Les cartes isolées sont tes points morts : as 1, figures 10, les autres leur valeur.",
        "Ton tour" to "Pioche au talon ou prends la défausse, puis rejette une carte. " +
            "Tu ne peux pas rejeter celle que tu viens de prendre à la défausse.",
        "Frapper" to "Avec ${GinRules.KNOCK_MAX} points morts ou moins après ton rejet, tu peux frapper. " +
            "L'autre ajoute alors ses cartes isolées à tes combinaisons, et tu marques la différence.",
        "Gin" to "Zéro point mort : tu marques les points morts de l'autre plus ${GinRules.GIN_BONUS}, " +
            "et il ne peut rien ajouter. Le gin s'annonce tout seul dès que tu rejettes ta dernière carte morte.",
        "Contre" to "Si l'autre a autant ou moins de points morts que toi quand tu frappes, " +
            "c'est lui qui marque la différence plus ${GinRules.UNDERCUT_BONUS}.",
        "Fin" to "Le premier au nombre de points choisi (${GinRules.TARGETS.joinToString(", ")}) gagne. " +
            "S'il ne reste que ${GinRules.STOCK_MIN} cartes au talon, la main est nulle.",
    ),
    targets = GinRules.TARGETS,
    defaultTarget = GinRules.TARGET,
    create = { GinGame(it) },
    restore = { GinGame.restore(it) },
    bot = GinBot,
)
