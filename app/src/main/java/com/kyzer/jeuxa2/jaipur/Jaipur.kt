package com.kyzer.jeuxa2.jaipur

import com.kyzer.jeuxa2.core.Bot
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.RoundGame
import com.kyzer.jeuxa2.core.action
import com.kyzer.jeuxa2.core.json
import com.kyzer.jeuxa2.core.list
import com.kyzer.jeuxa2.core.lists
import org.json.JSONObject
import java.util.Random

/** Les marchandises, de la plus chère à la moins chère, puis les chameaux. */
const val DIAMANT = 0
const val OR = 1
const val ARGENT = 2
const val TISSU = 3
const val EPICES = 4
const val CUIR = 5
const val CHAMEAU = 6

object Jaipur {
    val NAMES = listOf("Diamant", "Or", "Argent", "Tissu", "Épices", "Cuir", "Chameau")

    /** Nombre de cartes de chaque sorte : 55 en tout. */
    private val COUNTS = listOf(6, 6, 6, 8, 8, 10, 11)

    /** Valeur des jetons, dans l'ordre où on les prend. */
    val TOKENS = listOf(
        listOf(7, 7, 5, 5, 5), listOf(6, 6, 5, 5, 5), listOf(5, 5, 5, 5, 5),
        listOf(5, 3, 3, 2, 2, 1, 1), listOf(5, 3, 3, 2, 2, 1, 1), listOf(4, 3, 2, 1, 1, 1, 1, 1, 1),
    )

    /** Bonus pour 3, 4 ou 5 cartes vendues d'un coup. */
    val BONUS = listOf(listOf(1, 1, 2, 2, 2, 3, 3), listOf(4, 4, 5, 5, 6, 6), listOf(8, 8, 9, 10, 10))
    const val HAND_MAX = 7
    const val HERD = 5
    private val KIND = COUNTS.flatMapIndexed { kind, n -> List(n) { kind } }
    val CARDS = KIND.size

    /** Sorte de la carte numéro [card]. */
    fun kind(card: Int) = KIND[card]

    /** Il faut vendre au moins deux diamants, ors ou argents à la fois. */
    fun least(kind: Int) = if (kind <= ARGENT) 2 else 1
}

val Int.kind get() = Jaipur.kind(this)

class JaipurGame(target: Int = 2, random: Random = Random()) : RoundGame(target, random) {
    private var deck = mutableListOf<Int>()
    private var market = mutableListOf<Int>()
    private var hands = List(2) { mutableListOf<Int>() }
    private var herds = List(2) { mutableListOf<Int>() }

    /** Jetons restants par marchandise, puis bonus restants, cachés. */
    private var tokens = Jaipur.TOKENS.map { it.toMutableList() }
    private var bonus = Jaipur.BONUS.map { it.toMutableList() }

    /** Jetons gagnés par chacun ; les bonus restent secrets jusqu'à la fin de la manche. */
    private var won = List(2) { mutableListOf<Int>() }
    private var extra = List(2) { mutableListOf<Int>() }

    init {
        begin()
    }

    override val dealMs get() = 1300L

    override fun deal() {
        val camels = (0 until Jaipur.CARDS).filter { it.kind == CHAMEAU }.toMutableList()
        market = MutableList(3) { camels.removeAt(camels.lastIndex) }
        deck = ((0 until Jaipur.CARDS) - market.toSet()).toMutableList().apply { shuffle(random) }
        hands = List(2) { MutableList(5) { draw() } }
        herds = hands.map { h -> h.filter { it.kind == CHAMEAU }.toMutableList() }
        hands.forEach { h -> h.removeAll { it.kind == CHAMEAU } }
        repeat(2) { market += draw() }
        tokens = Jaipur.TOKENS.map { it.toMutableList() }
        bonus = Jaipur.BONUS.map { it.toMutableList().apply { shuffle(random) } }
        won = List(2) { mutableListOf() }
        extra = List(2) { mutableListOf() }
    }

    private fun draw() = deck.removeAt(deck.lastIndex)

    /** Celui qui a perdu la manche commence la suivante. */
    override fun nextStarter() = result?.optInt("winner", -1)?.takeIf { it >= 0 }?.let { 1 - it } ?: (1 - starter)

    override fun play(p: Int, type: String, a: JSONObject): Boolean = when (type) {
        "take" -> take(p, a.optInt("c", -1))
        "camels" -> camels(p)
        "swap" -> swap(p, a.optJSONArray("take")?.list().orEmpty(), a.optJSONArray("give")?.list().orEmpty())
        "sell" -> sell(p, a.optInt("k", -1), a.optInt("n0"))
        else -> false
    }

    private fun take(p: Int, card: Int): Boolean {
        if (card !in market || card.kind == CHAMEAU || hands[p].size >= Jaipur.HAND_MAX) return false
        val at = market.indexOf(card)
        hands[p] += card
        happened("take", p) { put("c", card) }
        refill(listOf(at))
        return true
    }

    private fun camels(p: Int): Boolean {
        val at = market.indices.filter { market[it].kind == CHAMEAU }
        if (at.isEmpty()) return false
        herds[p] += at.map { market[it] }
        happened("camels", p) { put("cards", at.map { market[it] }.json()) }
        refill(at)
        return true
    }

    /** Remplace les cartes prises. La manche s'arrête si la pioche ne suffit pas. */
    private fun refill(at: List<Int>) {
        for (i in at) market[i] = if (deck.isEmpty()) -1 else draw()
        val short = market.any { it < 0 }
        market.removeAll { it < 0 }
        if (short) finish("deck") else next()
    }

    private fun swap(p: Int, take: List<Int>, give: List<Int>): Boolean {
        if (Trade.why(market, hands[p], herds[p], take, give) != null) return false
        take.forEachIndexed { i, c -> market[market.indexOf(c)] = give[i] }
        hands[p].removeAll(give)
        herds[p].removeAll(give)
        hands[p] += take
        happened("swap", p) { put("take", take.json()).put("give", give.json()) }
        next()
        return true
    }

    private fun sell(p: Int, kind: Int, count: Int): Boolean {
        if (kind !in DIAMANT..CUIR) return false
        val cards = hands[p].filter { it.kind == kind }.take(count)
        if (count < Jaipur.least(kind) || cards.size < count) return false
        hands[p].removeAll(cards)
        val gain = List(minOf(count, tokens[kind].size)) { tokens[kind].removeAt(0) }
        won[p] += gain
        val pile = minOf(count, 5) - 3
        val more = if (pile >= 0) bonus[pile].removeLastOrNull() else null
        more?.let { extra[p] += it }
        happened("sell", p) { put("k", kind).put("count", count).put("cards", cards.json()).put("gain", gain.sum()).put("bonus", more != null) }
        if (tokens.count { it.isEmpty() } >= 3) finish("tokens") else next()
        return true
    }

    private fun finish(why: String) {
        val camel = if (herds[0].size == herds[1].size) -1 else if (herds[0].size > herds[1].size) 0 else 1
        val total = List(2) { p -> won[p].sum() + extra[p].sum() + if (camel == p) Jaipur.HERD else 0 }
        // À égalité : le plus de bonus, puis le plus de jetons.
        val order = compareBy<Int>({ total[it] }, { extra[it].size }, { won[it].size })
        val c = order.compare(0, 1)
        endRound(if (c == 0) -1 else if (c > 0) 0 else 1, 1, why) {
            put("goods", won.map { it.sum() }.json()).put("extra", extra.map { it.sum() }.json()).put("camel", camel).put("total", total.json())
        }
    }

    override fun playForTimeout() {
        val p = turn
        val move = JaipurBot.choose(market, hands[p], herds[p], tokens, herds[1 - p].size) ?: return
        if (play(p, move.getString("t"), move)) event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("market", market.json()).put("deck", deck.size).put("tokens", tokens.json()).put("bonus", bonus.map { it.size }.json())
            .put("won", won.map { it.sum() }.json()).put("herdCount", herds.map { it.size }.json()).put("extraCount", extra.map { it.size }.json())
        if (player == null) {
            j.put("cards", deck.json()).put("hands", hands.json()).put("herds", herds.json()).put("wonList", won.json()).put("extra", extra.json())
                .put("bonusList", bonus.json())
        } else {
            j.put("hand", hands[player].json()).put("herd", herds[player].json()).put("oppHand", hands[1 - player].size).put("myExtra", extra[player].sum())
        }
    }

    override fun read(j: JSONObject) {
        market = j.list("market").toMutableList()
        deck = j.list("cards").toMutableList()
        hands = j.lists("hands").map { it.toMutableList() }
        herds = j.lists("herds").map { it.toMutableList() }
        tokens = j.lists("tokens").map { it.toMutableList() }
        bonus = j.lists("bonusList").map { it.toMutableList() }
        won = j.lists("wonList").map { it.toMutableList() }
        extra = j.lists("extra").map { it.toMutableList() }
    }

    companion object {
        fun restore(j: JSONObject) = JaipurGame().apply { load(j) }
    }
}

object Trade {
    /** Pourquoi cet échange est interdit ; null s'il est bon. */
    fun why(market: List<Int>, hand: List<Int>, herd: List<Int>, take: List<Int>, give: List<Int>): String? {
        val mine = give.filter { it.kind != CHAMEAU }
        return when {
            take.distinct().size != take.size || give.distinct().size != give.size || !market.containsAll(take) || !(hand + herd).containsAll(give) -> "Échange impossible"
            take.any { it.kind == CHAMEAU } -> "On ne prend pas un chameau dans un échange"
            take.size < 2 -> "Échange au moins 2 cartes"
            take.size != give.size -> "Donne autant de cartes que tu en prends"
            mine.any { g -> take.any { it.kind == g.kind } } -> "Tu ne peux pas donner et prendre la même marchandise"
            hand.size - mine.size + take.size > Jaipur.HAND_MAX -> "Pas plus de ${Jaipur.HAND_MAX} cartes en main"
            else -> null
        }
    }
}

object JaipurBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != "PLAY") return if (me in view.list("ready")) null else action("ready")
        if (view.getInt("turn") != me) return null
        return choose(view.list("market"), view.list("hand"), view.list("herd"), view.lists("tokens"), view.list("herdCount")[1 - me])
    }

    /** Intérêt de garder [n] cartes d'une sorte : ce qu'elles rapporteraient, en comptant le bonus à venir. */
    private fun worth(kind: Int, n: Int, tokens: List<Int>): Double {
        if (n == 0) return 0.0
        val sure = tokens.take(n).sum().toDouble()
        val bonus = when {
            n >= 5 -> 9.0
            n == 4 -> 5.0
            n == 3 -> 2.0
            else -> 0.0
        }
        return (sure + bonus) * (if (n < Jaipur.least(kind)) .35 else .75 + .05 * minOf(n, 5))
    }

    private fun value(hand: List<Int>, tokens: List<List<Int>>) = (DIAMANT..CUIR).sumOf { k -> worth(k, hand.count { it.kind == k }, tokens[k]) } - (if (hand.size >= 7) 1.5 else 0.0)

    fun choose(market: List<Int>, hand: List<Int>, herd: List<Int>, tokens: List<List<Int>>, hisHerd: Int): JSONObject? {
        var best: JSONObject? = null
        var top = -1e9
        fun offer(v: Double, a: JSONObject) {
            if (v > top) {
                top = v
                best = a
            }
        }
        val now = value(hand, tokens)
        for (k in DIAMANT..CUIR) {
            val have = hand.count { it.kind == k }
            for (n in Jaipur.least(k)..have) {
                val gain = tokens[k].take(n).sum() + (if (n >= 5) 9.0 else if (n == 4) 5.0 else if (n == 3) 2.0 else 0.0)
                val rest = hand.toMutableList().apply { repeat(n) { removeAt(indexOfFirst { it.kind == k }) } }
                // Vendre est sûr ; garder peut rapporter plus, mais l'autre peut passer devant.
                offer(gain * 1.02 + value(rest, tokens) - now - (if (tokens[k].isEmpty()) 2 else 0), action("sell") { put("k", k).put("n0", n) })
            }
        }
        if (hand.size < Jaipur.HAND_MAX) for (c in market.filter { it.kind != CHAMEAU }) offer(value(hand + c, tokens) - now, action("take") { put("c", c) })
        val camels = market.count { it.kind == CHAMEAU }
        if (camels > 0) offer(camels * .7 + (if (herd.size + camels > hisHerd && herd.size <= hisHerd) 1.2 else 0.0) - (if (camels >= 4) 1.2 else 0.0), action("camels"))
        // Échanges : on prend deux ou trois marchandises utiles contre des chameaux et les cartes les moins utiles.
        val goods = market.filter { it.kind != CHAMEAU }
        for (mask in 1 until (1 shl goods.size)) {
            val take = goods.filterIndexed { i, _ -> mask shr i and 1 == 1 }
            if (take.size < 2) continue
            val spare = hand.filter { h -> take.none { it.kind == h.kind } }.sortedBy { c -> value(hand, tokens) - value(hand - c, tokens) }
            for (camelCount in 0..minOf(take.size, herd.size)) {
                val cards = spare.take(take.size - camelCount)
                val give = herd.take(camelCount) + cards
                if (give.size != take.size || Trade.why(market, hand, herd, take, give) != null) continue
                offer(value(hand - cards.toSet() + take, tokens) - now - camelCount * .55 - .3, action("swap") { put("take", take.json()).put("give", give.json()) })
            }
        }
        return best
    }
}

val JaipurDef = GameDef(
    id = "jaipur",
    name = "Jaipur",
    tagline = "Achète, échange et vends mieux que l'autre marchand",
    rules = listOf(
        "Le but" to "Être le plus riche à la fin de la manche pour gagner un sceau. La partie se gagne avec 1, 2 ou 3 sceaux (2 dans la règle d'origine).",
        "Ton tour" to "Soit tu prends des cartes, soit tu en vends. Jamais les deux.",
        "Prendre" to "Une marchandise du marché, ou tous les chameaux, ou plusieurs marchandises en échange d'autant de cartes (au moins 2), " +
            "venant de ta main ou de tes chameaux. Tu ne peux pas donner et prendre la même marchandise. 7 cartes en main au plus, sans compter les chameaux.",
        "Vendre" to "Autant de cartes que tu veux d'une seule marchandise. Tu prends autant de jetons, les plus chers d'abord. " +
            "Diamant, or et argent se vendent au moins par deux. Vendre 3, 4 ou 5 cartes donne un bonus de 1 à 3, 4 à 6 ou 8 à 10.",
        "Fin" to "La manche s'arrête quand trois sortes de jetons sont épuisées, ou quand la pioche est vide. " +
            "Le plus grand troupeau de chameaux rapporte ${Jaipur.HERD}. Celui qui a perdu commence la manche suivante.",
    ),
    targets = listOf(1, 2, 3),
    defaultTarget = 2,
    create = { JaipurGame(it) },
    restore = { JaipurGame.restore(it) },
    bot = JaipurBot,
    targetName = { if (it == 1) "1 sceau" else "$it sceaux" },
)
