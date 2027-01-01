package com.kyzer.jeuxa2.scene

import com.kyzer.jeuxa2.core.Common
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Stage
import com.kyzer.jeuxa2.core.action
import org.json.JSONObject
import kotlin.math.hypot

/*
 * Description d'une table, sans rien d'Android : où est chaque carte ou pion, ce qu'on peut toucher, ce qui est écrit.
 * Chaque jeu ne fait que décrire sa table ; ui/SceneTable.kt la dessine et l'anime, pareil pour tous.
 * Toutes les positions sont sur la scène de 844 x 390.
 */

const val SCENE_W = 844f
const val SCENE_H = 390f

data class Pt(val x: Float, val y: Float)

/** Images 3D des pions, rendues avec les plateaux. */
enum class Art { NOIR, BLANC, IVOIRE, BORDEAUX, GRAINE1, GRAINE2, GRAINE3, FICHE_BLEUE, FICHE_ROUGE, DE1, DE2, DE3, DE4, DE5, DE6 }

/** Fonds de table. */
enum class Backdrop { AWALE, OTHELLO, BACKGAMMON, JAIPUR, SKIPBO, PHASE10, CRIBBAGE }

/** Ce qu'on dessine à une place donnée. [ratio] = hauteur / largeur. */
sealed interface Look {
    val ratio: Float get() = CARD

    data class Playing(val card: Int) : Look

    /** Dos de carte ; [tint] choisit la couleur du jeu. */
    data class Back(val tint: Backdrop) : Look
    
    /** Carte de 1 à 12, ou joker ; un joker posé montre la valeur qu'il prend. */
    data class Number(val value: Int, val joker: Boolean = false) : Look
    data class Phase(val card: Int) : Look
    data class Ware(val kind: Int) : Look

    /** Jeton de marchandise : sa valeur et l'épaisseur de la pile. */
    data class Token(val kind: Int, val value: Int, val left: Int) : Look {
        override val ratio get() = 1f
    }

    /** Jeton de bonus : pour combien de cartes, et ce qu'il rapporte. */
    data class Bonus(val title: String, val gain: String, val left: Int) : Look {
        override val ratio get() = 1f
    }
    data class Piece(val art: Art) : Look {
        override val ratio get() = if (art == Art.FICHE_BLEUE || art == Art.FICHE_ROUGE) 1.9f else 1f
    }

    /** Videau du backgammon. */
    data class Cube(val value: Int) : Look {
        override val ratio get() = 1f
    }

    companion object {
        const val CARD = 1.417f
    }
}

/** D'où arrive un objet qui apparaît : place, largeur. */
data class From(val x: Float, val y: Float, val w: Float)

/**
 * Un objet de la table. [key] l'identifie d'un état à l'autre : s'il change de place, il y glisse ; s'il change de face,
 * il se retourne. [x] et [y] sont le centre.
 */
data class Sprite(
    val key: String,
    val look: Look,
    val x: Float,
    val y: Float,
    val w: Float,
    val tilt: Float = 0f,
    val z: Int = 0,
    /** Couleur du contour, ou 0. */
    val edge: Long = 0,
    val dim: Boolean = false,
    /** À moitié utilisé : seule la moitié droite est estompée. */
    val half: Boolean = false,
    val alpha: Float = 1f,
    /** Attente avant de bouger, en ms. */
    val delay: Int = 0,
    val from: From? = null,
    /** Touchable. */
    val tap: Boolean = false,
    /** Déplaçable avec le doigt. */
    val drag: Boolean = false,
    /** Peut entrer dans ma main : le doigt la tient à la taille d'une carte de la main. */
    val hold: Boolean = false,
    /** Petite pastille en bas à gauche : le numéro que prend un joker. */
    val tag: String = "",
) {
    val h get() = w * look.ratio
    fun covers(p: Pt, margin: Float) = kotlin.math.abs(p.x - x) <= w / 2 + margin && kotlin.math.abs(p.y - y) <= h / 2 + margin
}

/** Une zone touchable ou qui reçoit ce qu'on y lâche. */
data class Zone(val id: String, val x: Float, val y: Float, val w: Float, val h: Float, val tap: Boolean = true) {
    fun covers(p: Pt) = p.x in x..x + w && p.y in y..y + h
    fun away(p: Pt) = hypot(maxOf(x - p.x, p.x - x - w, 0f), maxOf(y - p.y, p.y - y - h, 0f))
}

/** Ce qui est dessiné sous ou sur les objets, sans bouger. [over] : par-dessus. */
sealed interface Mark {
    val over: Boolean

    data class Text(val text: String, val x: Float, val y: Float, val size: Float, val color: Long = 0xFFFFFFFF, val left: Boolean = false, override val over: Boolean = false) : Mark

    /** Texte dans une pastille. */
    data class Chip(val text: String, val x: Float, val y: Float, val size: Float = 12f, val color: Long = Ink.NUIT, override val over: Boolean = true) : Mark
    data class Ring(val x: Float, val y: Float, val rx: Float, val ry: Float, val color: Long, val fill: Boolean = false, val thin: Boolean = false, override val over: Boolean = false) : Mark

    /** Contour lumineux d'un rectangle. */
    data class Halo(val x: Float, val y: Float, val w: Float, val h: Float, val color: Long, override val over: Boolean = false) : Mark

    /** Place vide, en pointillés. */
    data class Spot(val x: Float, val y: Float, val w: Float, val h: Float, val text: String = "", override val over: Boolean = false) : Mark

    /** Casier où l'on pose des cartes : son titre en étiquette, [ok] s'il est complet, [hot] si la carte choisie y va. */
    data class Tray(val x: Float, val y: Float, val w: Float, val h: Float, val title: String, val ok: Boolean = false, val hot: Boolean = false, override val over: Boolean = false) : Mark
    data class Panel(val x: Float, val y: Float, val w: Float, val h: Float, override val over: Boolean = false) : Mark
    data class Dot(val x: Float, val y: Float, val r: Float, override val over: Boolean = false) : Mark

    /** Chemin en pointillés. */
    data class Trail(val points: List<Pt>, override val over: Boolean = true) : Mark

    /** Barre de partage verticale entre noirs et blancs : [part] pour le haut, en noir si [dark]. */
    data class Share(val x: Float, val y: Float, val h: Float, val part: Float, val dark: Boolean, override val over: Boolean = false) : Mark

    /** Compteur rond, avec un arc rempli à [part]. */
    data class Dial(val x: Float, val y: Float, val r: Float, val text: String, val below: String, val part: Float, override val over: Boolean = false) : Mark

    /** Étapes numérotées : [done] cochées, puis celle en cours. */
    data class Steps(val x: Float, val y: Float, val gap: Float, val labels: List<String>, val done: Int, override val over: Boolean = false) : Mark
}

object Ink {
    const val NUIT = 0xFF0C2A47
    const val OR = 0xFFFFC04A
    const val AMBRE = 0xFFFFB24A
    const val ORANGE = 0xFFD98200
    const val VERT = 0xFF3FE0A8
    const val SAPIN = 0xFF0B7A5A
    const val ROSE = 0xFFFF5FA2
    const val FUCHSIA = 0xFFD42A78
    const val CYAN = 0xFF1FE6FF
    const val BLEU = 0xFF1273C4
    const val ROUGE = 0xFFC4213A
    const val MIEL = 0xFFFFD98A
    const val CIEL = 0xFFCFE3F5
}

enum class Shade { FEU, EMERAUDE, ROSE, AZUR }

/** Grand bouton d'action. */
data class Act(val id: String, val label: String, val shade: Shade, val detail: String? = null, val on: Boolean = true)

/** Plaque d'un joueur. */
data class Seat(val score: Int, val unit: String, val sub: String, val active: Boolean, val icon: Look? = null)

/** Une ligne du bilan de fin de manche. */
data class EndLine(val label: String, val looks: List<Look>, val detail: String, val value: String)

/** Bilan de fin de manche. [winner] : 1 gagné, -1 perdu, 0 ni l'un ni l'autre. */
data class End(val title: String, val lines: List<EndLine>, val gain: String, val summary: String, val winner: Int, val over: Boolean, val waiting: Boolean, val delay: Int = 1600)

enum class Cue { NONE, CARD, KNOCK, TICK }

/** Tout ce que l'écran doit montrer. */
data class Table(
    val backdrop: Backdrop,
    val sprites: List<Sprite>,
    val marks: List<Mark>,
    val zones: List<Zone>,
    val opp: Seat,
    val me: Seat,
    val prompt: String,
    val note: String?,
    val acts: List<Act>,
    /** Ma main, dans un jeu de cartes. */
    val hand: Hand? = null,
    /** Je peux préparer mon coup pendant le tour de l'autre. */
    val free: Boolean = false,
    /** Petits boutons, sous Menu. */
    val tools: List<Act> = emptyList(),
    /** Annonce en grand, qui passe. */
    val banner: String? = null,
    val cue: Cue = Cue.CARD,
    val end: End? = null,
    /** Durée de la distribution : rien n'est touchable avant. */
    val intro: Int = 0,
) {
    /** Ce qui est sous le doigt : l'objet du dessus, puis une zone. Viser un peu à côté marche aussi. */
    fun hit(p: Pt, dragOnly: Boolean = false): String? {
        val able = sprites.filter { if (dragOnly) it.drag else it.tap || it.drag }
        able.filter { it.covers(p, 0f) }.maxByOrNull { it.z }?.let { return it.key }
        if (!dragOnly) zones.firstOrNull { it.tap && it.covers(p) }?.let { return it.id }
        return able.filter { it.covers(p, 12f) }.minByOrNull { hypot(p.x - it.x, p.y - it.y) }?.key
    }

    /** La zone où tombe ce qu'on lâche en [p], ou la plus proche si on a visé un peu à côté. */
    fun drop(p: Pt): String? = (zones.firstOrNull { it.covers(p) } ?: zones.map { it to it.away(p) }.filter { it.second < 26f }.minByOrNull { it.second }?.first)?.id
}

/**
 * Choix en cours du joueur, sur ce téléphone seulement. [ids] : ce qui est sélectionné, oublié à chaque tour.
 * [draft] : les cartes glissées dans chaque casier sans avoir validé, avec le numéro qu'elles y prennent ; gardées toute la manche.
 */
data class Pick(val ids: List<String> = emptyList(), val draft: List<Map<Int, Int>> = emptyList()) {
    fun toggle(id: String) = copy(ids = if (id in ids) ids - id else ids + id)
    fun only(id: String) = copy(ids = if (ids == listOf(id)) emptyList() else listOf(id))
    fun none() = copy(ids = emptyList())
}

/** Suite d'un geste : nouveau choix, et coup à envoyer s'il y en a un. [into] : ce qu'on a lâché entre dans ma main. */
class Next(val pick: Pick, val send: JSONObject? = null, val into: Boolean = false)

/** L'écran d'un jeu : décrit la table, et dit ce que font les gestes. */
interface Layout {
    val def: GameDef

    /** [opponent] : le nom de l'autre joueur. */
    fun table(view: JSONObject, pick: Pick, opponent: String): Table
    fun tap(view: JSONObject, pick: Pick, id: String): Next = Next(pick)

    /** L'objet [id] est lâché sur la zone [zone], [HAND] pour ma main, ou nulle part. */
    fun drop(view: JSONObject, pick: Pick, id: String, zone: String?): Next = Next(pick)
    fun press(view: JSONObject, pick: Pick, act: String): Next = Next(pick)

    /** Deux objets dessinés, pour l'accueil : x et y vont de 0 à 1 dans un carré. */
    val icon: List<Sprite>
}

// ---------------------------------------------------------------- Perspective

/**
 * La caméra des images 3D (outils/decor/plateaux.py) : la même formule place les pions au bon endroit sur le plateau.
 * Le plateau est le plan z = 0 ; x va vers la droite, y vers le fond, z vers le haut.
 */
object Camera {
    private const val DIST = 16.1f
    private const val FOCAL = SCENE_W * 60f / 36f
    private val SIN = kotlin.math.sin(Math.toRadians(21.0)).toFloat()
    private val COS = kotlin.math.cos(Math.toRadians(21.0)).toFloat()

    private fun depth(y: Float, z: Float) = (y + DIST * SIN) * SIN - (z - DIST * COS) * COS

    fun at(x: Float, y: Float, z: Float = 0f): Pt {
        val d = depth(y, z)
        val up = (y + DIST * SIN) * COS + (z - DIST * COS) * SIN
        return Pt(SCENE_W / 2 + FOCAL * x / d, SCENE_H / 2 - FOCAL * up / d)
    }

    /** Taille à l'écran d'une longueur 1 posée en (y, z). */
    fun scale(y: Float, z: Float = 0f) = FOCAL / depth(y, z)

    /** Écrasement vertical d'un cercle posé à plat. */
    const val FLAT = .934f
}

// ---------------------------------------------------------------- Raccourcis communs

internal fun waitingText(c: Common, opponent: String) = when {
    c.stage != Stage.PLAY -> "Fin de la manche"
    c.turn == c.me -> "À toi de jouer"
    else -> "Au tour de $opponent"
}

/** « Tu as pioché » ou « Charlie a pioché », précédé de « Temps écoulé » si le chrono a joué. */
internal fun Common.said(opponent: String, what: String): String {
    val text = if (eventMine) "Tu as $what" else "$opponent a $what"
    return if (event.optBoolean("auto")) "Temps écoulé. $text" else text
}

internal fun send(c: Common, type: String, fill: JSONObject.() -> Unit = {}) = action(type, fill).put("n", c.turnNo)

/** Titre et score d'une fin de partie en manches. */
internal fun Common.matchTitle(opponent: String): String? =
    if (stage != Stage.MATCH_OVER) null else if (scores[me] > scores[opp]) "Tu gagnes la partie !" else "$opponent gagne la partie"

internal fun Common.won(): Int = result?.getInt("winner")?.let { if (it < 0) 0 else if (it == me) 1 else -1 } ?: 0
internal fun plural(n: Int, one: String, many: String = one + "s") = if (n > 1) "$n $many" else "$n $one"

/** Largeur d'écart entre [n] cartes de largeur [w] pour tenir dans [room]. */
internal fun step(n: Int, w: Float, room: Float, wish: Float) = if (n < 2) 0f else minOf(wish, (room - w) / (n - 1))
