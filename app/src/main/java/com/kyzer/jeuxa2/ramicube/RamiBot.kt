package com.kyzer.jeuxa2.ramicube

import com.kyzer.jeuxa2.core.Bot
import org.json.JSONObject

/**
 * Adversaire du Ramicube. Il joue à partir de sa vue, donc sans connaître le chevalet du joueur ni la pioche,
 * mais il sait réarranger toute la table quand cela lui permet de poser plus de tuiles.
 */
object RamiBot : Bot {
    override fun play(view: JSONObject): JSONObject? {
        val v = RamiView.from(view)
        if (v.phase != RamiPhase.PLAY) return if (v.me in v.ready) null else JSONObject().put("t", "ready")
        if (!v.myTurn) return null
        val rows = move(v.table, v.rack, v.iOpened) ?: return JSONObject().put("t", "draw").put("n", v.turnNo)
        return JSONObject().put("t", "commit").put("n", v.turnNo).put("table", rows.json())
    }

    /** La table après son coup, ou null s'il préfère piocher. */
    fun move(table: Rows, rack: List<Int>, opened: Boolean): Rows? {
        // Première pose : le plus gros total possible avec son seul chevalet.
        if (!opened) {
            val plan = Solver.solve(emptyList(), rack, Solver.Goal.VALUE) ?: return null
            if (plan.sets.sumOf { Sets.read(it)?.value ?: 0 } < RamiRules.OPENING) return null
            return place(table, plan.sets)
        }
        // On ne dérange la table que si cela fait poser plus de tuiles.
        val simple = simple(table, rack)
        val plan = Solver.solve(table.tiles, rack, Solver.Goal.TILES)
        val gain = simple.tiles.size - table.tiles.size
        if (plan != null && plan.used.size > gain) return rearrange(table, plan.sets)
        return simple.takeIf { gain > 0 }
    }

    /** Combinaisons de son chevalet, puis tuiles ajoutées une à une à la table, sans rien déplacer. */
    private fun simple(table: Rows, rack: List<Int>): Rows {
        val own = Solver.solve(emptyList(), rack, Solver.Goal.TILES)
        var rows = place(table, own?.sets.orEmpty())
        val left = (rack - own?.used.orEmpty().toSet()).filter { !it.isJoker }.toMutableList()
        while (true) {
            val (tile, next) = left.firstNotNullOfOrNull { t -> attach(rows, t)?.let { t to it } } ?: return rows
            left -= tile
            rows = next
        }
    }

    /** La table avec [tile] ajoutée à une combinaison qui l'accepte telle quelle, ou null. */
    fun attach(rows: Rows, tile: Int): Rows? {
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { s, set ->
                val grown = set + tile
                if (set.size >= 3 && (Sets.valid(grown) || Sets.split(grown, tile) != null)) return Board.insert(rows, tile, r, s, set.size)
            }
        }
        return null
    }

    private fun place(table: Rows, sets: List<List<Int>>) = sets.fold(table) { rows, set -> Board.addAnywhere(rows, set) }

    /** Garde en place les combinaisons inchangées, et celles qui n'ont fait que grandir ou maigrir. */
    private fun rearrange(table: Rows, sets: List<List<Int>>): Rows {
        val left = sets.toMutableList()
        fun pick(rule: (List<Int>) -> Boolean) = left.firstOrNull(rule)?.also { left.remove(it) }
        val exact = table.map { row -> row.map { old -> pick { it.toSet() == old.toSet() } } }
        val rows = table.mapIndexed { r, row ->
            row.mapIndexed { s, old -> exact[r][s] ?: pick { new -> new.count { it in old } * 2 > old.size }.orEmpty() }
        }
        return place(rows.map { row -> row.filter { it.isNotEmpty() } }, left)
    }
}
