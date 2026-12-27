package com.kyzer.jeuxa2.cribbage

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.RoundGame
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import com.kyzer.jeuxa2.ginrami.points
import com.kyzer.jeuxa2.ginrami.rank
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random

/** [starter] désigne celui qui ne donne pas : il joue le premier. */
class CribbageGame(target: Int = 121, random: Random = Random()) : RoundGame(target, random) {
    /** Cartes encore à jouer, puis la main complète de quatre cartes, pour le décompte. */
    private var hands = List(2) { mutableListOf<Int>() }
    private var kept = List(2) { listOf<Int>() }
    private var crib = mutableListOf<Int>()
    private var deck = mutableListOf<Int>()

    /** Carte retournée ; -1 tant que les deux joueurs n'ont pas écarté. */
    private var cut = -1

    /** Cartes jouées dans la manche, par qui, et où commence la série en cours. */
    private var played = mutableListOf<Int>()
    private var by = mutableListOf<Int>()
    private var from = 0

    /** Score avant les derniers points marqués : la fiche de derrière. */
    private var back = intArrayOf(0, 0)

    init {
        begin()
    }

    private val dealer get() = 1 - starter
    private val run get() = played.drop(from)
    private val count get() = run.sumOf { it.points }

    /** Les deux joueurs écartent en même temps. */
    override fun mayAct(p: Int) = if (cut < 0) hands[p].size == 6 else p == turn

    override val dealMs get() = 1300L

    override fun deal() {
        deck = (0 until 52).toMutableList().apply { shuffle(random) }
        hands = List(2) { MutableList(6) { deck.removeAt(deck.lastIndex) } }
        kept = List(2) { emptyList() }
        crib.clear()
        cut = -1
        played.clear()
        by.clear()
        from = 0
    }

    override fun newMatch() {
        super.newMatch()
        back = intArrayOf(0, 0)
    }

    override fun play(p: Int, type: String, a: JSONObject): Boolean = when (type) {
        "crib" -> cut < 0 && toCrib(p, a.optJSONArray("c")?.list().orEmpty())
        "card" -> cut >= 0 && lay(p, a.optInt("c", -1))
        else -> false
    }

    /** Ajoute des points. Renvoie true si la partie est gagnée. */
    private fun peg(p: Int, points: Int): Boolean {
        if (points == 0) return false
        back[p] = scores[p]
        scores[p] = minOf(target, scores[p] + points)
        return scores[p] >= target
    }

    private fun toCrib(p: Int, cards: List<Int>): Boolean {
        if (cards.distinct().size != 2 || !hands[p].containsAll(cards)) return false
        hands[p].removeAll(cards)
        crib += cards
        kept = hands.map { it.toList() }
        happened("crib", p)
        if (hands.any { it.size == 6 }) return true
        cut = deck.removeAt(deck.lastIndex)
        turn = starter
        turnNo++
        val heels = cut.rank == VALET
        happened("cut", dealer) { put("c", cut).put("pts", if (heels) 2 else 0) }
        if (heels && peg(dealer, 2)) end()
        return true
    }

    private fun lay(p: Int, card: Int): Boolean {
        if (card !in hands[p] || count + card.points > 31) return false
        hands[p].remove(card)
        played += card
        by += p
        val lines = Score.peg(run).toMutableList()
        val sum = count
        val other = 1 - p
        fun can(who: Int) = hands[who].any { sum + it.points <= 31 }
        val stop = sum == 31 || (!can(0) && !can(1))
        // Plus personne ne peut poser : un point pour la dernière carte, déjà compté dans les deux points du trente et un.
        if (stop && sum != 31) lines += Line(if (hands.all { it.isEmpty() }) "Dernière carte" else "Dernier à poser", 1)
        val points = lines.sumOf { it.points }
        happened("card", p) {
            put("c", card).put("sum", sum).put("pts", points).put("why", JSONArray(lines.map { it.text })).put("stop", stop).put("go", !stop && !can(other))
        }
        if (peg(p, points)) return true.also { end() }
        if (hands.all { it.isEmpty() }) {
            show()
            return true
        }
        if (stop) from = played.size
        next(if (stop) (if (hands[other].isNotEmpty()) other else p) else if (can(other)) other else p)
        return true
    }

    /** Décompte : celui qui ne donne pas, puis le donneur, puis le crib. On s'arrête dès qu'un joueur a gagné. */
    private fun show() {
        val steps = JSONArray()
        for ((who, cards, isCrib) in listOf(Triple(starter, kept[starter], false), Triple(dealer, kept[dealer], false), Triple(dealer, crib.toList(), true))) {
            val lines = Score.hand(cards, cut, isCrib)
            val points = lines.sumOf { it.points }
            val won = peg(who, points)
            steps.put(
                JSONObject().put("who", who).put("cards", cards.sortedBy { it.rank }.json()).put("crib", isCrib).put("points", points)
                    .put("lines", JSONArray(lines.map { "${it.text} : ${it.points}" }))
            )
            if (won) break
        }
        end(steps)
    }

    private fun end(steps: JSONArray = JSONArray()) {
        val winner = scores.indices.firstOrNull { scores[it] >= target } ?: -1
        // Les points sont déjà marqués au fur et à mesure.
        endRound(winner, 0, if (steps.length() > 0) "show" else "peg") { put("steps", steps) }
    }

    /** L'écart se fait en même temps, chacun de son côté. */
    override val awaited get() = if (turnKey != null && cut < 0) (0..1).filter { hands[it].size == 6 } else super.awaited

    override val turnKey: String? get() = super.turnKey?.let { if (cut < 0) "$it/ecart" else it }

    override fun playForTimeout() {
        if (cut < 0) {
            for (p in 0..1) if (hands[p].size == 6) toCrib(p, CribbageBot.throwAway(hands[p], p == dealer))
        } else {
            lay(turn, CribbageBot.card(hands[turn], run))
        }
        event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("cut", cut).put("played", played.json()).put("by", by.json()).put("from", from).put("back", back.toList().json())
            .put("waiting", List(2) { if (hands[it].size == 6) 1 else 0 }.json()).put("cribCount", crib.size)
        if (player == null) j.put("hands", hands.json()).put("kept", kept.json()).put("crib", crib.json()).put("deck", deck.json())
        else j.put("hand", hands[player].json()).put("oppHand", hands[1 - player].size)
    }

    override fun read(j: JSONObject) {
        hands = j.lists("hands").map { it.toMutableList() }
        kept = j.lists("kept")
        crib = j.list("crib").toMutableList()
        deck = j.list("deck").toMutableList()
        cut = j.getInt("cut")
        played = j.list("played").toMutableList()
        by = j.list("by").toMutableList()
        from = j.getInt("from")
        back = j.list("back").toIntArray()
    }

    companion object {
        fun restore(j: JSONObject) = CribbageGame().apply { load(j) }
    }
}

object CribbageBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != Stage.PLAY.name) return if (me in view.list("ready")) null else action("ready")
        val hand = view.list("hand")
        if (view.getInt("cut") < 0) return if (hand.size == 6) action("crib") { put("c", throwAway(hand, view.getInt("starter") != me).json()) } else null
        if (view.getInt("turn") != me) return null
        return action("card") { put("c", card(hand, view.list("played").drop(view.getInt("from")))) }
    }

    /** Les deux cartes à écarter : on garde la main qui rapporte le plus en moyenne, selon la carte retournée. */
    fun throwAway(hand: List<Int>, mine: Boolean): List<Int> {
        val rest = (0 until 52) - hand.toSet()
        var best = hand.take(2)
        var top = -1e9
        for (i in hand.indices) for (k in i + 1 until hand.size) {
            val out = listOf(hand[i], hand[k])
            val keep = hand - out.toSet()
            val v = rest.sumOf { cut -> Score.hand(keep, cut, false).sumOf { it.points } } / rest.size.toDouble()
            // Ce que ces deux cartes apportent au crib : bon pour le donneur, mauvais pour l'autre.
            val pair = (if (out[0].rank == out[1].rank) 2 else 0) + (if (out.sumOf { it.points } == 15) 2 else 0) + out.count { it.rank == 4 } * 1.5 +
                (if (kotlin.math.abs(out[0].rank - out[1].rank) == 1) 1 else 0)
            val total = v + if (mine) pair else -pair
            if (total > top) {
                top = total
                best = out
            }
        }
        return best
    }

    fun card(hand: List<Int>, run: List<Int>): Int {
        val sum = run.sumOf { it.points }
        return hand.filter { sum + it.points <= 31 }.maxBy { c ->
            val after = sum + c.points
            var v = Score.peg(run + c).sumOf { it.points } * 10.0
            // Ne pas laisser l'autre faire quinze ou trente et un, ni une paire facile ; garder les petites cartes pour la fin.
            if (after in 5..14) v -= 4
            if (after == 21) v -= 5
            if (after < 5) v += 4
            if (run.isEmpty() && c.rank == 4) v -= 6
            v + c.points * .3
        }
    }
}

val CribbageDef = GameDef(
    id = "cribbage",
    name = "Cribbage",
    tagline = "Quinze, paires et suites : le premier à 121",
    rules = listOf(
        "Le but" to "Être le premier à 121 points (ou 61 en partie courte). La planche montre les deux scores.",
        "Écarter" to "Chacun reçoit 6 cartes et en écarte 2. Elles forment le crib, qui comptera pour le donneur. Puis on retourne une carte : si c'est un valet, le donneur marque 2.",
        "Jouer" to "Chacun pose une carte à son tour en annonçant le total, sans dépasser 31 (figures 10, as 1). Celui qui ne donne pas commence. " +
            "Si tu ne peux pas poser, l'autre continue : c'est automatique.",
        "Points en jouant" to "15 ou 31 : 2 points. Paire 2, brelan 6, carré 12. Suite : 1 point par carte, même dans le désordre. Dernier à poser : 1 point.",
        "Le décompte" to "Chaque main de 4 cartes compte avec la carte retournée : chaque quinze 2, paire 2, brelan 6, carré 12, suite 1 par carte, " +
            "4 cartes de la même couleur 4 (5 avec la retournée), valet de la couleur retournée 1. L'ordre compte : l'autre joueur, le donneur, puis le crib.",
        "Le crib" to "Il se compte comme une main, mais une couleur n'y vaut que si les 5 cartes en sont. On change de donneur à chaque manche.",
    ),
    targets = listOf(61, 121),
    defaultTarget = 121,
    create = { CribbageGame(it) },
    restore = { CribbageGame.restore(it) },
    bot = CribbageBot,
    targetName = { "$it points" },
)
