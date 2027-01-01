package com.kyzer.jeuxa2.net

sealed interface OnlineState {
    data object Off : OnlineState
    data object Connecting : OnlineState

    /** [push] : le serveur sait alerter un téléphone dont l'app est fermée. */
    data class Connected(val push: Boolean, /** Le serveur sait relier un appel audio. */ val voice: Boolean) : OnlineState
    data class Refused(val why: String) : OnlineState
}

data class OnlinePlayer(val peer: Peer, val online: Boolean, val playing: Boolean, val reachable: Boolean)

/** Le bot, un joueur comme un autre. */
val ROBI = Peer("bot", "Robi", "robot")

/** Ce qu'on sait d'un joueur, et donc si on peut l'inviter. */
enum class Presence(val open: Boolean) {
    BOT(true), ONLINE(true),

    /** Trouvé sur le Wi-Fi, quand le serveur n'est pas joignable. */
    NEAR(true),

    /** App fermée, mais le serveur peut l'alerter. */
    ALERT(true),
    PLAYING(false), CLOSED(false),

    /** Déjà vu, mais le serveur ne répond pas (ou pas encore). */
    UNKNOWN(false),
}

/** Un joueur de l'accueil. [ongoing] : les jeux à reprendre avec lui, le dernier joué d'abord. */
data class Opponent(val peer: Peer, val presence: Presence, val ongoing: List<String> = emptyList())

/**
 * Les joueurs à montrer à l'accueil, bot compris : ceux du serveur, ou les derniers connus s'il ne répond pas, et ceux du Wi-Fi.
 * [ongoing] donne les jeux en cours par identifiant de joueur.
 */
fun roster(online: List<OnlinePlayer>, known: List<Peer>, near: List<LanPlayer>, ongoing: Map<String, List<String>>): List<Opponent> {
    val remote = if (online.isEmpty()) known.map { it to Presence.UNKNOWN } else online.map {
        it.peer to when {
            it.playing -> Presence.PLAYING
            it.online -> Presence.ONLINE
            it.reachable -> Presence.ALERT
            else -> Presence.CLOSED
        }
    }
    val around = near.associateBy { it.peer.id }
    val all = remote.map { (peer, presence) ->
        if (peer.id in around && presence != Presence.ONLINE && presence != Presence.PLAYING) around.getValue(peer.id).peer to Presence.NEAR else peer to presence
    } + near.filter { n -> remote.none { it.first.id == n.peer.id } }.map { it.peer to Presence.NEAR }
    // Le bot passe après ceux qu'on peut inviter, et avant ceux qu'on ne peut pas joindre.
    val (closed, others) = all.distinctBy { it.first.id }.partition { it.second == Presence.CLOSED }
    return (others.sortedBy { RANK.indexOf(it.second) } + (ROBI to Presence.BOT) + closed)
        .map { (peer, presence) -> Opponent(peer, presence, ongoing[peer.id].orEmpty()) }
}

private val RANK = listOf(Presence.ONLINE, Presence.NEAR, Presence.PLAYING, Presence.ALERT, Presence.UNKNOWN)
