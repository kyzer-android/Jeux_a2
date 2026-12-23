package com.kyzer.jeuxa2.ginrami

import com.kyzer.jeuxa2.core.Bot
import org.json.JSONObject

/**
 * Adversaire simple : garde la main qui a le moins de points morts et frappe dès que possible.
 * Il joue à partir de sa vue, donc sans connaître ni la main du joueur ni le talon.
 */
object GinBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val v = GinView.from(view)
        return when {
            v.phase == Phase.HAND_OVER || v.phase == Phase.MATCH_OVER ->
                if (v.me in v.ready) null else action("ready")
            !v.myTurn -> null
            v.phase == Phase.DISCARD -> discard(v)
            v.top != null && v.canTake && helps(v.hand, v.top) -> action("take")
            v.canPass -> action("pass")
            else -> action("stock")
        }
    }

    /** Prendre la défausse n'a d'intérêt que si elle entre dans une combinaison et allège la main. */
    private fun helps(hand: List<Int>, top: Int): Boolean {
        val best = hand.map { Melds.best(hand + top - it) }.minBy { it.deadwood }
        return top !in best.rest && best.deadwood < Melds.best(hand).deadwood
    }

    private fun discard(v: GinView): JSONObject {
        val (card, deadwood) = v.hand.filter { it != v.taken }
            .map { it to Melds.best(v.hand - it).deadwood }
            .minWith(compareBy({ it.second }, { -it.first.points }))
        return action(if (deadwood <= GinRules.KNOCK_MAX) "knock" else "discard", card)
    }

    private fun action(type: String, card: Int = -1) = JSONObject().put("t", type).put("c", card)
}
