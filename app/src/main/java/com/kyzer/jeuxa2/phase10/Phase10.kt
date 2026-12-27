package com.kyzer.jeuxa2.phase10

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.RoundGame
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random

fun Group.json(): JSONObject = JSONObject().put("k", kind.name).put("c", cards.json()).put("l", low)
fun JSONObject.group() = Group(Kind.valueOf(getString("k")), list("c"), getInt("l"))
fun List<Group>.array() = JSONArray(map { it.json() })
fun JSONArray.groups() = List(length()) { getJSONObject(it).group() }

/**
 * [target] : 10 pour les dix phases, 5 pour les phases paires seulement.
 * Les « scores » sont les phases terminées ; les points de pénalité départagent.
 */
class Phase10Game(target: Int = 10, random: Random = Random()) : RoundGame(target, random) {
    private var stock = mutableListOf<Int>()
    private var discard = mutableListOf<Int>()
    private var hands = List(2) { mutableListOf<Int>() }

    /** Phase posée par chacun dans cette manche ; vide si elle ne l'est pas encore. */
    private var laid = List(2) { listOf<Group>() }
    private var penalty = intArrayOf(0, 0)
    private var drawn = false

    /** Dernière carte piochée, pour la montrer à son joueur. */
    private var fresh = -1

    /** Le joueur vient de faire passer l'autre : une deuxième carte Passe d'affilée ne compte pas. */
    private var skipped = false

    init {
        begin()
    }

    override fun won() = scores.any { it >= target }
    private fun phaseOf(p: Int) = phase(target, scores[p])

    override val dealMs get() = 1900L

    override fun deal() {
        stock = (0 until PHASE_CARDS).toMutableList().apply { shuffle(random) }
        hands = List(2) { MutableList(10) { stock.removeAt(stock.lastIndex) } }
        discard = mutableListOf(stock.removeAt(stock.lastIndex))
        laid = List(2) { emptyList() }
        drawn = false
        fresh = -1
        skipped = false
        // Une carte Passe retournée au départ fait passer le premier joueur.
        if (discard[0].isSkip) turn = 1 - starter
    }

    override fun newMatch() {
        super.newMatch()
        penalty = intArrayOf(0, 0)
    }

    override fun play(p: Int, type: String, a: JSONObject): Boolean = when (type) {
        "stock" -> !drawn && draw(p, false)
        "take" -> !drawn && !discard.last().isSkip && draw(p, true)
        "lay" -> drawn && laid[p].isEmpty() && lay(p, runCatching { a.getJSONArray("g").groups() }.getOrNull())
        "hit" -> drawn && hit(p, a.optInt("c", -1), a.optInt("o", -1), a.optInt("g", -1), a.optInt("s"))
        "discard" -> drawn && throwAway(p, a.optInt("c", -1))
        else -> false
    }

    private fun draw(p: Int, top: Boolean): Boolean {
        if (!top && stock.isEmpty()) {
            val last = discard.removeAt(discard.lastIndex)
            stock = discard.toMutableList().apply { shuffle(random) }
            discard = mutableListOf(last)
            if (stock.isEmpty()) return finish(null)
        }
        val pile = if (top) discard else stock
        val card = pile.removeAt(pile.lastIndex)
        hands[p] += card
        fresh = card
        drawn = true
        happened(if (top) "take" else "stock", p) { if (top) put("c", card) }
        return true
    }

    private fun lay(p: Int, groups: List<Group>?): Boolean {
        val cards = groups?.flatMap { it.cards } ?: return false
        if (cards.distinct().size != cards.size || !hands[p].containsAll(cards) || !Phases.valid(groups, phaseOf(p))) return false
        hands[p].removeAll(cards)
        laid = laid.mapIndexed { i, g -> if (i == p) groups else g }
        happened("lay", p) { put("phase", phaseOf(p)) }
        return hands[p].isNotEmpty() || finish(p)
    }

    private fun hit(p: Int, card: Int, owner: Int, group: Int, side: Int): Boolean {
        if (laid[p].isEmpty() || card !in hands[p]) return false
        val g = laid.getOrNull(owner)?.getOrNull(group) ?: return false
        if (g.fits(card) == 0) return false
        hands[p].remove(card)
        laid = laid.mapIndexed { i, l -> if (i == owner) l.mapIndexed { k, old -> if (k == group) old.plus(card, side) else old } else l }
        happened("hit", p) { put("c", card).put("o", owner) }
        return hands[p].isNotEmpty() || finish(p)
    }

    private fun throwAway(p: Int, card: Int): Boolean {
        if (card !in hands[p]) return false
        hands[p].remove(card)
        discard += card
        val skip = card.isSkip && !skipped
        happened("discard", p) { put("c", card).put("skip", skip) }
        if (hands[p].isEmpty()) return finish(p)
        drawn = false
        fresh = -1
        skipped = skip
        next(if (skip) p else 1 - p)
        return true
    }

    /** [out] a posé toutes ses cartes ; null si plus aucune carte n'est disponible. */
    private fun finish(out: Int?): Boolean {
        val cost = hands.map { h -> h.sumOf { it.cost } }
        val done = List(2) { laid[it].isNotEmpty() }
        val phases = List(2) { phaseOf(it) }
        for (p in 0..1) {
            penalty[p] += cost[p]
            if (done[p]) scores[p]++
        }
        // Les deux ont fini la dernière phase : le moins de pénalités gagne ; à égalité, on la rejoue.
        val tie = scores.all { it >= target }
        if (tie && penalty[0] == penalty[1]) for (p in 0..1) scores[p]--
        val best = if (!won()) -1 else if (tie) (if (penalty[0] < penalty[1]) 0 else 1) else scores.indices.first { scores[it] >= target }
        endRound(best, 0, if (out != null) "out" else "blocked") {
            put("out", out ?: -1).put("cost", cost.json()).put("done", done.map { if (it) 1 else 0 }.json()).put("phases", phases.json()).put("hands", hands.json())
        }
        return true
    }

    override fun playForTimeout() {
        val p = turn
        if (!drawn) draw(p, false)
        if (stage == Stage.PLAY) throwAway(p, Phase10Bot.worst(hands[p], phaseOf(p), laid[p].isNotEmpty()))
        event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("stockCount", stock.size).put("top", discard.lastOrNull() ?: -1).put("under", discard.getOrNull(discard.size - 2) ?: -1)
            .put("laid0", laid[0].array()).put("laid1", laid[1].array()).put("penalty", penalty.toList().json()).put("drawn", drawn)
            .put("phases", List(2) { phase(target, minOf(scores[it], target - 1)) }.json())
        if (player == null) j.put("stock", stock.json()).put("discard", discard.json()).put("hands", hands.json()).put("skipped", skipped).put("fresh", fresh)
        else {
            j.put("hand", hands[player].json()).put("oppHand", hands[1 - player].size).put("fresh", if (player == turn) fresh else -1)
            // Pour l'historique : si les deux ont tout fini, c'est la pénalité qui départage.
            if (stage == Stage.MATCH_OVER && scores[0] == scores[1]) j.put("final", List(2) { if (penalty[it] < penalty[1 - it]) 1 else 0 }.json())
        }
    }

    override fun read(j: JSONObject) {
        stock = j.list("stock").toMutableList()
        discard = j.list("discard").toMutableList()
        hands = j.lists("hands").map { it.toMutableList() }
        laid = List(2) { j.getJSONArray("laid$it").groups() }
        penalty = j.list("penalty").toIntArray()
        drawn = j.getBoolean("drawn")
        skipped = j.getBoolean("skipped")
        fresh = j.getInt("fresh")
    }

    companion object {
        fun restore(j: JSONObject) = Phase10Game().apply { load(j) }

        /** Numéro de la phase à faire quand [done] sont terminées. */
        fun phase(target: Int, done: Int) = if (target == 5) minOf(done, 4) * 2 + 2 else minOf(done, 9) + 1
    }
}

object Phase10Bot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != "PLAY") return if (me in view.list("ready")) null else action("ready")
        if (view.getInt("turn") != me) return null
        val hand = view.list("hand")
        val phase = view.list("phases")[me]
        val laid = List(2) { view.getJSONArray("laid$it").groups() }
        val down = laid[me].isNotEmpty()
        if (!view.getBoolean("drawn")) {
            val top = view.getInt("top")
            val useful = !top.isSkip && if (down) laid.any { l -> l.any { it.fits(top) != 0 } } && hand.size > 1 else Phases.missing(hand + top, phase) < Phases.missing(hand, phase)
            return action(if (useful) "take" else "stock")
        }
        if (!down) Phases.find(hand, phase)?.let { groups -> return action("lay") { put("g", groups.array()) } }
        else for (card in hand.sortedByDescending { it.cost }) for (o in 0..1) laid[o].forEachIndexed { g, group ->
            if (group.fits(card) != 0) return action("hit") { put("c", card).put("o", o).put("g", g) }
        }
        return action("discard") { put("c", worst(hand, phase, down)) }
    }

    /** La carte la moins utile à garder. */
    fun worst(hand: List<Int>, phase: Int, down: Boolean): Int {
        hand.firstOrNull { it.isSkip }?.let { return it }
        if (down) return hand.maxBy { it.cost }
        return hand.maxBy { card ->
            val rest = hand - card
            // Garder les jokers, puis ce qui rapproche de la phase, puis les paires et voisines.
            (if (card.isWild) -1000 else 0) - Phases.missing(rest, phase) * 100 + card.cost - rest.count { it.value == card.value && it.value > 0 } * 3
        }
    }
}

val Phase10Def = GameDef(
    id = "phase-10",
    name = "Phase 10",
    tagline = "Dix combinaisons à réussir, dans l'ordre",
    rules = listOf(
        "Le but" to "Être le premier à réussir la dernière phase. Si vous la réussissez dans la même manche, celui qui a le moins de pénalités gagne.",
        "Ton tour" to "Pioche une carte ou prends la défausse. Pose ta phase si tu l'as, ajoute des cartes à celles déjà posées, puis défausse une carte.",
        "Les phases" to Phases.ALL.indices.joinToString("\n") { "${it + 1}. ${Phases.text(it + 1)}" },
        "Préparer ta phase" to "Glisse tes cartes dans ses casiers quand tu veux, même pendant le tour de l'autre. Rien n'est joué avant « Poser » : " +
            "tu peux encore les déplacer ou les reprendre, jokers compris.",
        "Compléter" to "Une fois ta phase posée, tu peux ajouter des cartes à tes groupes et à ceux de l'autre, mais pas poser d'autres groupes.",
        "Joker et Passe" to "Un joker remplace n'importe quelle carte ; une fois posé, il ne bouge plus. Défausser une carte Passe fait passer le tour de l'autre : tu rejoues. " +
            "Une deuxième Passe juste après ne compte pas.",
        "Fin de manche" to "Elle s'arrête dès qu'un joueur n'a plus de carte. L'autre compte ce qui lui reste : 5 points de 1 à 9, 10 de 10 à 12, 15 par Passe, 25 par joker. " +
            "Si tu n'as pas posé ta phase, tu la recommences.",
    ),
    targets = listOf(5, 10),
    defaultTarget = 10,
    create = { Phase10Game(it) },
    restore = { Phase10Game.restore(it) },
    bot = Phase10Bot,
    targetName = { if (it == 5) "5 phases" else "$it phases" },
)
