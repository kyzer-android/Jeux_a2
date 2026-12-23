package com.kyzer.jeuxa2.ramicube

/**
 * Cherche la meilleure façon de tout ranger : toutes les tuiles de la table, plus le plus possible de tuiles du chevalet,
 * en combinaisons valables. Exact, y compris avec les jokers.
 *
 * On avance numéro par numéro, puis couleur par couleur. Tout ce qu'il faut retenir tient en peu de choses : la longueur
 * des suites encore ouvertes dans chaque couleur (deux au plus, et une longueur de 3 suffit), les jokers déjà employés,
 * et combien de tuiles du numéro en cours vont dans des groupes. Deux chemins qui arrivent au même point se valent :
 * on ne garde que le meilleur, ce qui évite l'explosion du nombre de cas.
 */
object Solver {
    /** [sets] : les combinaisons trouvées. [used] : les tuiles du chevalet qu'elles emploient. */
    class Plan(val sets: List<List<Int>>, val used: List<Int>)

    /** Ce que l'on préfère : poser beaucoup de tuiles, ou atteindre un grand total (première pose). */
    enum class Goal { TILES, VALUE }

    /** Un pas : pour une couleur et un numéro, tuiles réelles vers des suites et des groupes, jokers vers des suites. */
    private class Step(
        val previous: Step?, val score: Int, val number: Int, val color: Int,
        val runs: Int, val groups: Int, val jokers: Int,
        /** Jokers placés dans les groupes du numéro ; renseigné au dernier pas de chaque numéro. */
        val groupJokers: Int, val groupCount: Int,
    )

    fun solve(table: List<Int>, rack: List<Int>, goal: Goal): Plan? {
        val must = Array(4) { IntArray(14) }
        val may = Array(4) { IntArray(14) }
        for (t in table) if (!t.isJoker) must[t.color][t.number]++
        for (t in rack) if (!t.isJoker) may[t.color][t.number]++
        val tableJokers = table.count { it.isJoker }
        val jokers = tableJokers + rack.count { it.isJoker }

        var states = HashMap<Int, Step?>().apply { put(0, null) }
        for (number in 1..13) {
            for (color in 0..3) {
                val next = HashMap<Int, Step?>(states.size * 2)
                for ((key, step) in states) spread(key, step, number, color, must[color][number], may[color][number], jokers, goal, next)
                if (next.isEmpty()) return null
                states = next
            }
            // Fin du numéro : les tuiles mises de côté doivent former un ou deux groupes de 3 ou 4 couleurs.
            val next = HashMap<Int, Step?>(states.size)
            for ((key, step) in states) {
                val total = key shr GROUP_SHIFT and 15
                val most = key shr MOST_SHIFT and 3
                val used = key shr JOKER_SHIFT and 3
                val base = key and (1 shl JOKER_SHIFT) - 1
                if (total == 0) keep(next, base or (used shl JOKER_SHIFT), step) else for (count in maxOf(1, most)..2) {
                    for (extra in 0..jokers - used) {
                        val size = total + extra
                        // Chaque joker prend la place d'une couleur absente : un groupe n'a jamais plus de 4 tuiles.
                        if (size < 3 * count || size > 4 * count) continue
                        val score = score(step) + if (goal == Goal.VALUE) extra * number else 0
                        keep(next, base or (used + extra shl JOKER_SHIFT), Step(step, score, number, -1, 0, 0, 0, extra, count))
                    }
                }
            }
            states = next
        }

        // À la fin, aucune suite trop courte, et les jokers de la table sont restés sur la table.
        val best = states.entries.filter { (key, _) ->
            (0..3).all { c -> lengths(key, c).let { (a, b) -> (a == 0 || a == 3) && (b == 0 || b == 3) } } && (key shr JOKER_SHIFT and 3) >= tableJokers
        }.maxByOrNull { (key, step) ->
            val spent = (key shr JOKER_SHIFT and 3) - tableJokers
            // Un joker vaut mieux gardé, sauf s'il sert à gagner ou à ouvrir.
            when (goal) {
                Goal.VALUE -> score(step) * 10 - spent
                Goal.TILES -> if (tiles(step) + (key shr JOKER_SHIFT and 3) == table.size + rack.size) Int.MAX_VALUE else score(step) - spent * 250
            }
        } ?: return null
        return rebuild(best.value, table, rack)
    }

    private fun score(step: Step?) = step?.score ?: 0

    private fun tiles(step: Step?): Int {
        var n = 0
        var s = step
        while (s != null) {
            n += s.runs + s.groups
            s = s.previous
        }
        return n
    }

    private const val JOKER_SHIFT = 16
    private const val GROUP_SHIFT = 18
    private const val MOST_SHIFT = 22

    /** Longueurs des deux suites ouvertes d'une couleur, la plus longue d'abord. */
    private fun lengths(key: Int, color: Int): Pair<Int, Int> = (key shr color * 4 and 3) to (key shr color * 4 + 2 and 3)

    private fun keep(into: HashMap<Int, Step?>, key: Int, step: Step?) {
        if (!into.containsKey(key) || score(step) > score(into[key])) into[key] = step
    }

    private fun spread(
        key: Int, step: Step?, number: Int, color: Int, must: Int, may: Int, jokers: Int, goal: Goal, into: HashMap<Int, Step?>,
    ) {
        val (a, b) = lengths(key, color)
        val used = key shr JOKER_SHIFT and 3
        val total = key shr GROUP_SHIFT and 15
        val most = key shr MOST_SHIFT and 3
        for (real in must..must + may) for (groups in 0..real) for (extra in 0..jokers - used) {
            val runs = real - groups
            val after = extend(a, b, runs + extra)
            if (after < 0) continue
            val placed = real - must
            val score = score(step) + if (goal == Goal.VALUE) (placed + extra) * number else placed * (100 + number)
            val lens = key and (15 shl color * 4).inv() and (1 shl JOKER_SHIFT) - 1 or (after shl color * 4)
            val state = lens or (used + extra shl JOKER_SHIFT) or (total + groups shl GROUP_SHIFT) or (maxOf(most, groups) shl MOST_SHIFT)
            // La grande majorité des chemins est moins bonne qu'un chemin déjà connu : on évite de créer l'étape.
            if (into.containsKey(state) && score(into[state]) >= score) continue
            into[state] = Step(step, score, number, color, runs, groups, extra, 0, 0)
        }
    }

    /** Prolonge les suites ouvertes [a] >= [b] avec [count] tuiles ; renvoie les nouvelles longueurs, ou -1 si une suite trop courte s'arrête. */
    private fun extend(a: Int, b: Int, count: Int): Int {
        fun stops(length: Int) = length == 0 || length == 3
        fun grow(length: Int) = minOf(length + 1, 3)
        fun pack(x: Int, y: Int) = maxOf(x, y) or (minOf(x, y) shl 2)
        return when (count) {
            0 -> if (stops(a) && stops(b)) 0 else -1
            // Une suite courte passe avant une suite qui peut s'arrêter.
            1 -> if (stops(b)) pack(if (a == 3 && b == 3) 3 else grow(a), 0) else if (stops(a)) pack(grow(b), 0) else -1
            2 -> pack(grow(a), grow(b))
            else -> -1
        }
    }

    // ---------------------------------------------------------------- Reconstruction

    private fun rebuild(last: Step?, table: List<Int>, rack: List<Int>): Plan {
        val steps = generateSequence(last) { it.previous }.toList().asReversed()
        val stock = (table + rack).groupBy { if (it.isJoker) -1 else it.color * 100 + it.number }.mapValues { it.value.toMutableList() }
        fun take(color: Int, number: Int) = stock.getValue(color * 100 + number).removeAt(0)
        fun joker() = stock.getValue(-1).removeAt(0)

        val sets = mutableListOf<List<Int>>()
        val open = List(4) { mutableListOf<MutableList<Int>>() }
        val grouped = mutableListOf<Int>()
        for (s in steps) {
            if (s.color < 0) {
                // Les doubles d'une couleur vont dans des groupes différents, les jokers complètent les plus petits.
                val groups = List(s.groupCount) { mutableListOf<Int>() }
                grouped.groupBy { it.color }.values.sortedByDescending { it.size }.forEach { same ->
                    val order = groups.sortedBy { it.size }
                    same.forEachIndexed { i, t -> order[i] += t }
                }
                repeat(s.groupJokers) { groups.minByOrNull { it.size }!! += joker() }
                sets += groups
                grouped.clear()
                continue
            }
            repeat(s.groups) { grouped += take(s.color, s.number) }
            val fresh = List(s.runs) { take(s.color, s.number) } + List(s.jokers) { joker() }
            val lines = open[s.color]
            // Même choix que extend() : les suites courtes d'abord, puis les plus longues.
            val order = if (fresh.size == 1) lines.sortedBy { if (it.size < 3) 0 else 1 } else lines.toList()
            val kept = mutableListOf<MutableList<Int>>()
            fresh.forEachIndexed { i, t -> kept += (order.getOrNull(i) ?: mutableListOf()).apply { add(t) } }
            sets += lines.filter { l -> kept.none { it === l } }
            lines.clear()
            lines += kept
        }
        open.forEach { sets += it }
        val done = sets.filter { it.isNotEmpty() }
        return Plan(done.map { Sets.read(it)?.tiles ?: it }, done.flatten().filter { it in rack })
    }
}
