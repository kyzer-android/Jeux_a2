package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kyzer.jeuxa2.core.Effects
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.ginrami.GinResult
import com.kyzer.jeuxa2.ginrami.GinRules
import com.kyzer.jeuxa2.ginrami.GinView
import com.kyzer.jeuxa2.ginrami.Phase
import com.kyzer.jeuxa2.ginrami.layOffTargets
import com.kyzer.jeuxa2.ginrami.points
import com.kyzer.jeuxa2.ginrami.rank
import com.kyzer.jeuxa2.net.SessionState
import kotlinx.coroutines.delay

// Cartes posées et cases, en unités de la scène (844 x 390).
private const val CARD_W = 46f
private const val CARD_H = 65f
private const val PAD = 6f
private const val GAP = 8f
private const val ROW_H = 92f
private const val ROW_LEFT = 134f
private const val ROW_WIDTH = 572f
private const val OPP_Y = 74f
private const val MY_Y = 222f

/** Une case du tapis : une combinaison, ou les points morts. */
private class Zone(val label: String, val color: Color, val x: Float, val width: Float)

/** La rangée de cases d'un joueur. [step] est l'écart entre deux cartes d'une même case. */
private class Lane(val zones: List<Zone>, val step: Float, val y: Float) {
    val end = zones.lastOrNull()?.let { it.x + it.width } ?: ROW_LEFT
    fun place(zone: Int, index: Int) = Offset(zones[zone].x + PAD + index * step, y + PAD)
}

/** Une carte et son trajet, de la main du joueur à sa case. */
private class Move(val card: Int, val mine: Boolean, val from: Offset, val to: Offset, val stage: Int, val band: Color?)

private fun lane(melds: List<List<Int>>, extra: List<Int>, dead: Int, y: Float): Lane {
    val sizes = melds.indices.map { melds[it].size + (extra.getOrNull(it) ?: 0) } + listOfNotNull(dead.takeIf { it > 0 })
    val fixed = sizes.size * (CARD_W + 2 * PAD) + (sizes.size - 1).coerceAtLeast(0) * GAP
    val overlaps = sizes.sum() - sizes.size
    val step = if (overlaps > 0) minOf(33f, (ROW_WIDTH - fixed) / overlaps) else 33f
    var x = ROW_LEFT + (ROW_WIDTH - fixed - overlaps * step) / 2
    val zones = sizes.mapIndexed { i, n ->
        val width = CARD_W + 2 * PAD + step * (n - 1)
        val label = if (i >= melds.size) "Points morts" else if (melds[i][0].rank != melds[i][1].rank) "Suite" else if (n >= 4) "Carré" else "Brelan"
        val color = if (i >= melds.size) Color(0xFFFF9C8A) else Palette.Combinaisons[i % Palette.Combinaisons.size]
        Zone(label, color, x, width).also { x += width + GAP }
    }
    return Lane(zones, step, y)
}

/** Où en est le calcul affiché au centre. */
private enum class Calc { NONE, DIFFERENCE, BONUS, TOTAL, FLYING, COUNTED }

/**
 * Fin de manche, jouée sur la table : celui qui a frappé pose ses cartes, puis l'autre, les points morts
 * se comptent carte après carte, et les points gagnés rejoignent la barre du vainqueur.
 * Toucher l'écran accélère.
 */
@Composable
fun Showdown(
    v: GinView, r: GinResult, s: SessionState.Playing, fx: Effects, myAvatar: String, onReady: () -> Unit, onLeave: () -> Unit,
) {
    val void = r.type == "void"
    val iKnocked = r.knocker == v.me
    val targets = remember(r) { r.layOffTargets() }
    val knockerLane = remember(r) {
        lane(r.knockerMelds, r.knockerMelds.indices.map { m -> targets.count { it == m } }, r.knockerRest.size, if (iKnocked) MY_Y else OPP_Y)
    }
    val defenderLane = remember(r) { lane(r.defenderMelds, emptyList(), r.defenderRest.size, if (iKnocked) OPP_Y else MY_Y) }
    val moves = remember(r) { if (void) emptyList() else plan(r, targets, knockerLane, defenderLane, iKnocked) }

    var placed by remember(r) { mutableIntStateOf(0) }
    var stage by remember(r) { mutableIntStateOf(-1) }
    var knockerCount by remember(r) { mutableIntStateOf(0) }
    var defenderCount by remember(r) { mutableIntStateOf(0) }
    var calc by remember(r) { mutableStateOf(Calc.NONE) }
    var finished by remember(r) { mutableStateOf(void) }
    var fast by remember(r) { mutableStateOf(false) }

    LaunchedEffect(r) {
        if (void) return@LaunchedEffect
        suspend fun pause(ms: Long) = delay(if (fast) ms / 5 else ms)
        pause(700)
        for (m in moves) {
            if (m.stage != stage) {
                stage = m.stage
                pause(650)
            }
            placed++
            fx.play(Sfx.CARD)
            // Le compteur monte quand la carte touche sa case.
            pause(260)
            if (m.stage == 1) knockerCount += m.card.points
            if (m.stage == 4) defenderCount += m.card.points
            if (m.stage == 1 || m.stage == 4) {
                fx.play(Sfx.TICK)
                pause(240)
            }
        }
        pause(700)
        if (r.type != "gin") {
            calc = Calc.DIFFERENCE
            pause(1_500)
        }
        if (r.type != "knock") {
            calc = Calc.BONUS
            fx.play(Sfx.KNOCK)
            pause(1_500)
        }
        calc = Calc.TOTAL
        pause(900)
        calc = Calc.FLYING
        pause(620)
        calc = Calc.COUNTED
        fx.play(if (r.winner == v.me) Sfx.WIN else Sfx.LOSE)
        pause(1_100)
        finished = true
    }

    /** Le score du vainqueur ne monte qu'à l'arrivée des points sur sa barre. */
    @Composable
    fun score(player: Int): Int {
        val old = v.scores[player] - if (player == r.winner) r.points else 0
        val shown by animateIntAsState(if (calc == Calc.COUNTED || finished) v.scores[player] else old, tween(if (fast) 200 else 900), label = "score")
        return shown
    }

    Stage(veil = Brush.verticalGradient(listOf(Color(0x55061524), Color(0x33061524), Color(0x66061524)))) {
        val counted = calc == Calc.COUNTED || finished
        PlayerPlate(s.opponent, s.opponentAvatar, score(1 - v.me), v.target, active = counted && r.winner == 1 - v.me, Modifier.offset(350.dp, 4.dp), wide = true)
        PlayerPlate("Toi", myAvatar, score(v.me), v.target, active = counted && r.winner == v.me, Modifier.offset(14.dp, 284.dp), wide = false)

        if (!void) {
            // Les cases de chacun apparaissent quand c'est à lui de poser.
            Lanes(knockerLane, visible = stage >= 0)
            Lanes(defenderLane, visible = stage >= 2)
            if (stage >= 1) Counter(knockerLane, knockerCount)
            if (stage >= 4 || calc != Calc.NONE) Counter(defenderLane, defenderCount)
            moves.forEachIndexed { i, m -> key(m.card) { MovingCard(m, i, placed > i, fast) } }
        }

        Box(Modifier.offset(134.dp, 166.dp).size(636.dp, 56.dp).zIndex(40f), contentAlignment = Alignment.Center) {
            when (calc) {
                Calc.NONE, Calc.COUNTED -> Text(
                    if (void) "Main nulle : le talon est épuisé" else if (calc == Calc.COUNTED) title(v, r, s.opponent) else caption(stage, r, v, s.opponent),
                    style = Embossed.copy(fontSize = if (calc == Calc.COUNTED) 27.sp else 21.sp, lineHeight = 30.sp), textAlign = TextAlign.Center,
                )
                Calc.DIFFERENCE -> Sum("${maxOf(r.defenderDead, r.knockerDead)} − ${minOf(r.defenderDead, r.knockerDead)} = ", "${kotlin.math.abs(r.defenderDead - r.knockerDead)}")
                Calc.BONUS -> {
                    val base = if (r.type == "gin") r.defenderDead else r.knockerDead - r.defenderDead
                    val bonus = if (r.type == "gin") GinRules.GIN_BONUS else GinRules.UNDERCUT_BONUS
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(if (r.type == "gin") "Bonus de gin" else "Bonus de contre", style = Embossed.copy(fontSize = 19.sp, color = Palette.OrClair))
                        Sum("$base + $bonus = ", "${base + bonus}")
                    }
                }
                Calc.TOTAL, Calc.FLYING -> Gain(r.points, flying = calc == Calc.FLYING, mine = r.winner == v.me, fast)
            }
        }

        if (finished) {
            val waiting = v.me in v.ready
            val over = v.phase == Phase.MATCH_OVER
            Column(Modifier.offset(134.dp, 326.dp).size(380.dp, 56.dp).zIndex(41f), verticalArrangement = Arrangement.Center) {
                Text(
                    if (over) "Partie terminée : ${v.scores[v.me]} à ${v.scores[1 - v.me]}" else "Plus que ${v.target - v.scores[v.me]} points pour gagner",
                    style = Embossed.copy(fontSize = 18.sp, lineHeight = 22.sp),
                )
                if (!over) Text("${s.opponent} : encore ${v.target - v.scores[1 - v.me]}", style = Embossed.copy(fontSize = 14.sp, lineHeight = 18.sp))
                if (!s.connected) Text("Connexion perdue avec ${s.opponent}…", color = Palette.Alerte, fontSize = 13.sp)
            }
            Row(Modifier.offset(510.dp, 328.dp).width(320.dp).zIndex(41f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GameButton("Quitter", Modifier.weight(1f), Tone.BLEU, padding = 6.dp, onClick = onLeave)
                GameButton(
                    if (waiting) "En attente…" else if (over) "Revanche" else "Main suivante", Modifier.weight(1.7f),
                    enabled = !waiting, padding = 6.dp, onClick = onReady,
                )
            }
        } else {
            Box(Modifier.fillMaxSize().zIndex(60f).pointerInput(r) { detectTapGestures { fast = true } })
        }
    }
}

/** Toutes les cartes, dans l'ordre où elles se posent. */
private fun plan(r: GinResult, targets: List<Int>, knocker: Lane, defender: Lane, iKnocked: Boolean): List<Move> {
    val moves = mutableListOf<Move>()
    var mineLeft = 0
    var oppLeft = 0

    // En attendant leur tour, mes cartes sont en bas de l'écran et celles de l'autre près de son avatar.
    fun add(card: Int, mine: Boolean, to: Offset, stage: Int, band: Color?) {
        val from = if (mine) Offset(330f + 22f * mineLeft++, 328f) else Offset(560f + 12f * oppLeft++, 4f)
        moves += Move(card, mine, from, to, stage, band)
    }
    r.knockerMelds.forEachIndexed { z, m -> m.forEachIndexed { i, c -> add(c, iKnocked, knocker.place(z, i), 0, knocker.zones[z].color) } }
    r.knockerRest.sortedBy { it.rank }.forEachIndexed { i, c -> add(c, iKnocked, knocker.place(r.knockerMelds.size, i), 1, null) }
    r.defenderMelds.forEachIndexed { z, m -> m.forEachIndexed { i, c -> add(c, !iKnocked, defender.place(z, i), 2, defender.zones[z].color) } }
    val added = IntArray(r.knockerMelds.size)
    r.laidOff.forEachIndexed { i, c ->
        val z = targets[i]
        add(c, !iKnocked, knocker.place(z, r.knockerMelds[z].size + added[z]++), 3, Palette.Or)
    }
    r.defenderRest.sortedBy { it.rank }.forEachIndexed { i, c -> add(c, !iKnocked, defender.place(r.defenderMelds.size, i), 4, null) }
    return moves
}

private fun caption(stage: Int, r: GinResult, v: GinView, opponent: String): String {
    val knocker = r.knocker == v.me
    val mine = if (stage >= 2) !knocker else knocker
    return when (stage) {
        -1, 0 -> if (r.type == "gin") (if (knocker) "Gin ! Tu poses tout" else "Gin ! $opponent pose tout") else if (mine) "Tu frappes" else "$opponent frappe"
        1 -> if (mine) "Tes points morts" else "Points morts de $opponent"
        2 -> if (mine) "À toi de poser" else "$opponent pose ses cartes"
        3 -> if (mine) "Tu ajoutes tes cartes chez $opponent" else "$opponent ajoute ses cartes chez toi"
        else -> if (mine) "Tes points morts" else "Points morts de $opponent"
    }
}

private fun title(v: GinView, r: GinResult, opponent: String): String {
    val won = r.winner == v.me
    return when {
        v.phase == Phase.MATCH_OVER -> if (won) "Tu gagnes la partie !" else "$opponent gagne la partie"
        r.type == "gin" -> if (won) "Gin ! Bien joué" else "Gin de $opponent"
        r.type == "undercut" -> if (won) "Beau contre !" else "$opponent te contre"
        else -> if (won) "Bien frappé !" else "$opponent marque"
    }
}

@Composable
private fun Lanes(lane: Lane, visible: Boolean) {
    val show = remember { Animatable(0f) }
    LaunchedEffect(visible) { if (visible) show.animateTo(1f, tween(350)) }
    val shape = RoundedCornerShape(12.dp)
    lane.zones.forEach { z ->
        Box(
            Modifier.offset(z.x.dp, lane.y.dp).size(z.width.dp, ROW_H.dp).graphicsLayer { alpha = show.value }
                .background(Color(0x8005203F), shape).border(2.dp, z.color, shape),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text(z.label, Modifier.height(18.dp), color = z.color, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false)
        }
    }
}

/** Points morts d'un joueur, au bout de sa rangée ; le chiffre bondit à chaque carte. */
@Composable
private fun Counter(lane: Lane, count: Int) {
    val pop = remember { Animatable(1f) }
    LaunchedEffect(count) {
        pop.snapTo(1.45f)
        pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
    }
    Box(
        Modifier.offset((lane.end + 4f).dp, lane.y.dp).size(66.dp, ROW_H.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
        contentAlignment = Alignment.Center,
    ) { PointsText("$count", 38f) }
}

@Composable
private fun MovingCard(m: Move, order: Int, go: Boolean, fast: Boolean) {
    val move = remember { Animatable(0f) }
    LaunchedEffect(go) { if (go) move.animateTo(1f, tween(if (fast) 120 else 380, easing = FastOutSlowInEasing)) }
    val t = move.value
    // Les cartes de l'autre attendent face cachée, en petit, et se retournent en vol.
    val hidden = !m.mine && t < .5f
    val small = if (m.mine) 1f else .72f
    val pose = Modifier.offset(m.from.x.dp, m.from.y.dp).zIndex(if (t in .01f..0.99f) 50f else 10f + order * .1f).size(CARD_W.dp, CARD_H.dp).graphicsLayer {
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = (m.to.x - m.from.x) * t * density
        // Trajectoire en cloche : la carte se soulève avant de se poser.
        translationY = ((m.to.y - m.from.y) * t - 26f * 4f * t * (1f - t)) * density
        val zoom = (small + (1f - small) * t) * (1f + .5f * t * (1f - t))
        scaleX = zoom * if (m.mine) 1f else kotlin.math.abs(1f - 2f * t).coerceAtLeast(.04f)
        scaleY = zoom
    }
    if (hidden) CardBack(pose) else CardFace(m.card, pose, band = m.band)
}

@Composable
private fun Sum(left: String, result: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    PointsText(left, 34f)
    PointsText(result, 42f, color = Color(0xFFFFE08A))
}

/** Les points gagnés : ils surgissent au centre, puis filent vers la barre du vainqueur. */
@Composable
private fun Gain(points: Int, flying: Boolean, mine: Boolean, fast: Boolean) {
    val pop = remember { Animatable(.3f) }
    val fly = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    LaunchedEffect(flying) { if (flying) fly.animateTo(1f, tween(if (fast) 130 else 600, easing = FastOutSlowInEasing)) }
    // Du centre de la bande (452, 194) à la barre du joueur.
    val to = if (mine) Offset(70f - 452f, 362f - 194f) else Offset(470f - 452f, 48f - 194f)
    PointsText(
        "+$points", 60f,
        Modifier.graphicsLayer {
            translationX = to.x * fly.value * density
            translationY = to.y * fly.value * density
            val zoom = pop.value * (1f - .68f * fly.value)
            scaleX = zoom
            scaleY = zoom
            alpha = 1f - (fly.value - .85f).coerceAtLeast(0f) * 5f
        },
        color = Color(0xFFFFE08A),
    )
}
