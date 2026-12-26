package com.kyzer.jeuxa2.ginrami

import com.kyzer.jeuxa2.core.TwoPlayerGame
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Random
import java.util.UUID

/** Étapes d'une main. */
enum class Phase {
    /** Début de main : chacun peut prendre la carte retournée ou passer. */
    OFFER,
    DRAW,
    DISCARD,
    HAND_OVER,
    MATCH_OVER,
}

/** Gin rami classique à deux joueurs. Voir [GinRules] pour le barème. */
class GinGame(private var target: Int = GinRules.TARGET, private val random: Random = SecureRandom()) : TwoPlayerGame {

    private var matchId = UUID.randomUUID().toString()
    private var hands = List(2) { mutableListOf<Int>() }
    private var stock = mutableListOf<Int>()
    private var discard = mutableListOf<Int>()
    private var scores = intArrayOf(0, 0)
    private var dealer = random.nextInt(2)
    private var turn = 0
    private var phase = Phase.OFFER
    private var passes = 0

    /** Après deux refus de la carte retournée, le premier joueur doit piocher au talon. */
    private var mustDrawStock = false

    /** Carte prise à la défausse ce tour-ci : on ne peut pas la rejeter aussitôt. */
    private var taken: Int? = null

    /** Dernière carte entrée dans la main du joueur dont c'est le tour. */
    private var drawn: Int? = null
    private var event = JSONObject()
    private var result: JSONObject? = null
    private val ready = mutableSetOf<Int>()

    /** Compte les tours depuis le début ; sert au chrono et aux animations de distribution. */
    private var turnNo = 0
    private var handNo = 0

    init {
        deal()
    }

    override val finished get() = phase == Phase.MATCH_OVER

    override val turnKey get() = if (phase == Phase.HAND_OVER || phase == Phase.MATCH_OVER) null else "$matchId/$turnNo"

    override val introMs get() = if (event.optString("t") == "deal") GinRules.DEAL_MS else 0

    override fun playForTimeout() {
        val p = turn
        when (phase) {
            Phase.OFFER -> pass(p)
            Phase.DRAW, Phase.DISCARD -> {
                if (phase == Phase.DRAW) drawStock(p)
                // Jamais de frappe automatique à quelques points : c'est au joueur de la décider. Un gin, lui, compte toujours.
                val card = hands[p].filter { it != taken }
                    .minWith(compareBy({ Melds.best(hands[p] - it).deadwood }, { -it.points }))
                discard(p, card, knock = false)
            }
            else -> return
        }
        event.put("auto", true)
    }

    // ---------------------------------------------------------------- Actions

    override fun act(player: Int, action: JSONObject): Boolean {
        val type = action.optString("t")
        val card = action.optInt("c", -1)
        if (type == "ready") return ready(player)
        if (player != turn) return false
        return when (type) {
            "take" -> take(player)
            "pass" -> pass(player)
            "stock" -> drawStock(player)
            "discard" -> discard(player, card, knock = false)
            "knock" -> discard(player, card, knock = true)
            else -> false
        }
    }

    private fun take(p: Int): Boolean {
        if (phase != Phase.OFFER && phase != Phase.DRAW) return false
        if (mustDrawStock || discard.isEmpty()) return false
        val c = discard.removeAt(discard.lastIndex)
        hands[p] += c
        taken = c
        drawn = c
        phase = Phase.DISCARD
        event = event("take", p, c)
        return true
    }

    private fun pass(p: Int): Boolean {
        if (phase != Phase.OFFER) return false
        passes++
        turn = 1 - p
        turnNo++
        if (passes == 2) {
            phase = Phase.DRAW
            mustDrawStock = true
        }
        event = event("pass", p)
        return true
    }

    private fun drawStock(p: Int): Boolean {
        if (phase != Phase.DRAW) return false
        val c = stock.removeAt(stock.lastIndex)
        hands[p] += c
        drawn = c
        taken = null
        mustDrawStock = false
        phase = Phase.DISCARD
        event = event("stock", p)
        return true
    }

    private fun discard(p: Int, card: Int, knock: Boolean): Boolean {
        if (phase != Phase.DISCARD || card !in hands[p] || card == taken) return false
        val kept = hands[p] - card
        val dead = Melds.best(kept).deadwood
        if (knock && dead > GinRules.KNOCK_MAX) return false

        hands[p].remove(card)
        discard += card
        taken = null
        drawn = null
        // Plus aucune carte morte : c'est gin, même par un simple rejet. Continuer n'aurait aucun intérêt.
        if (knock || dead == 0) {
            event = event("knock", p, card)
            score(p)
            return true
        }
        event = event("discard", p, card)
        if (stock.size <= GinRules.STOCK_MIN) {
            endHand(JSONObject().put("type", "void").put("winner", -1).put("points", 0))
        } else {
            turn = 1 - p
            turnNo++
            phase = Phase.DRAW
        }
        return true
    }

    private fun ready(p: Int): Boolean {
        if (phase != Phase.HAND_OVER && phase != Phase.MATCH_OVER) return false
        if (!ready.add(p)) return false
        if (ready.size < 2) return true
        if (phase == Phase.MATCH_OVER) {
            matchId = UUID.randomUUID().toString()
            scores = intArrayOf(0, 0)
        }
        // Après une main nulle, le même joueur redonne.
        if (result?.optString("type") != "void") dealer = 1 - dealer
        deal()
        return true
    }

    // ---------------------------------------------------------------- Déroulement

    private fun deal() {
        val deck = (0 until 52).toMutableList()
        deck.shuffle(random)
        fun draw() = deck.removeAt(deck.lastIndex)
        hands = List(2) { MutableList(GinRules.HAND_SIZE) { draw() } }
        discard = mutableListOf(draw())
        stock = deck
        turn = 1 - dealer
        turnNo++
        handNo++
        phase = Phase.OFFER
        passes = 0
        mustDrawStock = false
        taken = null
        drawn = null
        result = null
        ready.clear()
        event = event("deal", dealer)
    }

    private fun score(knocker: Int) {
        val k = Melds.best(hands[knocker])
        val gin = k.deadwood == 0
        // Contre un gin, l'adversaire n'a pas le droit d'ajouter de cartes.
        val d = Melds.bestDefense(hands[1 - knocker], if (gin) emptyList() else k.melds)
        val diff = d.deadwood - k.deadwood
        val (type, winner, points) = when {
            gin -> Triple("gin", knocker, d.deadwood + GinRules.GIN_BONUS)
            diff > 0 -> Triple("knock", knocker, diff)
            else -> Triple("undercut", 1 - knocker, -diff + GinRules.UNDERCUT_BONUS)
        }
        scores[winner] += points
        endHand(
            JSONObject()
                .put("type", type).put("winner", winner).put("points", points).put("knocker", knocker)
                .put("kMelds", melds(k.melds)).put("kRest", JSONArray(k.rest)).put("kDead", k.deadwood)
                .put("dMelds", melds(d.melds)).put("dRest", JSONArray(d.rest)).put("dDead", d.deadwood)
                .put("laid", JSONArray(d.laidOff))
        )
    }

    private fun endHand(r: JSONObject) {
        result = r
        phase = if (scores.any { it >= target }) Phase.MATCH_OVER else Phase.HAND_OVER
    }

    // ---------------------------------------------------------------- Vues et sauvegarde

    override fun viewFor(player: Int): JSONObject {
        val mine = player == turn
        return JSONObject()
            .put("match", matchId)
            .put("me", player)
            .put("target", target)
            .put("hand", JSONArray(hands[player]))
            .put("oppCount", hands[1 - player].size)
            .put("top", discard.lastOrNull() ?: -1)
            .put("under", discard.getOrNull(discard.size - 2) ?: -1)
            .put("handNo", handNo)
            .put("stock", stock.size)
            .put("turn", turn)
            .put("dealer", dealer)
            .put("phase", phase.name)
            .put("scores", JSONArray(scores.toList()))
            .put("mustStock", mustDrawStock)
            .put("taken", if (mine) taken ?: -1 else -1)
            .put("drawn", if (mine) drawn ?: -1 else -1)
            .put("event", event)
            .put("ready", JSONArray(ready.toList()))
            .apply { result?.let { put("result", it) } }
    }

    override fun save(): JSONObject = JSONObject()
        .put("match", matchId)
        .put("target", target)
        .put("hands", JSONArray(hands.map { JSONArray(it) }))
        .put("stock", JSONArray(stock))
        .put("discard", JSONArray(discard))
        .put("scores", JSONArray(scores.toList()))
        .put("dealer", dealer)
        .put("turn", turn)
        .put("turnNo", turnNo)
        .put("handNo", handNo)
        .put("phase", phase.name)
        .put("passes", passes)
        .put("mustStock", mustDrawStock)
        .put("taken", taken ?: -1)
        .put("drawn", drawn ?: -1)
        .put("event", event)
        .put("ready", JSONArray(ready.toList()))
        .apply { result?.let { put("result", it) } }

    companion object {
        fun restore(j: JSONObject) = GinGame().apply {
            matchId = j.getString("match")
            target = j.optInt("target", GinRules.TARGET)
            hands = j.getJSONArray("hands").let { a -> List(2) { a.getJSONArray(it).ints().toMutableList() } }
            stock = j.getJSONArray("stock").ints().toMutableList()
            discard = j.getJSONArray("discard").ints().toMutableList()
            scores = j.getJSONArray("scores").ints().toIntArray()
            dealer = j.getInt("dealer")
            turn = j.getInt("turn")
            turnNo = j.getInt("turnNo")
            handNo = j.getInt("handNo")
            phase = Phase.valueOf(j.getString("phase"))
            passes = j.getInt("passes")
            mustDrawStock = j.getBoolean("mustStock")
            taken = j.getInt("taken").takeIf { it >= 0 }
            drawn = j.getInt("drawn").takeIf { it >= 0 }
            event = j.getJSONObject("event")
            result = j.optJSONObject("result")
            ready.clear()
            ready += j.getJSONArray("ready").ints()
        }

        private fun event(type: String, who: Int, card: Int = -1) =
            JSONObject().put("t", type).put("who", who).put("c", card)

        private fun melds(m: List<List<Int>>) = JSONArray(m.map { JSONArray(it) })
    }
}

fun JSONArray.ints(): List<Int> = List(length()) { getInt(it) }
