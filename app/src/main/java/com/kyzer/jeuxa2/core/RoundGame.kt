package com.kyzer.jeuxa2.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.Random
import java.util.UUID

/** Où en est la manche. Les noms servent aussi dans les vues : ne pas les changer. */
enum class Stage { PLAY, HAND_OVER, MATCH_OVER }

/**
 * Base commune des jeux en manches : à qui le tour, scores, fin de manche, revanche et sauvegarde.
 * Chaque jeu n'écrit que ses règles.
 */
abstract class RoundGame(protected var target: Int, protected val random: Random) : TwoPlayerGame {
    protected var matchId = UUID.randomUUID().toString()
    protected var scores = intArrayOf(0, 0)

    /** Celui qui commence la manche. */
    protected var starter = random.nextInt(2)

    /** Celui qui doit agir. */
    protected var turn = 0
    protected var turnNo = 0
    protected var handNo = 0
    protected var stage = Stage.PLAY
    protected var event = JSONObject()
    protected var result: JSONObject? = null
    private val ready = mutableSetOf<Int>()

    /** Compte les événements : l'écran sait ainsi qu'il s'est passé quelque chose. */
    private var moveNo = 0

    /** Prépare une manche. [turn] vaut déjà [starter]. */
    protected abstract fun deal()

    /** Applique un coup de [p]. Renvoie false, sans rien changer, s'il est interdit. */
    protected abstract fun play(p: Int, type: String, a: JSONObject): Boolean

    /** Ajoute au JSON l'état du jeu : vu par [player], ou complet pour la sauvegarde si null. */
    protected abstract fun write(j: JSONObject, player: Int?)
    protected abstract fun read(j: JSONObject)

    /** La partie est-elle gagnée ? */
    protected open fun won() = scores.any { it >= target }

    /** Peut agir maintenant. Un jeu où les deux jouent en même temps élargit cette règle. */
    protected open fun mayAct(p: Int) = p == turn

    /** À appeler à la fin du constructeur de chaque jeu. */
    protected fun begin() {
        turn = starter
        turnNo++
        handNo++
        stage = Stage.PLAY
        result = null
        ready.clear()
        happened("deal", starter)
        deal()
    }

    protected fun happened(type: String, who: Int, fill: JSONObject.() -> Unit = {}) {
        moveNo++
        event = JSONObject().put("t", type).put("who", who).apply(fill)
    }

    protected fun next(to: Int = 1 - turn) {
        turn = to
        turnNo++
    }

    /** Fin de manche. [winner] vaut -1 si personne ne gagne. */
    protected fun endRound(winner: Int, points: Int, type: String, fill: JSONObject.() -> Unit = {}) {
        if (winner >= 0) scores[winner] += points
        result = JSONObject().put("type", type).put("winner", winner).put("points", points).apply(fill)
        stage = if (won()) Stage.MATCH_OVER else Stage.HAND_OVER
    }

    /** Celui qui commence la manche suivante. */
    protected open fun nextStarter() = 1 - starter

    /** Remise à zéro avant une revanche. */
    protected open fun newMatch() {
        matchId = UUID.randomUUID().toString()
        scores = intArrayOf(0, 0)
        handNo = 0
    }

    /** Durée de la distribution à l'écran. */
    protected open val dealMs = 0L
    override val introMs: Long get() = if (event.optString("t") == "deal") dealMs else 0

    final override val finished get() = stage == Stage.MATCH_OVER
    override val turnKey: String? get() = if (stage == Stage.PLAY) "$matchId/$turnNo" else null

    final override fun act(player: Int, action: JSONObject): Boolean {
        val type = action.optString("t")
        if (type == "ready") {
            if (stage == Stage.PLAY || !ready.add(player)) return false
            if (ready.size < 2) return true
            starter = nextStarter()
            if (stage == Stage.MATCH_OVER) newMatch()
            begin()
            return true
        }
        if (stage != Stage.PLAY || !mayAct(player)) return false
        // Un coup parti juste avant la fin du temps ne doit pas compter pour le tour suivant.
        if (action.has("n") && action.optInt("n") != turnNo) return false
        return play(player, type, action)
    }

    final override fun viewFor(player: Int): JSONObject = common().put("me", player).also { write(it, player) }
    final override fun save(): JSONObject = common().also { write(it, null) }

    private fun common() = JSONObject()
        .put("match", matchId).put("target", target).put("scores", JSONArray(scores.toList()))
        .put("starter", starter).put("turn", turn).put("turnNo", turnNo).put("handNo", handNo).put("moveNo", moveNo)
        .put("phase", stage.name).put("event", event).put("ready", JSONArray(ready.toList()))
        .apply { result?.let { put("result", it) } }

    protected fun load(j: JSONObject) {
        matchId = j.getString("match")
        target = j.getInt("target")
        scores = j.getJSONArray("scores").list().toIntArray()
        starter = j.getInt("starter")
        turn = j.getInt("turn")
        turnNo = j.getInt("turnNo")
        handNo = j.getInt("handNo")
        moveNo = j.getInt("moveNo")
        stage = Stage.valueOf(j.getString("phase"))
        event = j.getJSONObject("event")
        result = j.optJSONObject("result")
        ready.clear()
        ready += j.getJSONArray("ready").list()
        read(j)
    }
}

/** Ce que toutes les vues de [RoundGame] ont en commun. */
class Common(j: JSONObject) {
    val match: String = j.getString("match")
    val me = j.getInt("me")
    val target = j.getInt("target")
    val scores = j.getJSONArray("scores").list()
    val starter = j.getInt("starter")
    val turn = j.getInt("turn")
    val turnNo = j.getInt("turnNo")
    val handNo = j.getInt("handNo")
    val moveNo = j.getInt("moveNo")
    val stage = Stage.valueOf(j.getString("phase"))
    val ready = j.getJSONArray("ready").list()
    val event: JSONObject = j.getJSONObject("event")
    val result: JSONObject? = j.optJSONObject("result")

    val opp get() = 1 - me
    val playing get() = stage == Stage.PLAY
    val myTurn get() = playing && turn == me
    val eventType: String = event.getString("t")
    val eventMine = event.getInt("who") == me
    val dealing get() = eventType == "deal"
}

// ---------------------------------------------------------------- JSON

fun JSONArray.list(): List<Int> = List(length()) { getInt(it) }
fun JSONArray.lists(): List<List<Int>> = List(length()) { getJSONArray(it).list() }
fun JSONObject.list(key: String): List<Int> = getJSONArray(key).list()
fun JSONObject.lists(key: String): List<List<Int>> = getJSONArray(key).lists()
fun List<Int>.json() = JSONArray(this)
@JvmName("jsonLists")
fun List<List<Int>>.json() = JSONArray(map { JSONArray(it) })

/** Une action à envoyer au jeu. */
fun action(type: String, fill: JSONObject.() -> Unit = {}): JSONObject = JSONObject().put("t", type).apply(fill)
