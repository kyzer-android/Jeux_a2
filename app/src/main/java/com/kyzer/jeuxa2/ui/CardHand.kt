package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyzer.jeuxa2.scene.CARD_H
import com.kyzer.jeuxa2.scene.CARD_W
import com.kyzer.jeuxa2.scene.ENTER_Y
import com.kyzer.jeuxa2.scene.Fan
import com.kyzer.jeuxa2.scene.HandOrder
import com.kyzer.jeuxa2.scene.LEAVE_Y
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * La main du joueur, la même pour tous les jeux de cartes : les cartes en éventail, les gestes, le contour des combinaisons.
 * Le gin rami (GinTable) et les jeux décrits par une Layout (SceneTable) ne font que dire où une carte peut aller.
 */

internal const val HAND_W = CARD_W
internal const val HAND_H = CARD_H

/** Agrandissement d'une carte tenue par le doigt. */
internal const val HELD_ZOOM = 1.06f

/** Cadre bleu de la carte qu'on vient de piocher. */
internal val FreshEdge = Color(0xFF1FA8FF)

/** Position animée d'une carte de ma main. [at] : son coin haut gauche ; [zoom] : sa taille au départ. */
internal class Pose(start: Offset, faceUp: Boolean, zoom: Float = 1f) {
    val at = Animatable(start, Offset.VectorConverter)
    val flip = Animatable(if (faceUp) 0f else 180f)
    val zoom = Animatable(zoom)

    /** A quitté son point de départ. */
    var dealt by mutableStateOf(false)

    /** Lâchée sur la table : elle attend là la réponse de l'autre téléphone. */
    var parked by mutableStateOf(false)

    /** Lâchée par le doigt : elle rejoint sa place plus vite qu'une carte qui arrive. */
    var brisk = false

    companion object {
        /** Une carte que le doigt vient de lâcher en [at]. */
        fun dropped(at: Offset, parked: Boolean = false) = Pose(at, true, HELD_ZOOM).apply { dealt = true; brisk = true; this.parked = parked }

        /** Une carte déjà en place. */
        fun still(at: Offset) = Pose(at, true).apply { dealt = true }
    }
}

/** Ce que tient le doigt : une carte de ma main ([mine]), le dessus d'une pile, une carte de la table ou un pion. [at] : coin haut gauche. */
internal class Held(val card: Int?, val mine: Boolean, val id: String, start: Offset, val w: Float = HAND_W, val h: Float = HAND_H) {
    var at by mutableStateOf(start)
    val center get() = at + Offset(w / 2, h / 2)
}

/** Quelque chose qui n'est pas dans ma main, sous le doigt. [home] : son coin haut gauche, à la taille où on le tient. */
internal class Loose(val id: String, val home: Offset, val drag: Boolean, val card: Int? = null, val w: Float = HAND_W, val h: Float = HAND_H, val tapId: String? = id)

private fun Offset.toPixels(density: Float) = IntOffset((x * density).roundToInt(), (y * density).roundToInt())

/** Place d'un objet tenu, sur la scène. */
internal fun Modifier.heldAt(h: Held) = offset { h.at.toPixels(density) }.size(h.w.dp, h.h.dp)

/**
 * Une carte de ma main, à la place [index] sur [count]. [base] : sa hauteur dans la pile des calques.
 */
@Composable
internal fun HandCard(
    fan: Fan, index: Int, count: Int, pose: Pose, held: Held?, raised: Boolean, edge: Color?,
    /** La carte est en train d'être distribuée : trajet plus lent et plus régulier. */
    served: Boolean,
    wait: Int = 0, base: Float = 0f, alpha: Float = 1f,
    back: @Composable (Modifier) -> Unit, face: @Composable (Modifier, Color?) -> Unit,
) {
    val slot = fan.slot(index, count)
    val place = Offset(slot.x, slot.y)
    val target = if (raised) place - Offset(0f, 22f) else place
    val angle by animateFloatAsState(if (pose.dealt && held == null) slot.tilt else 0f, label = "inclinaison")

    // Le retournement vit à part : ranger la main pendant qu'une carte arrive ne doit pas l'arrêter à mi-course.
    LaunchedEffect(pose) {
        if (pose.zoom.value != 1f) launch {
            if (wait > 0) delay(wait.toLong())
            pose.zoom.animateTo(1f, tween(300))
        }
        if (pose.flip.value > 0f) {
            delay(wait + if (served) 140L else 0L)
            pose.flip.animateTo(0f, tween(if (served) 260 else 300))
        }
    }
    LaunchedEffect(target, pose, pose.parked) {
        if (pose.parked) return@LaunchedEffect
        if (!pose.dealt) {
            if (wait > 0) delay(wait.toLong())
            pose.dealt = true
            if (served) {
                pose.at.animateTo(target, tween(400))
                return@LaunchedEffect
            }
        }
        val quick = pose.brisk
        pose.brisk = false
        pose.at.animateTo(target, if (quick) spring(.8f, Spring.StiffnessMedium) else spring(.82f, Spring.StiffnessMediumLow))
    }

    val m = Modifier.zIndex(base + if (held != null) 30f else if (pose.dealt) 1f + index * .1f else 12f - index * .1f)
        .offset { (held?.at ?: pose.at.value).toPixels(density) }
        .size(HAND_W.dp, HAND_H.dp)
        .graphicsLayer {
            transformOrigin = TransformOrigin(.5f, 1f)
            rotationZ = angle
            rotationY = pose.flip.value
            cameraDistance = 16f * density
            val lift = if (held != null) HELD_ZOOM else pose.zoom.value
            scaleX = lift
            scaleY = lift
            this.alpha = if (held != null) 1f else alpha
        }
    if (pose.flip.value > 90f) back(m) else face(m, if (raised || held != null) Palette.Or else edge)
}

/**
 * Tous les gestes de la table, sur une seule couche. On cherche la carte visible sous le doigt, avec de la
 * marge autour : viser un peu à côté prend la carte la plus proche au lieu d'une autre.
 */
@Composable
internal fun HandGestures(
    fan: Fan, hand: List<Int>, z: Float,
    /** Ce qu'il y a sous le doigt en dehors de ma main. */
    loose: (Offset) -> Loose?,
    onHold: (Held?) -> Unit,
    onOrder: (List<Int>) -> Unit,
    onTap: (Int) -> Unit,
    onTapLoose: (String) -> Unit,
    /** Une carte de ma main est lâchée. */
    onRelease: (Held) -> Unit,
    /** Autre chose est lâché ; [place] : où dans ma main, si c'est au-dessus d'elle. */
    onDrop: (Held, place: Int?) -> Unit,
) {
    // Le geste vit plus longtemps qu'une recomposition : on lit toujours la version à jour.
    val arc by rememberUpdatedState(fan)
    val cards by rememberUpdatedState(hand)
    val under by rememberUpdatedState(loose)
    val hold by rememberUpdatedState(onHold)
    val reorder by rememberUpdatedState(onOrder)
    val tap by rememberUpdatedState(onTap)
    val tapLoose by rememberUpdatedState(onTapLoose)
    val release by rememberUpdatedState(onRelease)
    val drop by rememberUpdatedState(onDrop)
    Box(
        Modifier.fillMaxSize().zIndex(z).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // L'échelle se lit à chaque geste. Retenue au démarrage, elle serait celle de l'écran encore vertical
                // d'une partie reprise, et plus aucune carte ne répondrait après la rotation.
                val unit = density
                val p = down.position / unit
                // Ce qu'on vise exactement passe avant ce qui est seulement tout près.
                val direct = arc.at(p.x, p.y, cards.size, 0f)
                val other = if (direct == null) under(p) else null
                val index = direct ?: if (other == null) arc.at(p.x, p.y, cards.size, 26f) else null
                if (index == null && other == null) return@awaitEachGesture

                val card = index?.let { cards[it] }
                // Le point tenu par le doigt ne bouge pas pendant le glissement.
                val home = index?.let { i -> arc.slot(i, cards.size).let { Offset(it.x, it.y) } } ?: other!!.home
                val w = other?.w ?: HAND_W
                val h = other?.h ?: HAND_H
                val edge = minOf(6f, w * .2f)
                val grip = Offset((p.x - home.x).coerceIn(edge, w - edge), (p.y - home.y).coerceIn(edge, h - edge))
                fun take(at: Offset) = Held(card ?: other?.card, card != null, other?.id ?: "c$card", at / unit - grip, w, h)
                fun lifted() = currentEvent.changes.firstOrNull { it.id == down.id }?.position
                fun letGo(held: Held) = when {
                    held.mine -> if (card in cards) release(held) else hold(null)
                    else -> drop(held, if (held.at.y > ENTER_Y) arc.nearest(held.center.x - HAND_W / 2, cards.size + 1) else null)
                }

                val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                if (start == null) {
                    val up = lifted()
                    if (currentEvent.changes.any { it.pressed } || up == null) return@awaitEachGesture
                    // Un geste très vif arrive en deux temps, posé puis levé plus loin : c'est un glissement, pas un appui.
                    if ((card != null || other!!.drag) && (up - down.position).getDistance() > viewConfiguration.touchSlop * 2) letGo(take(up))
                    else if (card != null) tap(card) else other?.tapId?.let(tapLoose)
                    return@awaitEachGesture
                }
                if (other != null && !other.drag) {
                    // Le doigt a un peu glissé sur quelque chose qui ne se déplace pas : c'était un appui.
                    var end = start.position
                    val finished = drag(down.id) { change -> change.consume(); end = change.position }
                    if (finished && other.tapId != null && under(end / unit)?.tapId == other.tapId) tapLoose(other.tapId)
                    return@awaitEachGesture
                }
                val held = take(start.position)
                hold(held)
                fun follow(at: Offset) {
                    held.at = at / unit - grip
                    // Les voisines s'écartent pendant qu'on déplace la carte.
                    if (card != null && card in cards && held.at.y > LEAVE_Y) {
                        val to = arc.nearest(held.at.x, cards.size)
                        if (cards.indexOf(card) != to) reorder(HandOrder.move(cards, card, to))
                    }
                }
                val finished = drag(down.id) { change ->
                    change.consume()
                    follow(change.position)
                }
                // C'est l'endroit où le doigt se lève qui compte, même si le dernier mouvement n'a pas été signalé.
                if (!finished) return@awaitEachGesture hold(null)
                lifted()?.let(::follow)
                letGo(held)
            }
        },
    )
}

/** Contour électrique autour de chaque combinaison formée : halo, trait brillant et arc qui crépite. */
@Composable
internal fun MeldGlow(fan: Fan, groups: List<List<Int>>, hand: List<Int>, poses: Map<Int, Pose>, held: Held?) {
    if (groups.isEmpty()) return
    val time by rememberInfiniteTransition(label = "electrique").animateFloat(0f, 1f, infiniteRepeatable(tween(4_000, easing = LinearEasing)), label = "temps")
    Canvas(Modifier.fillMaxSize().zIndex(26f)) {
        val u = density
        groups.forEachIndexed { g, cards ->
            // Tant qu'une carte du groupe est au bout du doigt, on ne l'entoure pas.
            if (held != null && held.card in cards) return@forEachIndexed
            // Ni tant qu'elles rejoignent leur place : le contour s'allume quand le groupe est formé.
            if (cards.any { c -> ((poses[c] ?: return@forEachIndexed).at.value - fan.slot(hand.indexOf(c), hand.size).let { Offset(it.x, it.y) }).getDistance() > 30f }) return@forEachIndexed
            val color = Palette.Combinaisons[g % Palette.Combinaisons.size]
            val outline = Path()
            for (card in cards) outline.op(outline, shape(fan, card, hand, poses, u) ?: return@forEachIndexed, PathOperation.Union)
            // Les cartes suivantes recouvrent la dernière du groupe : le contour ne suit que la partie visible.
            val end = hand.indexOf(cards.last())
            for (next in hand.drop(end + 1).take(2)) {
                if (next != held?.card) shape(fan, next, hand, poses, u)?.let { outline.op(outline, it, PathOperation.Difference) }
            }
            // Halo, puis tube lumineux.
            drawPath(outline, color.copy(alpha = .16f), style = Stroke(17f * u, join = StrokeJoin.Round))
            drawPath(outline, color.copy(alpha = .28f), style = Stroke(10f * u, join = StrokeJoin.Round))
            drawPath(outline, color, style = Stroke(4.6f * u, join = StrokeJoin.Round))
            drawPath(outline, Color.White.copy(alpha = .75f), style = Stroke(1.5f * u, join = StrokeJoin.Round))

            // Arc électrique : le contour, secoué par un bruit qui change 14 fois par seconde.
            val measure = PathMeasure().apply { setPath(outline, true) }
            val length = measure.length
            if (length <= 0f) return@forEachIndexed
            val beat = (time * 56).toInt() + g * 100
            val steps = (length / (9f * u)).toInt().coerceAtLeast(8)
            val bolt = Path()
            for (i in 0..steps) {
                val d = length * (i % steps) / steps
                val point = measure.getPosition(d)
                val tangent = measure.getTangent(d)
                val shake = jitter(i % steps, beat) * 5f * u
                val q = Offset(point.x - tangent.y * shake, point.y + tangent.x * shake)
                if (i == 0) bolt.moveTo(q.x, q.y) else bolt.lineTo(q.x, q.y)
            }
            drawPath(bolt, color.copy(alpha = .55f), style = Stroke(3f * u, join = StrokeJoin.Round))
            drawPath(bolt, Color.White, style = Stroke(1.1f * u, join = StrokeJoin.Round))

            // Reflet brillant qui court le long du contour.
            val spark = Path()
            val from = length * ((time * 2 + g * .3f) % 1f)
            measure.getSegment(from, minOf(from + length * .12f, length), spark, true)
            drawPath(spark, Color.White, style = Stroke(5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Contour d'une carte de ma main, à sa position du moment, en pixels. */
private fun shape(fan: Fan, card: Int, hand: List<Int>, poses: Map<Int, Pose>, u: Float): Path? {
    val at = poses[card]?.at?.value ?: return null
    val tilt = fan.slot(hand.indexOf(card), hand.size).tilt
    return Path().apply {
        addRoundRect(RoundRect(at.x * u, at.y * u, (at.x + HAND_W) * u, (at.y + HAND_H) * u, CornerRadius(HAND_W * .13f * u)))
        transform(Matrix().apply {
            val px = (at.x + HAND_W / 2) * u
            val py = (at.y + HAND_H) * u
            translate(px, py)
            rotateZ(tilt)
            translate(-px, -py)
        })
    }
}

/** Bruit entre -1 et 1, toujours le même pour un point et un instant donnés. */
private fun jitter(i: Int, beat: Int): Float {
    var h = i * 374761393 + beat * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 32767.5f - 1f
}
