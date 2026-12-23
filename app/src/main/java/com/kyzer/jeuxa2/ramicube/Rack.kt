package com.kyzer.jeuxa2.ramicube

/**
 * Le chevalet : deux étages d'emplacements, où le joueur range ses tuiles comme il veut, trous compris.
 * Purement local : l'autre joueur n'en sait rien. Une ligne est la suite des emplacements, étage du haut d'abord.
 */
object Rack {
    const val FLOORS = 2

    /** Emplacements par étage pour [count] tuiles : on garde toujours un peu de place pour ranger. */
    fun columns(count: Int) = maxOf(16, (count + 4) / FLOORS)

    /** La ligne à jour : les tuiles parties laissent un trou, les nouvelles se mettent au premier emplacement libre après les autres. */
    fun sync(line: List<Int?>, tiles: List<Int>): List<Int?> {
        val wanted = tiles.toSet()
        val size = columns(tiles.size) * FLOORS
        val out = line.map { it?.takeIf(wanted::contains) }.toMutableList()
        // Le chevalet s'élargit en douceur : on retire des trous si la ligne est trop longue, on en ajoute sinon.
        while (out.size > size) {
            val hole = out.indexOfLast { it == null }
            if (hole < 0) break
            out.removeAt(hole)
        }
        while (out.size < size) out += null
        for (t in tiles) if (t !in out) {
            val last = out.indexOfLast { it != null }
            val free = (last + 1 until out.size).firstOrNull() ?: out.indexOf(null)
            out[free] = t
        }
        return out
    }

    /** Range [tile] à l'emplacement [slot], en poussant les voisines jusqu'au trou le plus proche. */
    fun place(line: List<Int?>, tile: Int, slot: Int): List<Int?> {
        val out = line.map { it.takeIf { t -> t != tile } }.toMutableList()
        val at = slot.coerceIn(out.indices)
        if (out[at] != null) {
            val right = (at until out.size).firstOrNull { out[it] == null }
            val left = (at downTo 0).firstOrNull { out[it] == null }
            if (right != null && (left == null || right - at <= at - left)) {
                for (i in right downTo at + 1) out[i] = out[i - 1]
            } else if (left != null) {
                for (i in left until at) out[i] = out[i + 1]
            }
        }
        out[at] = tile
        return out
    }

    /** Tri 789 : couleur par couleur, dans l'ordre. Les doubles vont après leur couleur. */
    fun byRuns(tiles: List<Int>): List<Int?> {
        val chunks = mutableListOf<List<Int>>()
        for (color in 0..3) {
            val same = tiles.filter { it.color == color }.sortedBy { it.number }
            val once = same.distinctBy { it.number }
            // Une suite s'arrête quand un numéro manque : chaque morceau est séparé si la place le permet.
            chunks += cut(once) { a, b -> b.number == a.number + 1 }
            chunks += cut(same - once.toSet()) { a, b -> b.number == a.number + 1 }
        }
        return lay(chunks + listOf(tiles.filter { it.isJoker }), tiles.size)
    }

    /** Tri 777 : les mêmes numéros ensemble, dans des couleurs différentes. */
    fun byGroups(tiles: List<Int>): List<Int?> {
        val chunks = tiles.filter { !it.isJoker }.groupBy { it.number }.toSortedMap().values.flatMap { same ->
            val once = same.distinctBy { it.color }.sortedBy { it.color }
            listOf(once, same - once.toSet())
        }
        return lay(chunks + listOf(tiles.filter { it.isJoker }), tiles.size)
    }

    private fun cut(tiles: List<Int>, follows: (Int, Int) -> Boolean): List<List<Int>> {
        val out = mutableListOf<MutableList<Int>>()
        for (t in tiles) if (out.isNotEmpty() && follows(out.last().last(), t)) out.last() += t else out += mutableListOf(t)
        return out
    }

    /** Pose les morceaux avec un trou entre ceux qui comptent, tant qu'il reste de la place, et sans couper un morceau entre deux étages. */
    private fun lay(chunks: List<List<Int>>, count: Int): List<Int?> {
        val columns = columns(count)
        val size = columns * FLOORS
        val parts = chunks.filter { it.isNotEmpty() }
        // Du plus aéré au plus serré.
        for (smallest in listOf(1, 2, 3, Int.MAX_VALUE)) {
            val line = mutableListOf<Int?>()
            for ((i, part) in parts.withIndex()) {
                val apart = i > 0 && (part.size >= smallest || parts[i - 1].size >= smallest)
                if (apart && line.size % columns != 0) line += null
                val room = columns - line.size % columns
                if (smallest != Int.MAX_VALUE && part.size in 3..columns && part.size > room) repeat(room) { line += null }
                line += part
            }
            if (line.size <= size) return line + List(size - line.size) { null }
        }
        return parts.flatten()
    }
}
