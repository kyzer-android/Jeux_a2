package com.kyzer.jeuxa2.scene

import com.kyzer.jeuxa2.awale.AwaleTable
import com.kyzer.jeuxa2.backgammon.BackgammonTable
import com.kyzer.jeuxa2.cribbage.CribbageTable
import com.kyzer.jeuxa2.jaipur.JaipurTable
import com.kyzer.jeuxa2.othello.OthelloTable
import com.kyzer.jeuxa2.phase10.Phase10Table
import com.kyzer.jeuxa2.skipbo.SkipBoTable

/** L'écran de chaque jeu décrit par une [Layout]. Le gin rami et le Ramicube ont le leur. */
object Tables {
    private val all: List<Layout> = listOf(AwaleTable, OthelloTable, BackgammonTable, JaipurTable, SkipBoTable, Phase10Table, CribbageTable)
    fun find(id: String) = all.firstOrNull { it.def.id == id }
}
