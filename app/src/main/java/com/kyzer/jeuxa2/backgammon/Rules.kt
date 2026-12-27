package com.kyzer.jeuxa2.backgammon

/**
 * Le plateau vu par les deux joueurs. Pour chacun, `men[p][x]` compte ses pions : x de 1 à 24 est la flèche numérotée
 * depuis sa propre sortie, 0 les pions sortis, 25 la barre. La flèche x de l'un est la flèche 25 - x de l'autre.
 */
class Position(val men: List<IntArray>) {
    fun copy() = Position(men.map { it.copyOf() })

    /** Le point [x] de [p] est-il libre pour lui ? Fermé dès que l'autre y a deux pions. */
    fun open(p: Int, x: Int) = x <= 0 || men[1 - p][25 - x] < 2

    fun allHome(p: Int) = (7..25).none { men[p][it] > 0 }
    fun pips(p: Int) = (1..25).sumOf { it * men[p][it] }

    /** Joue sans vérifier. Renvoie true si un pion adverse est touché. */
    fun move(p: Int, from: Int, die: Int): Boolean {
        val to = maxOf(0, from - die)
        men[p][from]--
        men[p][to]++
        if (to == 0 || men[1 - p][25 - to] != 1) return false
        men[1 - p][25 - to] = 0
        men[1 - p][25]++
        return true
    }

    fun after(p: Int, from: Int, die: Int) = copy().also { it.move(p, from, die) }

    override fun equals(other: Any?) = other is Position && men.indices.all { men[it].contentEquals(other.men[it]) }
    override fun hashCode() = men.sumOf { it.contentHashCode() }

    companion object {
        fun start() = Position(List(2) { IntArray(26).also { it[24] = 2; it[13] = 5; it[8] = 3; it[6] = 5 } })
    }
}

/** Un pas : un pion avance d'un dé. */
data class Step(val from: Int, val die: Int) {
    val to get() = maxOf(0, from - die)
}

object Moves {
    /** Pas permis avec un dé donné, sans regarder l'obligation de jouer les deux. */
    private fun single(pos: Position, p: Int, die: Int): List<Step> {
        val men = pos.men[p]
        if (men[25] > 0) return if (pos.open(p, 25 - die)) listOf(Step(25, die)) else emptyList()
        val home = pos.allHome(p)
        val top = if (home) (6 downTo 1).firstOrNull { men[it] > 0 } ?: 0 else 0
        return (24 downTo 1).filter { x ->
            men[x] > 0 && when {
                x > die -> pos.open(p, x - die)
                !home -> false
                x == die -> true
                else -> x == top // Un dé trop grand sort seulement le pion le plus éloigné.
            }
        }.map { Step(it, die) }
    }

    /** Nombre maximal de dés jouables. */
    private fun most(pos: Position, p: Int, dice: List<Int>, seen: HashMap<Pair<Position, List<Int>>, Int>): Int {
        if (dice.isEmpty()) return 0
        return seen.getOrPut(pos to dice) {
            var best = 0
            for (die in dice.distinct()) for (s in single(pos, p, die)) {
                best = maxOf(best, 1 + most(pos.after(p, s.from, die), p, dice - die, seen))
                if (best == dice.size) return@getOrPut best
            }
            best
        }
    }

    /**
     * Les pas permis maintenant. Il faut jouer autant de dés que possible ; si un seul des deux peut être joué,
     * c'est le plus grand.
     */
    fun legal(pos: Position, p: Int, dice: List<Int>): List<Step> {
        val seen = HashMap<Pair<Position, List<Int>>, Int>()
        val most = most(pos, p, dice, seen)
        if (most == 0) return emptyList()
        val steps = dice.distinct().flatMap { die -> single(pos, p, die).filter { 1 + most(pos.after(p, it.from, die), p, dice - die, seen) == most } }
        if (most == 1 && dice.distinct().size == 2) {
            val big = steps.filter { it.die == dice.max() }
            if (big.isNotEmpty()) return big
        }
        return steps
    }

    /** Arrivées possibles du pion posé en [from], en un ou plusieurs dés, avec le chemin pour y aller. */
    fun targets(pos: Position, p: Int, dice: List<Int>, from: Int): Map<Int, List<Step>> {
        val out = LinkedHashMap<Int, List<Step>>()
        fun walk(at: Position, left: List<Int>, x: Int, path: List<Step>) {
            for (s in legal(at, p, left).filter { it.from == x }.sortedByDescending { it.die }) {
                val way = path + s
                val old = out[s.to]
                if (old == null || way.size < old.size) out[s.to] = way
                if (s.to > 0) walk(at.after(p, s.from, s.die), left - s.die, s.to, way)
            }
        }
        walk(pos, dice, from, emptyList())
        return out
    }

    /** Toutes les positions finales possibles, chacune avec les pas qui y mènent. */
    fun all(pos: Position, p: Int, dice: List<Int>): Map<Position, List<Step>> {
        val out = LinkedHashMap<Position, List<Step>>()
        val seen = HashSet<Pair<Position, List<Int>>>()
        fun walk(at: Position, left: List<Int>, path: List<Step>) {
            if (!seen.add(at to left)) return
            val steps = legal(at, p, left)
            if (steps.isEmpty()) out.putIfAbsent(at, path)
            for (s in steps) walk(at.after(p, s.from, s.die), left - s.die, path + s)
        }
        walk(pos, dice, emptyList())
        return out
    }
}
