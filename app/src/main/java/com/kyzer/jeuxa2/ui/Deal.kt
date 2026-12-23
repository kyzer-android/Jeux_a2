package com.kyzer.jeuxa2.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import com.kyzer.jeuxa2.core.Effects
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.ginrami.GinRules
import com.kyzer.jeuxa2.ginrami.GinView
import kotlinx.coroutines.delay

/**
 * Distribution d'une manche : une carte pour l'un, une carte pour l'autre, puis la première carte
 * de la défausse se retourne. Sa durée doit rester sous [GinRules.DEAL_MS], que le chrono attend.
 */
class Deal(val animated: Boolean, private val opponentFirst: Boolean) {
    /** Cartes déjà parties du talon, sur 20. */
    var count by mutableIntStateOf(if (animated) 0 else TOTAL)
    var turned by mutableStateOf(!animated)
    var done by mutableStateOf(!animated)
    var fast by mutableStateOf(false)

    /** Cartes encore sur le talon et qui n'y resteront pas. */
    val pending get() = TOTAL - count + if (turned) 0 else 1

    /** La [i]-ème carte de l'adversaire est-elle partie du talon ? */
    fun reached(i: Int) = done || 2 * i + (if (opponentFirst) 0 else 1) < count

    /** Idem pour ma main. */
    fun reached(v: GinView, i: Int, mine: Boolean) = done || (mine && v.hand.isNotEmpty() && 2 * i + (if (opponentFirst) 1 else 0) < count)

    companion object {
        const val TOTAL = 2 * GinRules.HAND_SIZE
    }
}

@Composable
fun rememberDeal(v: GinView, fx: Effects): Deal {
    val deal = remember(v.match, v.handNo) { Deal(animated = v.eventType == "deal", opponentFirst = v.dealer == v.me) }
    val landscape by rememberUpdatedState(LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE)
    LaunchedEffect(deal) {
        if (deal.done) return@LaunchedEffect
        suspend fun step(ms: Long) = delay(if (deal.fast) ms / 6 else ms)
        // On attend la fin de la rotation : sinon les premières cartes partent sans qu'on les voie.
        while (!landscape) delay(30)
        step(600)
        while (deal.count < Deal.TOTAL) {
            deal.count++
            fx.play(Sfx.CARD)
            step(150)
        }
        step(420)
        deal.turned = true
        fx.play(Sfx.CARD)
        step(520)
        deal.done = true
    }
    return deal
}
