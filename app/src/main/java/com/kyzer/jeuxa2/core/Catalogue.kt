package com.kyzer.jeuxa2.core

import com.kyzer.jeuxa2.awale.AwaleDef
import com.kyzer.jeuxa2.backgammon.BackgammonDef
import com.kyzer.jeuxa2.cribbage.CribbageDef
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.jaipur.JaipurDef
import com.kyzer.jeuxa2.othello.OthelloDef
import com.kyzer.jeuxa2.phase10.Phase10Def
import com.kyzer.jeuxa2.ramicube.RamicubeDef
import com.kyzer.jeuxa2.skipbo.SkipBoDef

/**
 * Liste des jeux de l'app. Pour en ajouter un :
 *  1. écrire sa classe [TwoPlayerGame] (ou [RoundGame], plus simple) et sa fiche [GameDef] ;
 *  2. l'ajouter ici ;
 *  3. décrire sa table dans une [com.kyzer.jeuxa2.scene.Layout] et l'ajouter à scene/Tables.kt.
 * Le salon, le réseau, la reprise et l'historique marchent sans rien changer.
 */
object Catalogue {
    val games: List<GameDef> = listOf(
        GinRamiDef, RamicubeDef, AwaleDef, OthelloDef, BackgammonDef, JaipurDef, SkipBoDef, Phase10Def, CribbageDef,
    )
    fun find(id: String): GameDef? = games.firstOrNull { it.id == id }
}
