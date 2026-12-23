package com.kyzer.jeuxa2.ginrami

import org.json.JSONArray
import org.json.JSONObject

/** Résultat d'une main, identique pour les deux joueurs. */
data class GinResult(
    val type: String,
    val winner: Int,
    val points: Int,
    val knocker: Int,
    val knockerMelds: List<List<Int>>,
    val knockerRest: List<Int>,
    val knockerDead: Int,
    val defenderMelds: List<List<Int>>,
    val defenderRest: List<Int>,
    val defenderDead: Int,
    val laidOff: List<Int>,
)

/** Vue de la partie pour un joueur, telle que reçue de l'hôte. */
data class GinView(
    val match: String,
    val me: Int,
    val target: Int,
    val hand: List<Int>,
    val oppCount: Int,
    val top: Int?,
    /** Carte juste sous le dessus de la défausse. */
    val under: Int?,
    val handNo: Int,
    val stock: Int,
    val turn: Int,
    val dealer: Int,
    val phase: Phase,
    val scores: List<Int>,
    val mustStock: Boolean,
    val taken: Int?,
    val drawn: Int?,
    val eventType: String,
    val eventWho: Int,
    val eventCard: Int?,
    /** Coup joué par le chrono, pas par le joueur. */
    val eventAuto: Boolean,
    val ready: List<Int>,
    val result: GinResult?,
) {
    val myTurn get() = turn == me
    val canTake get() = myTurn && !mustStock && top != null && (phase == Phase.OFFER || phase == Phase.DRAW)
    val canDraw get() = myTurn && phase == Phase.DRAW
    val canPass get() = myTurn && phase == Phase.OFFER
    val canDiscard get() = myTurn && phase == Phase.DISCARD

    /** Score de [player] avant les points de la manche qui vient de finir : ils ne comptent qu'une fois comptés à l'écran. */
    fun scoreBefore(player: Int) = scores[player] - if (result?.winner == player) result.points else 0

    companion object {
        fun from(j: JSONObject) = GinView(
            match = j.getString("match"),
            me = j.getInt("me"),
            target = j.optInt("target", GinRules.TARGET),
            hand = j.getJSONArray("hand").ints(),
            oppCount = j.getInt("oppCount"),
            top = j.card("top"),
            under = j.card("under"),
            handNo = j.getInt("handNo"),
            stock = j.getInt("stock"),
            turn = j.getInt("turn"),
            dealer = j.getInt("dealer"),
            phase = Phase.valueOf(j.getString("phase")),
            scores = j.getJSONArray("scores").ints(),
            mustStock = j.getBoolean("mustStock"),
            taken = j.card("taken"),
            drawn = j.card("drawn"),
            eventType = j.getJSONObject("event").getString("t"),
            eventWho = j.getJSONObject("event").getInt("who"),
            eventCard = j.getJSONObject("event").card("c"),
            eventAuto = j.getJSONObject("event").optBoolean("auto"),
            ready = j.getJSONArray("ready").ints(),
            result = j.optJSONObject("result")?.let(::result),
        )

        private fun result(j: JSONObject) = GinResult(
            type = j.getString("type"),
            winner = j.getInt("winner"),
            points = j.getInt("points"),
            knocker = j.optInt("knocker", -1),
            knockerMelds = j.melds("kMelds"),
            knockerRest = j.cards("kRest"),
            knockerDead = j.optInt("kDead"),
            defenderMelds = j.melds("dMelds"),
            defenderRest = j.cards("dRest"),
            defenderDead = j.optInt("dDead"),
            laidOff = j.cards("laid"),
        )

        private fun JSONObject.card(key: String) = optInt(key, -1).takeIf { it >= 0 }
        private fun JSONObject.cards(key: String) = optJSONArray(key)?.ints().orEmpty()
        private fun JSONObject.melds(key: String) =
            (optJSONArray(key) ?: JSONArray()).let { a -> List(a.length()) { a.getJSONArray(it).ints() } }
    }
}

/** Où va une carte ajoutée : dans quelle combinaison, et si elle se range devant (4 sur 5-6-7) ou derrière. */
data class LayOff(val meld: Int, val front: Boolean)

/** Pour chaque carte ajoutée par le défenseur, dans l'ordre, sa place chez celui qui a frappé. */
fun GinResult.layOffs(): List<LayOff> {
    val grown = knockerMelds.map { it.toMutableList() }
    return laidOff.map { card ->
        val target = grown.indexOfFirst { m ->
            val run = m[0].rank != m[1].rank
            if (run) card.suit == m[0].suit && (card == m.min() - 1 || card == m.max() + 1) else card.rank == m[0].rank
        }
        val meld = target.coerceAtLeast(0)
        val run = grown[meld][0].rank != grown[meld][1].rank
        val front = run && card < grown[meld].min()
        if (front) grown[meld].add(0, card) else grown[meld] += card
        LayOff(meld, front)
    }
}
