package com.kyzer.jeuxa2.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parties à deux en cours : une seule par jeu et par couple de joueurs, la même pour les deux.
 *
 * Elle est gardée par le serveur ; chaque téléphone en a une copie pour jouer sans lui. Forme commune aux trois :
 * { uid, game, seats: [joueur 0, joueur 1], rev, at, turnMs, state }. « rev » augmente à chaque coup.
 * Sans « state », la partie est terminée : on la garde quand même, pour qu'une vieille copie ne la fasse pas revenir.
 */
object Saves {
    /** Vrai si [a] doit remplacer [b] : plus avancée, ou commencée après. Mêmes règles que server/lib/games.js. */
    fun newer(a: JSONObject, b: JSONObject?): Boolean {
        if (b == null) return true
        if (a.optString("uid") == b.optString("uid")) return a.optLong("rev") > b.optLong("rev")
        val (x, y) = a.optLong("at") to b.optLong("at")
        return if (x == y) a.optString("uid") > b.optString("uid") else x > y
    }

    /** La place de ce joueur dans la partie, ou -1. */
    fun seatOf(g: JSONObject, player: String): Int {
        val seats = g.optJSONArray("seats") ?: return -1
        return if (seats.length() != 2) -1 else (0..1).firstOrNull { seats.optString(it) == player } ?: -1
    }

    /** L'autre joueur ; null si ce n'est pas une partie de [me]. */
    fun otherOf(g: JSONObject, me: String): String? {
        val seat = seatOf(g, me)
        if (seat < 0 || g.optString("uid").isEmpty() || g.optString("game").isEmpty()) return null
        return g.getJSONArray("seats").optString(1 - seat).takeIf { it.isNotEmpty() && it != me }
    }

    fun ongoing(g: JSONObject) = g.optJSONObject("state") != null

    /** Ce qu'il faut échanger avec le serveur : les parties à lui envoyer, et celles à lui demander (jeu, autre joueur). */
    data class Exchange(val send: List<JSONObject>, val load: List<Pair<String, String>>)

    fun compare(mine: List<JSONObject>, server: List<JSONObject>, me: String): Exchange {
        fun key(g: JSONObject) = otherOf(g, me)?.let { g.optString("game") to it }
        val here = mine.mapNotNull { g -> key(g)?.let { it to g } }.toMap()
        val there = server.mapNotNull { g -> key(g)?.let { it to g } }.toMap()
        return Exchange(
            send = here.filter { (k, g) -> newer(g, there[k]) }.values.toList(),
            load = there.filter { (k, g) -> newer(g, here[k]) }.keys.toList(),
        )
    }

    /** Une partie d'avant la version 1.121, gardée seulement par celui qui avait invité. [at] : quand elle a été jouée. */
    fun fromOld(old: JSONObject, me: String, at: Long): JSONObject? {
        val guest = old.optString("guestId").ifEmpty { return null }
        val state = old.optJSONObject("state") ?: return null
        val uid = state.optString("match").ifEmpty { return null }
        return JSONObject().put("uid", uid).put("game", old.optString("game")).put("seats", JSONArray(listOf(me, guest)))
            .put("rev", 1).put("at", at).put("turnMs", old.optLong("turnMs")).put("state", state)
    }
}
