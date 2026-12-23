package com.kyzer.jeuxa2.core

import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.ramicube.RamicubeDef

/**
 * Liste des jeux de l'app. Pour en ajouter un :
 *  1. écrire sa classe [TwoPlayerGame] et sa fiche [GameDef] ;
 *  2. l'ajouter ici ;
 *  3. brancher son écran dans ui/SessionScreen.kt.
 * Le salon, le réseau, la reprise et l'historique marchent sans rien changer.
 */
object Catalogue {
    val games: List<GameDef> = listOf(GinRamiDef, RamicubeDef)
    fun find(id: String): GameDef? = games.firstOrNull { it.id == id }
}
