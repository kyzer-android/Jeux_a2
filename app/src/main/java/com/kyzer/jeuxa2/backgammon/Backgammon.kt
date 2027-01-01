package com.kyzer.jeuxa2.backgammon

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

/** Ce que doit faire le joueur dont c'est le tour. */
enum class Todo { ROLL, MOVE, ANSWER }

/** État lu depuis une vue ou une sauvegarde, partagé par l'hôte, le bot et l'écran. */
class Board(j: JSONObject) {
    val pos = Position(j.lists("men").map { it.toIntArray() })
    val step = Todo.valueOf(j.getString("step"))
    val rolled = j.list("rolled")
    val left = j.list("left")
    val cube = j.getInt("cube")

    /** Qui peut doubler : -1 les deux, sinon le joueur qui tient le videau. */
    val owner = j.getInt("owner")
    val crawford = j.getBoolean("crawford")
    val undo = j.optJSONArray("undo")?.length() ?: 0
}

class BackgammonGame(target: Int = 3, random: Random = Random()) : RoundGame(target, random) {
    private var pos = Position.start()
    private var step = Todo.ROLL
    private var rolled = listOf<Int>()
    private var left = listOf<Int>()
    private var cube = 1
    private var owner = -1

    /** Pas joués ce tour-ci : (pion, dé, touché). Sert à annuler. */
    private var undo = mutableListOf<JSONObject>()

    /** Numéros des pions sur chaque flèche, dans le même ordre que [pos] : l'écran suit ainsi chaque pion. */
    private var stacks = stacks()

    /** Partie « Crawford » : juste après qu'un joueur arrive à un point de la victoire, on ne double pas. */
    private var crawford = false
    private var crawfordDone = false

    init {
        begin()
    }

    override fun deal() {
        pos = Position.start()
        stacks = stacks()
        cube = 1
        owner = -1
        undo.clear()
        crawford = !crawfordDone && target > 1 && scores.any { it == target - 1 }
        if (crawford) crawfordDone = true
        // Chacun lance un dé ; le plus grand commence, avec les deux dés.
        do {
            rolled = List(2) { die() }
        } while (rolled[0] == rolled[1])
        turn = if (rolled[0] > rolled[1]) 0 else 1
        starter = turn
        left = rolled
        step = Todo.MOVE
        event.put("who", turn)
    }

    override fun newMatch() {
        super.newMatch()
        crawfordDone = false
    }

    private fun stacks(): List<List<MutableList<Int>>> = List(2) { p ->
        var id = 0
        List(26) { x -> MutableList(pos.men[p][x]) { id++ } }
    }

    private fun carry(p: Int, from: Int, to: Int) {
        stacks[p][to] += stacks[p][from].removeAt(stacks[p][from].lastIndex)
    }

    private fun die() = random.nextInt(6) + 1
    private fun mayDouble(p: Int) = target > 1 && !crawford && cube < 64 && (owner < 0 || owner == p)

    override fun play(p: Int, type: String, a: JSONObject): Boolean = when (type) {
        "roll" -> step == Todo.ROLL && roll(p)
        "double" -> step == Todo.ROLL && mayDouble(p) && offer(p)
        "accept" -> step == Todo.ANSWER && accept(p)
        "refuse" -> step == Todo.ANSWER && refuse(p)
        "move" -> step == Todo.MOVE && move(p, a.optInt("from", -1), a.optInt("to", -1))
        "undo" -> step == Todo.MOVE && undoStep(p)
        "commit" -> step == Todo.MOVE && commit(p)
        else -> false
    }

    private fun roll(p: Int): Boolean {
        rolled = List(2) { die() }
        left = if (rolled[0] == rolled[1]) List(4) { rolled[0] } else rolled
        step = Todo.MOVE
        happened("roll", p) { put("none", Moves.legal(pos, p, left).isEmpty()) }
        return true
    }

    private fun offer(p: Int): Boolean {
        happened("double", p)
        step = Todo.ANSWER
        next()
        return true
    }

    private fun accept(p: Int): Boolean {
        cube *= 2
        owner = p
        happened("accept", p)
        next()
        // Le videau est passé chez l'autre : plus rien à décider avant de lancer.
        step = Todo.ROLL
        return roll(turn)
    }

    private fun refuse(p: Int): Boolean {
        happened("refuse", p)
        endRound(1 - p, cube, "refused")
        return true
    }

    private fun move(p: Int, from: Int, to: Int): Boolean {
        if (from !in 1..25 || to !in 0..24) return false
        val way = Moves.targets(pos, p, left, from)[to] ?: return false
        var hit = false
        for (s in way) {
            val touched = pos.move(p, s.from, s.die)
            carry(p, s.from, s.to)
            if (touched) carry(1 - p, 25 - s.to, 25)
            hit = hit || touched
            left = left - s.die
            undo += JSONObject().put("from", s.from).put("die", s.die).put("hit", touched)
        }
        happened("move", p) { put("from", from).put("to", to).put("hit", hit) }
        // Dernier pion sorti : la manche est gagnée sans attendre la validation.
        if (pos.men[p][0] == 15) finish(p)
        return true
    }

    private fun undoStep(p: Int): Boolean {
        val s = undo.removeLastOrNull() ?: return false
        val from = s.getInt("from")
        val die = s.getInt("die")
        val to = maxOf(0, from - die)
        pos.men[p][to]--
        pos.men[p][from]++
        carry(p, to, from)
        if (s.getBoolean("hit")) {
            pos.men[1 - p][25]--
            pos.men[1 - p][25 - to]++
            carry(1 - p, 25, 25 - to)
        }
        left = left + die
        happened("undo", p)
        return true
    }

    private fun commit(p: Int): Boolean {
        if (Moves.legal(pos, p, left).isNotEmpty()) return false
        val steps = undo.size
        undo.clear()
        happened("commit", p) { put("n", steps) }
        next()
        // Quand on ne peut pas doubler, les dés partent tout seuls.
        step = Todo.ROLL
        if (!mayDouble(turn)) roll(turn)
        return true
    }

    private fun finish(p: Int) {
        val loser = pos.men[1 - p]
        val level = when {
            loser[0] > 0 -> 1
            (19..25).any { loser[it] > 0 } -> 3 // Encore un pion sur la barre ou chez le gagnant.
            else -> 2
        }
        endRound(p, cube * level, listOf("single", "gammon", "backgammon")[level - 1])
    }

    override fun playForTimeout() {
        val p = turn
        when (step) {
            Todo.ANSWER -> play(p, if (BackgammonBot.accepts(pos, p)) "accept" else "refuse", JSONObject())
            else -> {
                if (step == Todo.ROLL) roll(p)
                for (s in BackgammonBot.best(pos, p, left)) if (stage == Stage.PLAY) move(p, s.from, s.to)
                if (stage == Stage.PLAY) commit(p)
            }
        }
        event.put("auto", true)
    }

    override fun write(j: JSONObject, player: Int?) {
        j.put("men", pos.men.map { it.toList() }.json()).put("step", step.name).put("rolled", rolled.json()).put("left", left.json())
            .put("cube", cube).put("owner", owner).put("crawford", crawford).put("undo", JSONArray(undo))
            .put("mayDouble", step == Todo.ROLL && mayDouble(turn))
            .put("stacks0", stacks[0].json()).put("stacks1", stacks[1].json())
        if (player == null) j.put("crawfordDone", crawfordDone)
    }

    override fun read(j: JSONObject) {
        val b = Board(j)
        pos = b.pos
        step = b.step
        stacks = List(2) { p -> j.optJSONArray("stacks$p")?.lists()?.map { it.toMutableList() } ?: stacks()[p] }.let { s ->
            // Des numéros qui ne collent pas aux pions ne valent rien : on renumérote.
            if (s.indices.all { p -> s[p].map { it.size } == pos.men[p].toList() }) s else stacks()
        }
        rolled = b.rolled
        left = b.left
        cube = b.cube
        owner = b.owner
        crawford = b.crawford
        crawfordDone = j.getBoolean("crawfordDone")
        undo = j.getJSONArray("undo").let { a -> MutableList(a.length()) { a.getJSONObject(it) } }
    }

    companion object {
        fun restore(j: JSONObject) = BackgammonGame().apply { load(j) }
    }
}

/** Le bot choisit, parmi toutes les positions qu'il peut atteindre, celle qui lui plaît le plus. */
object BackgammonBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val me = view.getInt("me")
        if (view.getString("phase") != "PLAY") return if (me in view.list("ready")) null else action("ready")
        if (view.getInt("turn") != me) return null
        val b = Board(view)
        return when (b.step) {
            Todo.ANSWER -> action(if (accepts(b.pos, me)) "accept" else "refuse")
            Todo.ROLL -> action(if (view.optBoolean("mayDouble") && doubles(b.pos, me)) "double" else "roll")
            Todo.MOVE -> best(b.pos, me, b.left).firstOrNull()?.let { s -> action("move") { put("from", s.from).put("to", s.to) } } ?: action("commit")
        }
    }

    /** Avance à la course, en proportion de ce qui reste à faire. */
    private fun lead(pos: Position, p: Int): Double {
        val mine = pos.pips(p)
        val his = pos.pips(1 - p)
        val bar = (pos.men[1 - p][25] - pos.men[p][25]) * 8
        return (his - mine + bar) / maxOf(20, mine).toDouble()
    }

    fun accepts(pos: Position, p: Int) = lead(pos, p) > -.16
    private fun doubles(pos: Position, p: Int) = lead(pos, p) in 0.10..0.45

    fun best(pos: Position, p: Int, dice: List<Int>): List<Step> = Moves.all(pos, p, dice).maxByOrNull { value(it.key, p) }?.value ?: emptyList()

    private fun value(pos: Position, p: Int): Double {
        val me = pos.men[p]
        val he = pos.men[1 - p]
        // Plus aucun contact : seule la course compte.
        val myBack = (25 downTo 1).firstOrNull { me[it] > 0 } ?: 0
        val hisBack = (25 downTo 1).firstOrNull { he[it] > 0 } ?: 0
        if (myBack + hisBack < 25) return me[0] * 12.0 - pos.pips(p)
        var v = (pos.pips(1 - p) - pos.pips(p)) * .55 + me[0] * 6 + he[25] * 14 - me[25] * 14
        var wall = 0
        for (x in 1..24) {
            if (me[x] >= 2) {
                v += if (x <= 6) 7.0 + (if (x >= 4) 2 else 0) else if (x in 18..22) 5.0 else 3.0
                wall++
                v += wall * wall * .55
            } else {
                wall = 0
            }
            if (me[x] == 1) {
                // Chances d'être touché : pions adverses placés de 1 à 11 pas derrière ce pion.
                val at = 25 - x
                val shots = (at + 1..minOf(25, at + 11)).count { he[it] > 0 } + 2 * (at + 1..minOf(25, at + 6)).count { he[it] > 0 }
                v -= minOf(shots, 9) * (.9 + (25 - x) * .11)
            }
            if (me[x] > 4) v -= (me[x] - 4) * 1.6
        }
        return v
    }
}

val BackgammonDef = GameDef(
    id = "backgammon",
    name = "Backgammon",
    tagline = "Rentre tes quinze pions, puis sors-les le premier",
    rules = listOf(
        "Le but" to "Amener tes 15 pions dans ton jan intérieur, en bas à droite, puis tous les sortir avant l'autre.",
        "Avancer" to "Chaque dé fait avancer un pion, vers les petits numéros. Le même pion peut jouer les deux dés. Un double se joue quatre fois : chaque dé sert deux fois. " +
            "Tu ne peux pas te poser où l'autre a au moins deux pions. Il faut jouer les deux dés si c'est possible ; si un seul passe, c'est le plus grand.",
        "Toucher" to "Un pion seul peut être touché : il part sur la barre, et doit rentrer dans le jan de l'autre avant tout autre coup.",
        "Sortir" to "Quand tes 15 pions sont dans ton jan, un dé sort le pion de la flèche du même numéro, ou le plus éloigné si le dé est trop grand.",
        "Doubler" to "Avant de lancer, tu peux proposer de doubler l'enjeu. L'autre accepte et garde le videau, ou refuse et perd la manche. " +
            "On ne double pas dans la manche qui suit l'arrivée d'un joueur à un point de la victoire (règle Crawford).",
        "Points" to "Une manche vaut le videau. Le double si le perdant n'a sorti aucun pion, le triple s'il en a encore un sur la barre ou chez toi.",
    ),
    targets = listOf(1, 3, 5, 7),
    defaultTarget = 3,
    create = { BackgammonGame(it) },
    restore = { BackgammonGame.restore(it) },
    bot = BackgammonBot,
    turnChoices = listOf(60, 90, 0),
    targetName = { if (it == 1) "1 point" else "$it points" },
)
