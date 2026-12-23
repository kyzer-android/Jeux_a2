package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.core.Clock
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.ginrami.GinRules
import com.kyzer.jeuxa2.ginrami.GinView
import com.kyzer.jeuxa2.ginrami.Melds
import com.kyzer.jeuxa2.ginrami.Phase
import com.kyzer.jeuxa2.ginrami.cardName
import com.kyzer.jeuxa2.ginrami.rank
import com.kyzer.jeuxa2.net.SessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

// Positions sur la scène de 844 x 390 (coin haut gauche des cartes). Les piles tombent sur les deux anneaux du tapis.
private val STOCK = Offset(341f, 134f)
private val DISCARD = Offset(431f, 134f)
private val OPPONENT = Offset(386f, 40f)
private const val PILE_W = 72f
private const val PILE_H = 102f
private const val HAND_W = 84f
private const val HAND_H = 119f

/** Emplacement et inclinaison de la carte [i] d'une main de [n] cartes tenue en éventail. */
private fun slot(i: Int, n: Int): Pair<Offset, Float> {
    val o = i - (n - 1) / 2f
    return Offset(430f + o * 47f - HAND_W / 2, 264f + o * o * .75f) to o * 1.7f
}

internal val Embossed = TextStyle(
    fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, color = Color.White, shadow = Shadow(Color(0xCC04163A), Offset(0f, 3f), 8f),
)

@Composable
fun GinTable(v: GinView, s: SessionState.Playing, vm: AppViewModel, onLeave: () -> Unit) {
    val fx = vm.effects
    val myAvatar by vm.avatar.collectAsState()
    var menu by remember { mutableStateOf(false) }
    val over = v.result != null && (v.phase == Phase.HAND_OVER || v.phase == Phase.MATCH_OVER)

    // On laisse voir la dernière carte posée avant d'afficher le résultat.
    var showResult by remember { mutableStateOf(over) }
    LaunchedEffect(over) {
        if (over && !showResult) {
            if (v.result?.type != "void") fx.play(Sfx.KNOCK)
            delay(900)
        }
        showResult = over
    }
    LaunchedEffect(v.handNo, v.stock, v.eventType, v.eventWho, v.eventCard) {
        if (v.eventType in listOf("take", "stock", "discard")) fx.play(Sfx.CARD)
    }
    val deal = rememberDeal(v, fx)
    val playing = v.myTurn && !over && deal.done
    LaunchedEffect(playing) {
        if (playing) {
            fx.play(Sfx.MY_TURN)
            fx.buzz()
        }
    }

    if (showResult && v.result != null) {
        Showdown(v, v.result, s, fx, myAvatar, onReady = { vm.act("ready") }, onLeave = onLeave)
        return
    }
    Stage {
        TableTop(v, s, vm, deal)
        PlayerPlate(s.opponent, s.opponentAvatar, v.scores[1 - v.me], v.target, active = deal.done && !v.myTurn, Modifier.offset(350.dp, 4.dp), wide = true)
        PlayerPlate("Toi", myAvatar, v.scores[v.me], v.target, active = deal.done && v.myTurn, Modifier.offset(14.dp, 284.dp), wide = false)

        GameButton("Menu", Modifier.offset(14.dp, 12.dp), Tone.BLEU, minHeight = 44.dp, fontSize = 15.sp, padding = 14.dp) { menu = true }
        if (!s.connected) {
            Text(
                "Connexion perdue avec ${s.opponent}. La partie reprendra toute seule dès son retour.",
                Modifier.align(Alignment.TopCenter).offset(y = 86.dp).width(420.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Panneau)
                    .border(1.5.dp, Palette.Alerte, RoundedCornerShape(14.dp)).padding(12.dp),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            )
        }
        // Toucher l'écran accélère la distribution.
        if (!deal.done) Box(Modifier.fillMaxSize().zIndex(40f).pointerInput(deal) { detectTapGestures { deal.fast = true } })
        if (menu) TableMenu(vm, onClose = { menu = false }, onLeave = { menu = false; onLeave() })
    }
}

// ---------------------------------------------------------------- Tapis, piles et main

@Composable
private fun BoxScope.TableTop(v: GinView, s: SessionState.Playing, vm: AppViewModel, deal: Deal) {
    // Ordre choisi par le joueur. Purement local : l'autre n'en sait rien.
    var order by remember(deal) { mutableStateOf(if (deal.done) sortByMelds(v.hand) else v.hand) }
    // Les cartes arrivent dans l'ordre de la distribution, puis la main se range.
    LaunchedEffect(deal.done) { if (deal.done && deal.animated) order = sortByMelds(v.hand) }
    var bySuit by remember { mutableStateOf(false) }
    var selected by remember(v.handNo) { mutableStateOf<Int?>(null) }
    val hand = remember(order, v.hand) { reconcile(order, v.hand) }
    val picked = selected?.takeIf { it in v.hand && it != v.taken && v.canDiscard }
    val best = remember(v.hand) { Melds.best(v.hand) }
    val groups = remember(best) { best.melds.flatMapIndexed { i, m -> m.map { it to i } }.toMap() }

    /** Dernière position connue de chaque carte de ma main : point de départ quand je la rejette. */
    val positions = remember { mutableMapOf<Int, Offset>() }

    OpponentHand(v.oppCount, deal)
    Piles(v, deal, positions, onStock = { vm.act("stock") }, onDiscard = { vm.act("take") })
    OpponentFlight(v)

    // À gauche, le chrono et la consigne ; à droite, les points morts.
    Column(Modifier.offset(118.dp, 118.dp).width(210.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        s.clock?.let { Dial(it, v, mine = v.myTurn, visible = deal.done, onTick = { vm.effects.play(Sfx.TICK) }) }
        Text(if (deal.done) prompt(v, s.opponent) else "Distribution…", style = Embossed.copy(fontSize = 18.sp, lineHeight = 22.sp), textAlign = TextAlign.Center)
        lastMove(v, s.opponent)?.takeIf { deal.done }?.let {
            Text(it, style = Embossed.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
        }
    }
    if (deal.done) {
        Column(Modifier.offset(540.dp, 124.dp).width(170.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Points morts", style = Embossed.copy(fontSize = 15.sp))
            PointsText("${best.deadwood}", 44f, color = if (best.deadwood <= GinRules.KNOCK_MAX) Color(0xFF8CFFD6) else Color.White)
        }
    }

    val throwCard: (Int) -> Unit = { c -> selected = null; vm.act("discard", c) }
    hand.forEachIndexed { i, card ->
        if (deal.reached(v, i, mine = true)) key(v.match, v.handNo, card) {
            HandCard(
                card, i, hand.size, band = groups[card].takeIf { deal.done }, selected = card == picked, fresh = card == v.drawn,
                from = if (card == v.taken) DISCARD else STOCK, served = !deal.done,
                positions = positions,
                onTap = { selected = if (selected == card) null else card },
                onMove = { to -> order = (hand - card).toMutableList().apply { add(to.coerceIn(0, size), card) } },
                onThrow = { if (v.canDiscard && card != v.taken) throwCard(card) },
            )
        }
    }

    GameButton(
        "Ranger", Modifier.align(Alignment.TopEnd).offset((-14).dp, 12.dp), Tone.BLEU, minHeight = 44.dp, fontSize = 15.sp, padding = 14.dp,
    ) {
        // Un appui sur deux : par combinaisons, puis par couleurs.
        order = if (bySuit) v.hand.sorted() else sortByMelds(v.hand)
        bySuit = !bySuit
    }

    Column(Modifier.align(Alignment.TopEnd).offset((-12).dp, 262.dp).width(100.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val w = Modifier.fillMaxWidth()
        if (deal.done) when {
            v.canPass -> {
                GameButton("Prendre", w, minHeight = 56.dp, fontSize = 16.sp, padding = 4.dp) { vm.act("take") }
                GameButton("Passer", w, Tone.ROUGE, minHeight = 52.dp, fontSize = 16.sp, padding = 4.dp) { vm.act("pass") }
            }
            v.canDiscard -> {
                val dead = remember(v.hand, picked) { picked?.let { Melds.best(v.hand - it).deadwood } }
                val label = if (dead == null) "Frapper" else if (dead == 0) "Gin !" else "Frapper à $dead"
                GameButton(label, w, enabled = dead != null && dead <= GinRules.KNOCK_MAX, minHeight = 56.dp, fontSize = 15.sp, padding = 2.dp) {
                    picked?.let { selected = null; vm.act("knock", it) }
                }
                GameButton("Rejeter", w, Tone.ROUGE, enabled = picked != null, minHeight = 52.dp, fontSize = 16.sp, padding = 4.dp) { picked?.let(throwCard) }
            }
        }
    }
}

/** Couche des cartes posées à plat : légèrement couchées, dans la perspective de la table. */
private fun Modifier.onFelt(rotation: Float = 0f) = graphicsLayer {
    rotationX = 22f
    rotationZ = rotation
    cameraDistance = 14f * density
}

@Composable
private fun Piles(v: GinView, deal: Deal, positions: Map<Int, Offset>, onStock: () -> Unit, onDiscard: () -> Unit) {
    val glow = rememberInfiniteTransition(label = "halo").animateFloat(.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "halo")
    val halo = Palette.Or.copy(alpha = glow.value)
    val size = Modifier.size(PILE_W.dp, PILE_H.dp)

    // Talon : la tranche diminue avec le nombre de cartes.
    Box(
        Modifier.offset(STOCK.x.dp, STOCK.y.dp).clickable(enabled = v.canDraw && deal.done, onClickLabel = "Piocher", onClick = onStock)
            .semantics { contentDescription = "Talon, ${v.stock} cartes" },
        contentAlignment = Alignment.Center,
    ) {
        val left = v.stock + deal.pending
        val layers = 1 + left / 6
        for (i in layers downTo 1) CardBack(size.offset(y = (i * 1.6f).dp).onFelt())
        CardBack(size.onFelt(), border = if (v.canDraw) halo else null)
        PointsText("$left", 24f)
    }

    Box(Modifier.offset(DISCARD.x.dp, DISCARD.y.dp).clickable(enabled = v.canTake && deal.done, onClickLabel = "Prendre la défausse", onClick = onDiscard)) {
        v.under?.let { CardFace(it, size.onFelt(-6f)) } ?: Spacer(size)
        v.top?.takeIf { deal.turned }?.let { top ->
            key(v.handNo, top) {
                val thrown = v.eventType == "discard" && v.eventCard == top
                // Première carte de la manche : elle vient du talon et se retourne.
                val turned = v.eventType == "deal" && deal.animated
                val from = if (turned) STOCK else if (!thrown) DISCARD else if (v.eventWho == v.me) positions[top] ?: DISCARD else OPPONENT
                val move = remember { Animatable(if (thrown || turned) 1f else 0f) }
                LaunchedEffect(Unit) { move.animateTo(0f, tween(if (turned) 420 else 330)) }
                val hidden = turned && move.value > .5f
                val pose = size.graphicsLayer {
                        translationX = (from.x - DISCARD.x) * move.value * density
                        translationY = (from.y - DISCARD.y) * move.value * density
                        val zoom = 1f + move.value * .15f
                        scaleX = zoom
                        scaleY = zoom
                        if (turned) rotationY = if (hidden) (1f - move.value) * 180f else move.value * -180f
                        cameraDistance = 16f * density
                    }.onFelt(3f + move.value * 25f)
                if (hidden) CardBack(pose) else CardFace(top, pose, border = if (v.canTake && deal.done) halo else null)
            }
        }
    }
}

@Composable
private fun OpponentHand(count: Int, deal: Deal) = repeat(count) { i ->
    if (deal.reached(i)) key(deal, i) {
        val o = i - (count - 1) / 2f
        val x = 405f + o * 14f
        val y = 68f - abs(o) * 1.1f
        // 1 = sur le talon, 0 = dans sa main.
        val move = remember { Animatable(if (deal.done) 0f else 1f) }
        LaunchedEffect(Unit) { move.animateTo(0f, tween(380)) }
        CardBack(
            Modifier.offset(x.dp, y.dp).size(34.dp, 48.dp).graphicsLayer {
                translationX = (STOCK.x + PILE_W / 2 - 17f - x) * move.value * density
                translationY = (STOCK.y + PILE_H / 2 - 24f - y) * move.value * density
                scaleX = 1f + move.value
                scaleY = 1f + move.value
                rotationZ = -o * 2.4f * (1f - move.value)
            }
        )
    }
}

/** Carte que l'adversaire vient de prendre : elle vole vers sa main (face visible si elle vient de la défausse). */
@Composable
private fun OpponentFlight(v: GinView) {
    val move = remember { Animatable(1f) }
    val active = v.eventWho != v.me && (v.eventType == "take" || v.eventType == "stock")
    LaunchedEffect(v.handNo, v.stock, v.eventType, v.eventCard) {
        if (active) {
            move.snapTo(0f)
            move.animateTo(1f, tween(420))
        }
    }
    if (!active || move.value >= 1f) return
    val from = if (v.eventType == "take") DISCARD else STOCK
    val m = Modifier.offset(from.x.dp, from.y.dp).size(PILE_W.dp, PILE_H.dp).graphicsLayer {
        translationX = (OPPONENT.x - from.x) * move.value * density
        translationY = (OPPONENT.y - from.y) * move.value * density
        scaleX = 1f - .5f * move.value
        scaleY = 1f - .5f * move.value
    }.zIndex(20f)
    val card = v.eventCard
    if (card != null) CardFace(card, m) else CardBack(m)
}

@Composable
private fun HandCard(
    card: Int,
    index: Int,
    count: Int,
    band: Int?,
    selected: Boolean,
    fresh: Boolean,
    from: Offset,
    /** La carte est en train d'être distribuée : trajet plus lent et plus régulier. */
    served: Boolean,
    positions: MutableMap<Int, Offset>,
    onTap: () -> Unit,
    onMove: (Int) -> Unit,
    onThrow: () -> Unit,
) {
    val (place, tilt) = slot(index, count)
    val target = if (selected) place - Offset(0f, 22f) else place
    val position = remember { Animatable(from, Offset.VectorConverter) }
    val flip = remember { Animatable(180f) }
    var dealt by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Offset?>(null) }
    val angle by animateFloatAsState(if (dealt && drag == null) tilt else 0f, label = "inclinaison")
    val density = LocalDensity.current.density

    LaunchedEffect(target) {
        if (!dealt) {
            dealt = true
            if (served) {
                launch { delay(140); flip.animateTo(0f, tween(260)) }
                position.animateTo(target, tween(400))
                return@LaunchedEffect
            }
            launch { flip.animateTo(0f, tween(360)) }
        }
        position.animateTo(target, spring(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow))
    }
    positions[card] = target

    // Les gestes vivent plus longtemps qu'une recomposition : on lit toujours la version à jour.
    val tap by rememberUpdatedState(onTap)
    val drop by rememberUpdatedState { moved: Offset ->
        val at = place + moved
        if (at.y < 196f) {
            positions[card] = at
            onThrow()
        } else {
            onMove((0 until count).minBy { abs(slot(it, count).first.x - at.x) })
        }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Box(
        Modifier.zIndex(if (drag != null) 30f else if (dealt) 1f + index * .1f else 12f - index * .1f)
            .offset {
                val p = drag?.let { place + it } ?: position.value
                IntOffset((p.x * density).roundToInt(), (p.y * density).roundToInt())
            }
            .size(HAND_W.dp, HAND_H.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(.5f, 1f)
                rotationZ = angle
                rotationY = flip.value
                cameraDistance = 16f * this.density
            }
            .pointerInput(card) { detectTapGestures { tap() } }
            .pointerInput(card) {
                detectDragGestures(
                    onDragStart = { drag = Offset.Zero },
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        drag?.let { d ->
                            scope.launch { position.snapTo(place + d); drag = null; position.animateTo(slot(index, count).first) }
                            drop(d)
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    drag = (drag ?: Offset.Zero) + amount / density
                }
            },
    ) {
        if (flip.value > 90f) CardBack(Modifier.fillMaxSize())
        else CardFace(
            card, Modifier.fillMaxSize(),
            border = if (selected) Palette.Or else if (fresh) Palette.Combinaisons[2] else null,
            band = band?.let { Palette.Combinaisons[it % Palette.Combinaisons.size] },
        )
    }
}

/** Garde l'ordre du joueur et met les nouvelles cartes à la fin. */
private fun reconcile(order: List<Int>, hand: List<Int>): List<Int> {
    val kept = order.filter { it in hand }
    return kept + (hand - kept.toSet())
}

private fun sortByMelds(hand: List<Int>): List<Int> = Melds.best(hand).let { a -> a.melds.flatten() + a.rest.sortedBy { it.rank } }

private fun prompt(v: GinView, opponent: String) = when {
    v.phase == Phase.HAND_OVER || v.phase == Phase.MATCH_OVER -> "Fin de la manche"
    !v.myTurn -> "Au tour de $opponent"
    v.phase == Phase.OFFER -> "Prends la carte, ou passe"
    v.phase == Phase.DRAW && v.mustStock -> "Pioche au talon"
    v.phase == Phase.DRAW -> "Pioche une carte"
    else -> "Rejette une carte"
}

private fun lastMove(v: GinView, opponent: String): String? {
    val mine = v.eventWho == v.me
    val card = v.eventCard?.cardName
    val text = when (v.eventType) {
        "deal" -> if (mine) "Tu as donné" else "$opponent a donné"
        "pass" -> if (mine) "Tu as passé" else "$opponent a passé"
        "take" -> if (mine) "Tu as pris : $card" else "$opponent a pris : $card"
        "stock" -> if (mine) v.drawn?.let { "Tu as pioché : ${it.cardName}" } else "$opponent a pioché"
        "discard" -> if (mine) "Tu as rejeté : $card" else "$opponent a rejeté : $card"
        else -> null
    }
    return if (v.eventAuto && text != null) "Temps écoulé. $text" else text
}

// ---------------------------------------------------------------- Chrono, joueurs, menu

/** Chronomètre cerclé de laiton. L'arc se vide, puis vire au rouge sur la fin. */
@Composable
private fun Dial(clock: Clock, turn: Any, mine: Boolean, visible: Boolean, onTick: () -> Unit) {
    var left by remember(clock, turn) { mutableFloatStateOf(clock.leftMs.toFloat()) }
    LaunchedEffect(clock, turn) {
        val start = System.nanoTime()
        var lastTick = Int.MAX_VALUE
        while (clock.running && left > 0f) {
            delay(60)
            left = (clock.leftMs - (System.nanoTime() - start) / 1_000_000f).coerceAtLeast(0f)
            val second = ceil(left / 1000).toInt()
            if (mine && second in 1..5 && second < lastTick) {
                lastTick = second
                onTick()
            }
        }
    }
    // Pendant la distribution, il reste plus que le temps d'un tour : le cadran reste plein.
    val part = (left / clock.totalMs).coerceAtMost(1f)
    val seconds = ceil(part * clock.totalMs / 1000).toInt()
    if (!visible) return Spacer(Modifier.size(70.dp))
    val color = if (part > .5f) Palette.Vert else if (part > .22f) Palette.Or else Color(0xFFFF5A4D)
    Box(Modifier.size(70.dp).semantics { contentDescription = "Temps restant : $seconds secondes" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Color(0x66000000), r, center + Offset(0f, r * .10f))
            drawCircle(Brush.linearGradient(listOf(Color(0xFFFFEFC2), Color(0xFFB47A2C), Color(0xFFFFDB92), Color(0xFF8A5A1C))), r * .98f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF24486E), Color(0xFF0A1B30)), center, r * .84f), r * .84f)
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val d = Offset(kotlin.math.sin(a).toFloat(), -kotlin.math.cos(a).toFloat())
                drawLine(Color(0x55FFFFFF), center + d * (r * .74f), center + d * (r * .80f), r * .03f)
            }
            val b = r * .60f
            val box = Size(b * 2, b * 2)
            val corner = center - Offset(b, b)
            drawArc(Color(0x33FFFFFF), 0f, 360f, false, corner, box, style = Stroke(r * .16f))
            drawArc(color, -90f, 360f * part, false, corner, box, style = Stroke(r * .16f, cap = StrokeCap.Round))
        }
        Text("$seconds", style = Embossed.copy(fontSize = 22.sp, color = if (part > .22f) Color.White else color))
    }
}

/** Joueur : avatar, prénom, points sur le total à atteindre, et barre de progression. */
@Composable
fun PlayerPlate(name: String, avatar: String, score: Int, target: Int, active: Boolean, modifier: Modifier, wide: Boolean) {
    val shape = RoundedCornerShape(20.dp)
    val plate = Modifier.clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF2A5E8E), Color(0xFF0C2A47))))
        .border(if (active) 2.5.dp else 1.dp, if (active) Palette.Or else Color(0x55FFFFFF), shape)
    val content = @Composable {
        Text(name, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(
            Modifier.semantics(mergeDescendants = true) { contentDescription = "$name : $score points sur $target" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PointsText("$score", 17f)
            Text("/ $target", fontSize = 12.sp, lineHeight = 14.sp, color = Palette.OrClair)
        }
        val part = (score / target.toFloat()).coerceIn(0f, 1f)
        Canvas(Modifier.fillMaxWidth().padding(top = 2.dp).height(7.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            drawRoundRect(Color(0x80041426), cornerRadius = r)
            if (part > 0f) drawRoundRect(
                Brush.horizontalGradient(listOf(Color(0xFFFFB52E), Color(0xFFFFE08A))), size = Size(maxOf(size.width * part, size.height), size.height), cornerRadius = r,
            )
        }
    }
    if (wide) {
        Box(modifier) {
            Column(Modifier.offset(38.dp, 3.dp).then(plate).width(142.dp).padding(start = 32.dp, end = 14.dp, top = 5.dp, bottom = 7.dp)) { content() }
            AvatarImage(avatar, 62.dp, active = active)
        }
    } else {
        Box(modifier.width(112.dp)) {
            Column(
                Modifier.offset(y = 44.dp).then(plate).fillMaxWidth().padding(top = 9.dp, bottom = 7.dp, start = 12.dp, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { content() }
            AvatarImage(avatar, 54.dp, Modifier.align(Alignment.TopCenter), active = active)
        }
    }
}

@Composable
private fun BoxScope.TableMenu(vm: AppViewModel, onClose: () -> Unit, onLeave: () -> Unit) {
    val sound by vm.effects.sound.collectAsState()
    val vibration by vm.effects.vibration.collectAsState()
    Box(Modifier.fillMaxSize().zIndex(50f).background(Color(0x99061524)).clickable(onClick = onClose))
    Row(
        Modifier.align(Alignment.Center).zIndex(51f).size(640.dp, 330.dp).clip(RoundedCornerShape(24.dp)).background(Palette.Panneau)
            .border(1.dp, Palette.Bord, RoundedCornerShape(24.dp)).clickable(enabled = false) { }.padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val w = Modifier.fillMaxWidth()
            GameButton("Reprendre", w, onClick = onClose)
            GameButton(if (sound) "Sons : oui" else "Sons : non", w, Tone.BLEU, onClick = vm.effects::toggleSound)
            GameButton(if (vibration) "Vibration : oui" else "Vibration : non", w, Tone.BLEU, onClick = vm.effects::toggleVibration)
            GameButton("Quitter", w, Tone.ROUGE, onClick = onLeave)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Règles", style = MaterialTheme.typography.titleLarge)
            Rules(GinRamiDef)
        }
    }
}
