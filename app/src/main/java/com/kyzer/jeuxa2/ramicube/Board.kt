package com.kyzer.jeuxa2.ramicube

/** La table : des rangées de combinaisons. Les deux téléphones montrent la même disposition. */
typealias Rows = List<List<List<Int>>>

val Rows.sets: List<List<Int>> get() = flatten()
val Rows.tiles: List<Int> get() = flatten().flatten()

/** Une taille d'affichage : nombre de rangées, et largeur d'une rangée comptée en tuiles. */
data class Zoom(val rows: Int, val columns: Float)

/** Disposition des combinaisons sur la table. Pur calcul, partagé par l'hôte et les écrans. */
object Board {
    /** De la plus grande à la plus petite. Les tuiles rapetissent quand la table se remplit. */
    val ZOOMS = listOf(Zoom(4, 14.4f), Zoom(5, 17.8f), Zoom(6, 22f), Zoom(7, 26.5f), Zoom(8, 31.3f))

    /** Espace entre deux combinaisons, en tuiles. */
    const val GAP = .7f

    fun width(row: List<List<Int>>) = row.sumOf { it.size } + GAP * (row.size - 1).coerceAtLeast(0)

    /**
     * Fait tenir la table à l'écran, avec des tuiles aussi grandes que possible et en bougeant le moins possible :
     * seules la fin d'une rangée trop longue et les rangées en trop changent de place.
     */
    fun fit(rows: Rows): Pair<Rows, Zoom> {
        for (zoom in ZOOMS) reflow(rows, zoom)?.let { return it to zoom }
        // Impossible avec 106 tuiles, mais mieux vaut une rangée qui dépasse qu'un plantage.
        return rows to ZOOMS.last()
    }

    private fun reflow(rows: Rows, zoom: Zoom): Rows? {
        val out = rows.map { row -> row.filter { it.isNotEmpty() }.toMutableList() }.toMutableList()
        fun room(set: List<Int>, except: Int) = out.indices.firstOrNull { it != except && width(out[it] + listOf(set)) <= zoom.columns }
        var r = 0
        while (r < out.size) {
            while (width(out[r]) > zoom.columns) {
                if (out[r].size == 1) return null
                val moved = out[r].removeAt(out[r].lastIndex)
                val free = room(moved, r)
                if (free != null) out[free] += moved else out += mutableListOf(moved)
            }
            r++
        }
        // Les rangées vides du bas ne servent à rien ; celles du milieu gardent leur place pour que rien ne saute.
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.lastIndex)
        while (out.size > zoom.rows) {
            val empty = out.indexOfFirst { it.isEmpty() }
            if (empty >= 0) {
                out.removeAt(empty)
                continue
            }
            val last = out.removeAt(out.lastIndex)
            for (set in last) out[room(set, -1) ?: return null] += set
        }
        return out
    }

    /** Resserre les rangées à la fin d'un tour. */
    fun compact(rows: Rows): Rows = fit(rows.map { row -> row.filter { it.isNotEmpty() } }.filter { it.isNotEmpty() }).first

    private fun without(rows: Rows, tile: Int): Rows = rows.map { row -> row.map { it - tile } }

    /** Retire [tile] de la table. Prise au milieu d'une suite, elle la coupe en deux. */
    fun take(rows: Rows, tile: Int): Rows = cut(without(rows, tile), rows, tile)

    /** Déplace [tile] vers la combinaison [set] de la rangée [row]. Les places sont celles de [rows], avant le coup. */
    fun move(rows: Rows, tile: Int, row: Int, set: Int, at: Int): Rows {
        val from = rows.getOrNull(row)?.getOrNull(set)?.indexOf(tile) ?: -1
        return cut(insert(without(rows, tile), tile, row, set, if (from in 0 until at) at - 1 else at), rows, tile)
    }

    /** Déplace [tile], ou la combinaison [tiles] qui la suit, à part dans la rangée [row] avant la combinaison [index]. */
    fun moveApart(rows: Rows, tile: Int, tiles: List<Int>, row: Int, index: Int): Rows = cut(add(without(rows, tile), tiles, row, index), rows, tile)

    /** Coupe dans [next] la suite que [tile] a quittée. Sans effet si la tuile y est revenue : on ne retrouve plus ce reste. */
    private fun cut(next: Rows, before: Rows, tile: Int): Rows {
        val old = before.sets.firstOrNull { tile in it } ?: return next
        val parts = Sets.cut(old, tile) ?: return next
        val rest = old - tile
        return next.map { row -> row.flatMap { if (it == rest) parts else listOf(it) } }
    }

    /** Pose [tile] dans la combinaison [set] de la rangée [row], à la place [at]. Coupe une suite en deux si c'est le but du coup. */
    fun insert(rows: Rows, tile: Int, row: Int, set: Int, at: Int): Rows = rows.mapIndexed { r, line ->
        if (r != row || set !in line.indices) line else {
            val grown = line[set].toMutableList().apply { add(at.coerceIn(0, size), tile) }
            val split = if (Sets.valid(grown)) null else Sets.split(grown, tile)
            if (split != null) line.take(set) + split + line.drop(set + 1) else bridge(line, set, grown)
        }
    }

    /** Si la tuile ajoutée comble le trou entre deux morceaux voisins dont l'un ne tient pas seul, ils se recollent. */
    private fun bridge(line: List<List<Int>>, set: Int, grown: List<Int>): List<List<Int>> {
        for (near in listOf(set - 1, set + 1)) {
            val other = line.getOrNull(near)?.takeIf { it.isNotEmpty() } ?: continue
            if (Sets.valid(grown) && Sets.valid(other)) continue
            val whole = if (near < set) other + grown else grown + other
            if (Sets.read(whole)?.run != true || Sets.valid(whole - (grown - line[set].toSet()).toSet())) continue
            return line.mapIndexedNotNull { s, tiles -> if (s == set) Sets.tidy(whole) else if (s == near) null else tiles }
        }
        return line.mapIndexed { s, tiles -> if (s == set) Sets.tidy(grown) else tiles }
    }

    /**
     * On lâche sur [set] la combinaison [group], tenue par [tile]. Renvoie ce qui y entre : toute la combinaison si elle
     * la prolonge, sinon la seule tuile tenue si elle y a sa place, sinon null.
     */
    fun accepted(set: List<Int>, group: List<Int>, tile: Int): List<Int>? = when {
        Sets.valid(set + group) -> group
        set.size >= 3 && (Sets.valid(set + tile) || Sets.split(set + tile, tile) != null) -> listOf(tile)
        else -> null
    }

    /** Ajoute plusieurs tuiles d'un coup à la combinaison [set] de la rangée [row]. */
    fun join(rows: Rows, tiles: List<Int>, row: Int, set: Int): Rows = rows.mapIndexed { r, line ->
        if (r != row) line else line.mapIndexed { s, old -> if (s != set) old else Sets.tidy(old + tiles) }
    }

    /** Pose des tuiles à part, dans la rangée [row] avant la combinaison [index]. */
    fun add(rows: Rows, tiles: List<Int>, row: Int, index: Int): Rows {
        if (row >= rows.size) return rows + listOf(listOf(tiles))
        return rows.mapIndexed { r, line -> if (r != row) line else line.toMutableList().apply { add(index.coerceIn(0, size), tiles) } }
    }

    /** Pose des tuiles à part, là où il reste de la place. */
    fun addAnywhere(rows: Rows, tiles: List<Int>): Rows {
        val zoom = fit(rows).second
        val r = rows.indices.firstOrNull { width(rows[it].filter { s -> s.isNotEmpty() } + listOf(tiles)) <= zoom.columns } ?: rows.size
        return add(rows, tiles, r, Int.MAX_VALUE)
    }
}

/** Le tour du joueur est-il jouable tel quel ? Sinon, pourquoi. */
sealed interface Verdict {
    data object Fine : Verdict

    /** Rien n'a été posé : il faut poser ou piocher. */
    data object Nothing : Verdict
    data class Wrong(val why: String) : Verdict
}

object Referee {
    /** La table proposée ne contient-elle que les tuiles d'avant et des tuiles de ce chevalet, sans rien perdre ni doubler ? */
    fun honest(start: Rows, rack: List<Int>, draft: Rows): Boolean {
        val tiles = draft.tiles
        val before = start.tiles.toSet()
        return tiles.size == tiles.toSet().size && tiles.toSet().containsAll(before) && rack.containsAll(tiles.filter { it !in before })
    }

    /** [start] : la table au début du tour. [opened] : ce joueur a déjà fait sa première pose. */
    fun check(start: Rows, rack: List<Int>, opened: Boolean, draft: Rows): Verdict {
        if (!honest(start, rack, draft)) return Verdict.Wrong("Ces tuiles ne sont pas à toi.")
        val before = start.tiles.toSet()
        val placed = draft.tiles.filter { it !in before }
        val sets = draft.sets.filter { it.isNotEmpty() }
        if (placed.isEmpty()) return if (sets.all(Sets::valid)) Verdict.Nothing else Verdict.Wrong("La table n'est pas en ordre.")
        val wrong = sets.count { !Sets.valid(it) }
        if (wrong > 0) return Verdict.Wrong(if (wrong == 1) "Une combinaison n'est pas valable." else "$wrong combinaisons ne sont pas valables.")
        if (!opened) {
            val old = start.sets.map { it.toSet() }.toSet()
            val mine = sets.filter { it.toSet() !in old }
            if (mine.any { set -> set.any { it in before } }) return Verdict.Wrong("Première pose : seulement avec tes tuiles.")
            val points = mine.sumOf { Sets.read(it)!!.value }
            if (points < RamiRules.OPENING) return Verdict.Wrong("Première pose : $points points sur ${RamiRules.OPENING}.")
        }
        return Verdict.Fine
    }
}
