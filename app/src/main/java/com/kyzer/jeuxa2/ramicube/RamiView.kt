package com.kyzer.jeuxa2.ramicube

import com.kyzer.jeuxa2.ginrami.ints
import org.json.JSONObject

/** Fin de manche. [winner] vaut -1 en cas d'égalité, [out] si le gagnant a vidé son chevalet. */
data class RamiResult(val out: Boolean, val winner: Int, val points: Int, val racks: List<List<Int>>)

/** Vue de la partie pour un joueur, telle que reçue de l'hôte. */
data class RamiView(
    val match: String,
    val me: Int,
    val target: Int,
    /** Mon chevalet au début du tour. */
    val rack: List<Int>,
    val oppCount: Int,
    val pool: Int,
    /** La table au début du tour. */
    val table: Rows,
    /** Le coup en cours de celui qui joue. */
    val draft: Rows?,
    val opened: List<Boolean>,
    val scores: List<Int>,
    val turn: Int,
    val turnNo: Int,
    val handNo: Int,
    val phase: RamiPhase,
    val drawn: Int?,
    val eventType: String,
    val eventWho: Int,
    val eventCount: Int,
    val eventAuto: Boolean,
    val ready: List<Int>,
    val result: RamiResult?,
) {
    val myTurn get() = turn == me && phase == RamiPhase.PLAY
    val iOpened get() = opened[me]

    /** Score avant les points de la manche qui vient de finir : ils ne comptent qu'une fois comptés à l'écran. */
    fun scoreBefore(player: Int) = scores[player] - if (result?.winner == player) result.points else 0

    companion object {
        fun from(j: JSONObject): RamiView {
            val event = j.getJSONObject("event")
            return RamiView(
                match = j.getString("match"),
                me = j.getInt("me"),
                target = j.getInt("target"),
                rack = j.getJSONArray("rack").ints(),
                oppCount = j.getInt("oppCount"),
                pool = j.getInt("pool"),
                table = j.getJSONArray("table").rows(),
                draft = j.optJSONArray("draft")?.rows(),
                opened = j.getJSONArray("opened").let { a -> List(2) { a.getBoolean(it) } },
                scores = j.getJSONArray("scores").ints(),
                turn = j.getInt("turn"),
                turnNo = j.getInt("turnNo"),
                handNo = j.getInt("handNo"),
                phase = RamiPhase.valueOf(j.getString("phase")),
                drawn = j.optInt("drawn", -1).takeIf { it >= 0 },
                eventType = event.getString("t"),
                eventWho = event.getInt("who"),
                eventCount = event.optInt("n"),
                eventAuto = event.optBoolean("auto"),
                ready = j.getJSONArray("ready").ints(),
                result = j.optJSONObject("result")?.let { r ->
                    RamiResult(
                        r.getString("type") == "out", r.getInt("winner"), r.getInt("points"),
                        r.getJSONArray("racks").let { a -> List(2) { a.getJSONArray(it).ints() } },
                    )
                },
            )
        }
    }
}
