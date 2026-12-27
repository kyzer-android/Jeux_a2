package com.kyzer.jeuxa2.ramicube

import com.kyzer.jeuxa2.core.TwoPlayerGame
import com.kyzer.jeuxa2.ginrami.ints
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random
import java.util.UUID

enum class RamiPhase { PLAY, HAND_OVER, MATCH_OVER }

/** Une partie de Ramicube, tenue par l'hôte. */
class RamiGame(private var target: Int = 1, private val random: Random = Random()) : TwoPlayerGame {
    private var matchId = UUID.randomUUID().toString()
    private var racks = List(2) { mutableListOf<Int>() }
    private var pool = mutableListOf<Int>()

    /** La table au début du tour. Elle ne change qu'à la validation. */
    private var table: Rows = emptyList()

    /** Ce que le joueur est en train de faire, montré en direct à l'autre ; null s'il n'a rien touché. */
    private var draft: Rows? = null
    private var opened = booleanArrayOf(false, false)
    private var scores = intArrayOf(0, 0)
    private var starter = random.nextInt(2)
    private var turn = 0
    private var phase = RamiPhase.PLAY

    /** Tours passés d'affilée quand la pioche est vide. */
    private var passes = 0

    /** Tuile que le joueur vient de piocher, pour la lui montrer. */
    private var drawn = intArrayOf(-1, -1)
    private var event = JSONObject()
    private var result: JSONObject? = null
    private val ready = mutableSetOf<Int>()
    private var turnNo = 0
    private var handNo = 0

    init {
        deal()
    }

    override val finished get() = phase == RamiPhase.MATCH_OVER
    override val turnKey get() = if (phase == RamiPhase.PLAY) "$matchId/$turnNo" else null
    override val introMs get() = if (event.optString("t") == "deal") RamiRules.DEAL_MS else 0

    override fun playForTimeout() {
        if (phase != RamiPhase.PLAY) return
        // Un coup déjà en ordre est validé ; sinon la table revient comme avant et le joueur pioche.
        if (draft?.let { commit(turn, it) } != true) draw(turn)
        event.put("auto", true)
    }

    // ---------------------------------------------------------------- Actions

    override fun act(player: Int, action: JSONObject): Boolean {
        val type = action.optString("t")
        if (type == "ready") return ready(player)
        if (phase != RamiPhase.PLAY || player != turn) return false
        // Un coup parti juste avant la fin du temps ne doit pas compter pour le tour suivant.
        if (action.has("n") && action.optInt("n") != turnNo) return false
        return when (type) {
            "draft" -> rows(action)?.let { show(player, it) } ?: false
            "commit" -> rows(action)?.let { commit(player, it) } ?: false
            "draw" -> draw(player)
            else -> false
        }
    }

    private fun rows(action: JSONObject): Rows? = runCatching { action.getJSONArray("table").rows() }.getOrNull()

    private fun show(p: Int, rows: Rows): Boolean {
        if (!Referee.honest(table, racks[p], rows)) return false
        draft = Board.fit(rows).first
        return true
    }

    private fun commit(p: Int, rows: Rows): Boolean {
        if (Referee.check(table, racks[p], opened[p], rows) != Verdict.Fine) return false
        val before = table.tiles.toSet()
        val placed = rows.tiles.filter { it !in before }
        racks[p].removeAll(placed)
        table = Board.compact(rows.map { row -> row.map { set -> Sets.read(set)?.tiles ?: set } })
        opened[p] = true
        passes = 0
        drawn[p] = -1
        event = event("play", p, placed.size)
        if (racks[p].isEmpty()) endHand(p) else next()
        return true
    }

    private fun draw(p: Int): Boolean {
        val tile = pool.removeLastOrNull()
        drawn[p] = tile ?: -1
        if (tile != null) {
            racks[p] += tile
            passes = 0
            event = event("draw", p, 1)
            next()
            return true
        }
        event = event("pass", p, 0)
        if (++passes >= 2) endHand(null) else next()
        return true
    }

    private fun next() {
        draft = null
        turn = 1 - turn
        turnNo++
    }

    private fun ready(p: Int): Boolean {
        if (phase == RamiPhase.PLAY || !ready.add(p)) return false
        if (ready.size < 2) return true
        if (phase == RamiPhase.MATCH_OVER) {
            matchId = UUID.randomUUID().toString()
            scores = intArrayOf(0, 0)
            handNo = 0
        }
        starter = 1 - starter
        deal()
        return true
    }

    // ---------------------------------------------------------------- Déroulement

    private fun deal() {
        pool = (0 until TILES).toMutableList().apply { shuffle(random) }
        racks = List(2) { MutableList(RamiRules.RACK) { pool.removeAt(pool.lastIndex) } }
        table = emptyList()
        draft = null
        opened = booleanArrayOf(false, false)
        drawn = intArrayOf(-1, -1)
        turn = starter
        turnNo++
        handNo++
        passes = 0
        phase = RamiPhase.PLAY
        result = null
        ready.clear()
        event = event("deal", starter, 0)
    }

    /** [out] : celui qui a vidé son chevalet, ou null si plus personne ne peut jouer. */
    private fun endHand(out: Int?) {
        val left = racks.map { rack -> rack.sumOf { it.penalty } }
        val winner = out ?: if (left[0] == left[1]) -1 else if (left[0] < left[1]) 0 else 1
        val points = if (winner < 0) 0 else left[1 - winner] - left[winner]
        if (winner >= 0) scores[winner] += points
        draft = null
        result = JSONObject().put("type", if (out != null) "out" else "blocked").put("winner", winner).put("points", points)
            .put("racks", JSONArray(racks.map { JSONArray(it) }))
        val over = if (target <= RamiRules.MAX_ROUNDS) handNo >= target && scores[0] != scores[1] else scores.any { it >= target }
        phase = if (over) RamiPhase.MATCH_OVER else RamiPhase.HAND_OVER
    }

    // ---------------------------------------------------------------- Vues et sauvegarde

    override fun viewFor(player: Int): JSONObject {
        val placed = draft?.tiles?.size?.minus(table.tiles.size) ?: 0
        return JSONObject()
            .put("match", matchId).put("me", player).put("target", target)
            .put("rack", JSONArray(racks[player]))
            .put("oppCount", racks[1 - player].size - if (turn != player) placed else 0)
            .put("pool", pool.size)
            .put("table", table.json())
            .apply { draft?.let { put("draft", it.json()) } }
            .put("opened", JSONArray(opened.toList()))
            .put("scores", JSONArray(scores.toList()))
            .put("turn", turn).put("turnNo", turnNo).put("handNo", handNo).put("starter", starter)
            .put("phase", phase.name)
            .put("drawn", drawn[player])
            .put("event", event)
            .put("ready", JSONArray(ready.toList()))
            .apply { result?.let { put("result", it) } }
    }

    override fun save(): JSONObject = JSONObject()
        .put("match", matchId).put("target", target)
        .put("racks", JSONArray(racks.map { JSONArray(it) }))
        .put("pool", JSONArray(pool))
        .put("table", table.json())
        .apply { draft?.let { put("draft", it.json()) } }
        .put("opened", JSONArray(opened.toList()))
        .put("scores", JSONArray(scores.toList()))
        .put("turn", turn).put("turnNo", turnNo).put("handNo", handNo).put("starter", starter)
        .put("phase", phase.name).put("passes", passes)
        .put("drawn", JSONArray(drawn.toList()))
        .put("event", event)
        .put("ready", JSONArray(ready.toList()))
        .apply { result?.let { put("result", it) } }

    companion object {
        fun restore(j: JSONObject) = RamiGame().apply {
            matchId = j.getString("match")
            target = j.getInt("target")
            racks = j.getJSONArray("racks").let { a -> List(2) { a.getJSONArray(it).ints().toMutableList() } }
            pool = j.getJSONArray("pool").ints().toMutableList()
            table = j.getJSONArray("table").rows()
            draft = j.optJSONArray("draft")?.rows()
            opened = j.getJSONArray("opened").let { a -> BooleanArray(2) { a.getBoolean(it) } }
            scores = j.getJSONArray("scores").ints().toIntArray()
            turn = j.getInt("turn")
            turnNo = j.getInt("turnNo")
            handNo = j.getInt("handNo")
            starter = j.getInt("starter")
            phase = RamiPhase.valueOf(j.getString("phase"))
            passes = j.getInt("passes")
            drawn = j.getJSONArray("drawn").ints().toIntArray()
            event = j.getJSONObject("event")
            result = j.optJSONObject("result")
            ready.clear()
            ready += j.getJSONArray("ready").ints()
        }

        private fun event(type: String, who: Int, count: Int) = JSONObject().put("t", type).put("who", who).put("n", count)
    }
}

fun Rows.json() = JSONArray(map { row -> JSONArray(row.map { JSONArray(it) }) })
fun JSONArray.rows(): Rows = List(length()) { r -> getJSONArray(r).let { row -> List(row.length()) { row.getJSONArray(it).ints() } } }
