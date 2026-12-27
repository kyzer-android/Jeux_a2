package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import com.kyzer.jeuxa2.core.GameDef
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.ginrami.GinRamiDef
import com.kyzer.jeuxa2.ginrami.GinResult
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
internal val STOCK = Offset(341f, 134f)
internal val DISCARD = Offset(431f, 134f)
private val OPPONENT = Offset(386f, 40f)
internal const val PILE_W = 72f
internal const val PILE_H = 102f
internal const val HAND_W = 84f
internal const val HAND_H = 119f

/** Emplacement et inclinaison de la carte [i] d'une main de [n] cartes tenue en éventail. */
internal fun slot(i: Int, n: Int): Pair<Offset, Float> {
    val o = i - (n - 1) / 2f
    return Offset(430f + o * 47f - HAND_W / 2, 264f + o * o * .75f) to o * 1.7f
}

/** Place de la carte [i] parmi les [n] de l'adversaire : (coin haut gauche, inclinaison). */
internal fun opponentSlot(i: Int, n: Int): Pair<Offset, Float> {
    val o = i - (n - 1) / 2f
    return Offset(405f + o * 14f, 68f - abs(o) * 1.1f) to -o * 2.4f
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
            // Le temps de lire l'annonce et de voir la carte rejetée se poser.
            delay(if (v.result?.type == "void") 900L else 1_700L)
        }
        showResult = over
    }
    LaunchedEffect(v.handNo, v.stock, v.eventType, v.eventWho, v.eventCard) {
        if (v.eventType in listOf("take", "stock", "discard")) fx.play(Sfx.CARD)
    }
    val deal = rememberDeal(v, fx)
    // Mon coup est parti : le chrono s'arrête sans attendre la réponse de l'autre téléphone (ou 2 s, s'il ne vient rien).
    var sent by remember(s) { mutableStateOf(false) }
    LaunchedEffect(sent) { if (sent) { delay(2_000); sent = false } }
    // Ordre choisi par le joueur. Purement local : l'autre n'en sait rien.
    val order = remember(deal) { mutableStateOf(if (deal.done) sortByMelds(v.hand) else v.hand) }
    val playing = v.myTurn && !over && deal.done
    LaunchedEffect(playing) {
        if (playing) {
            fx.play(Sfx.MY_TURN)
            fx.buzz()
        }
    }

    if (showResult && v.result != null) {
        Showdown(v, v.result, s, fx, myAvatar, order.value, onReady = { vm.act("ready") }, onLeave = onLeave)
        return
    }
    Stage {
        TableTop(v, s, vm, deal, order, frozen = sent, onEndTurn = { sent = true })
        if (over && v.result != null && v.result.type != "void") KnockBanner(v, v.result, s.opponent)
        PlayerPlate(s.opponent, s.opponentAvatar, v.scoreBefore(1 - v.me), v.target, active = deal.done && !v.myTurn, Modifier.offset(350.dp, 4.dp).enters(dy = -60f), wide = true)
        PlayerPlate("Toi", myAvatar, v.scoreBefore(v.me), v.target, active = deal.done && v.myTurn, Modifier.offset(14.dp, 284.dp).enters(dx = -130f), wide = false)

        GameButton("Menu", Modifier.offset(14.dp, 12.dp).zIndex(36f).enters(dx = -130f), Tone.BLEU, minHeight = 44.dp, fontSize = 15.sp, padding = 14.dp) { menu = true }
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
        if (menu) TableMenu(vm, GinRamiDef, onClose = { menu = false }, onLeave = { menu = false; onLeave() })
    }
}

// ---------------------------------------------------------------- Tapis, piles et main

/** Annonce de la frappe, en grand, au moment où elle se produit. */
@Composable
private fun KnockBanner(v: GinView, r: GinResult, opponent: String) {
    val pop = remember { Animatable(.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    val mine = r.knocker == v.me
    val text = if (r.type == "gin") (if (mine) "Gin !" else "Gin de $opponent !") else if (mine) "Tu frappes !" else "$opponent frappe !"
    Box(Modifier.offset(122.dp, 204.dp).size(600.dp, 60.dp).zIndex(37f), contentAlignment = Alignment.Center) {
        PointsText(text, 46f, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, color = Color(0xFFFFE08A))
    }
}

/** Position animée d'une carte de ma main. */
private class Pose(start: Offset, faceUp: Boolean) {
    val at = Animatable(start, Offset.VectorConverter)
    val flip = Animatable(if (faceUp) 0f else 180f)
    var dealt by mutableStateOf(false)
}

/** Une carte de ma main au moment où elle part vers la défausse : centre, inclinaison et taille, pour repartir de là. */
private class Launch(val center: Offset, val tilt: Float, val zoom: Float)

/** Une carte tenue par le doigt : une des miennes, ou le dessus d'une pile ([card] null pour le talon). */
private class Held(val card: Int?, val pile: Boolean, start: Offset) {
    var at by mutableStateOf(start)
}

@Composable
private fun BoxScope.TableTop(v: GinView, s: SessionState.Playing, vm: AppViewModel, deal: Deal, arranged: MutableState<List<Int>>, frozen: Boolean, onEndTurn: () -> Unit) {
    var order by arranged
    fun endTurn(type: String, card: Int = -1) {
        onEndTurn()
        vm.act(type, card)
    }
    // Les cartes arrivent dans l'ordre de la distribution, puis la main se range.
    LaunchedEffect(deal.done) { if (deal.done && deal.animated) order = sortByMelds(v.hand) }
    var bySuit by remember { mutableStateOf(false) }
    var selected by remember(v.handNo) { mutableStateOf<Int?>(null) }
    var held by remember(deal) { mutableStateOf<Held?>(null) }

    /** Où ranger la prochaine carte piochée quand on l'a fait glisser : (place dans la main, point de lâcher). */
    var landing by remember(deal) { mutableStateOf<Pair<Int, Offset>?>(null) }
    val hand = remember(order, v.hand) {
        val kept = order.filter { it in v.hand }
        val new = v.hand - kept.toSet()
        val place = landing?.first
        if (new.size == 1 && place != null) kept.toMutableList().apply { add(place.coerceIn(0, size), new[0]) } else kept + new
    }
    // Une carte piochée garde la place où elle a été posée.
    LaunchedEffect(v.hand) { if (landing != null && v.canDiscard) { order = hand; landing = null } }

    val picked = selected?.takeIf { it in v.hand && it != v.taken && v.canDiscard }
    val best = remember(v.hand) { Melds.best(v.hand) }
    val groups = remember(hand) { Melds.arranged(hand).map { hand.slice(it) } }
    // Les positions appartiennent à la table, pas aux cartes affichées : changer de place dans la main ne les perd pas.
    val poses = remember(deal) { mutableMapOf<Int, Pose>() }
    LaunchedEffect(v.hand) { poses.keys.retainAll(v.hand.toSet()) }
    val scope = rememberCoroutineScope()

    /** Point de départ d'une carte que je rejette. */
    val launches = remember { mutableMapOf<Int, Launch>() }
    fun launchFromHand(card: Int) {
        val at = poses[card]?.at?.value ?: return
        launches[card] = Launch(at + Offset(HAND_W / 2, HAND_H / 2), slot(hand.indexOf(card), hand.size).second, HAND_W / PILE_W)
    }

    OpponentHand(v.oppCount, deal)
    Piles(v, deal, launches, lifted = held?.takeIf { it.pile })
    OpponentFlight(v)

    // À gauche, le chrono et la consigne ; à droite, les points morts.
    Column(Modifier.offset(118.dp, 118.dp).width(210.dp).enters(), horizontalAlignment = Alignment.CenterHorizontally) {
        s.clock?.let { Dial(it, v, mine = v.myTurn, visible = deal.done, frozen = frozen, onTick = { vm.effects.play(Sfx.TICK) }) }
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

    hand.forEachIndexed { i, card ->
        // La clé doit envelopper tout le reste : c'est elle qui permet à une carte de changer de place sans être recréée.
        key(v.match, v.handNo, card) {
            if (deal.reached(v, i, mine = true)) HandCard(
                card, i, hand.size,
                poses.getOrPut(card) { Pose(landing?.second ?: if (card == v.taken) DISCARD else STOCK, faceUp = card == v.taken) },
                held?.takeIf { !it.pile && it.card == card }, card == picked, card == v.drawn, served = !deal.done,
            )
        }
    }
    if (deal.done) MeldGlow(groups, hand, poses, held?.takeIf { !it.pile })

    // La carte tirée d'une pile, sous le doigt.
    held?.takeIf { it.pile }?.let { h ->
        val m = Modifier.zIndex(34f).offset { h.at.toPixels(density) }.size(HAND_W.dp, HAND_H.dp)
        if (h.card == null) CardBack(m) else CardFace(h.card, m, border = Palette.Or)
    }

    HandGestures(
        enabled = deal.done, view = v, hand = hand, held = held,
        onHold = { held = it },
        onOrder = { order = it },
        onTap = { card -> selected = if (selected == card) null else card },
        onTapPile = { stock -> landing = null; vm.act(if (stock) "stock" else "take") },
        onDrawTo = { stock, place, at ->
            landing = place to at
            held = null
            vm.act(if (stock) "stock" else "take")
        },
        onThrow = { card, at ->
            launches[card] = Launch(at + Offset(HAND_W / 2, HAND_H * .47f), 0f, HELD_ZOOM * HAND_W / PILE_W)
            selected = null
            scope.launch {
                poses[card]?.at?.snapTo(at)
                held = null
            }
            endTurn("discard", card)
        },
        onDrop = { card, at, place ->
            scope.launch {
                val pose = poses[card]
                pose?.at?.snapTo(at)
                held = null
                pose?.at?.animateTo(place, spring(.8f, Spring.StiffnessMedium))
            }
        },
    )

    GameButton(
        "Ranger", Modifier.align(Alignment.TopEnd).offset((-14).dp, 12.dp).zIndex(36f), Tone.BLEU, minHeight = 44.dp, fontSize = 15.sp, padding = 14.dp,
    ) {
        // Un appui sur deux : par combinaisons, puis par couleurs.
        order = if (bySuit) v.hand.sorted() else sortByMelds(v.hand)
        bySuit = !bySuit
    }

    Column(Modifier.offset(720.dp, 244.dp).width(116.dp).zIndex(36f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val w = Modifier.fillMaxWidth()
        if (deal.done) when {
            v.canPass -> {
                ActionButton("Prendre", Glow.EMERAUDE, w) { vm.act("take") }
                ActionButton("Passer", Glow.AZUR, w) { endTurn("pass") }
            }
            v.canDiscard -> {
                val chosen = remember(v.hand, picked) { Melds.knockCard(v.hand, v.taken, preferred = picked) }
                if (chosen == null) Spacer(Modifier.height(62.dp)) else {
                    val dead = remember(chosen, v.hand) { Melds.best(v.hand - chosen).deadwood }
                    ActionButton(if (dead == 0) "Gin !" else "Frapper", Glow.FEU, w, if (dead == 0) null else "à $dead ${if (dead > 1) "points" else "point"}") {
                        selected = null
                        launchFromHand(chosen)
                        endTurn("knock", chosen)
                    }
                }
                if (picked != null) ActionButton("Rejeter", Glow.ROSE, w) {
                    launchFromHand(picked)
                    selected = null
                    endTurn("discard", picked)
                }
            }
        }
    }
}

private fun Offset.toPixels(density: Float) = IntOffset((x * density).roundToInt(), (y * density).roundToInt())

/**
 * Tous les gestes de la table, sur une seule couche. On cherche la carte visible sous le doigt, avec de la
 * marge autour : viser un peu à côté prend la carte la plus proche au lieu d'une autre.
 */
@Composable
private fun HandGestures(
    enabled: Boolean, view: GinView, hand: List<Int>, held: Held?,
    onHold: (Held?) -> Unit, onOrder: (List<Int>) -> Unit, onTap: (Int) -> Unit, onTapPile: (stock: Boolean) -> Unit,
    onDrawTo: (stock: Boolean, place: Int, at: Offset) -> Unit, onThrow: (Int, Offset) -> Unit, onDrop: (Int, Offset, Offset) -> Unit,
) {
    if (!enabled) return
    // Le geste vit plus longtemps qu'une recomposition : on lit toujours la version à jour.
    val v by rememberUpdatedState(view)
    val cards by rememberUpdatedState(hand)
    val hold by rememberUpdatedState(onHold)
    val reorder by rememberUpdatedState(onOrder)
    val tap by rememberUpdatedState(onTap)
    val tapPile by rememberUpdatedState(onTapPile)
    val drawTo by rememberUpdatedState(onDrawTo)
    val throwAway by rememberUpdatedState(onThrow)
    val drop by rememberUpdatedState(onDrop)
    Box(
        Modifier.fillMaxSize().zIndex(35f).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // L'échelle se lit à chaque geste. Retenue au démarrage, elle serait celle de l'écran encore vertical
                // d'une partie reprise, et plus aucune carte ne répondrait après la rotation.
                val unit = density
                val p = down.position / unit
                val index = cardAt(p, cards.size)
                val stock = p.x < (STOCK.x + PILE_W + DISCARD.x) / 2
                val onPile = index == null && p.x in STOCK.x - 14f..DISCARD.x + PILE_W + 14f && p.y in STOCK.y - 14f..STOCK.y + PILE_H + 14f &&
                    (if (stock) v.canDraw else v.canTake)
                if (index == null && !onPile) return@awaitEachGesture

                val card = if (onPile) (if (stock) null else v.top) else cards[index!!]
                // Le point de la carte tenu par le doigt ne bouge pas pendant le glissement.
                val home = if (onPile) (if (stock) STOCK else DISCARD) else slot(index!!, cards.size).first
                val grip = Offset((p.x - home.x).coerceIn(6f, HAND_W - 6f), (p.y - home.y).coerceIn(6f, HAND_H - 6f))
                val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                if (start == null) {
                    if (currentEvent.changes.all { !it.pressed }) if (onPile) tapPile(stock) else card?.let(tap)
                    return@awaitEachGesture
                }
                val h = Held(card, onPile, start.position / unit - grip)
                hold(h)
                drag(down.id) { change ->
                    change.consume()
                    h.at = change.position / unit - grip
                    // Les voisines s'écartent pendant qu'on déplace la carte.
                    if (!onPile && card != null && card in cards && h.at.y > THROW_Y) {
                        val to = nearest(h.at.x, cards.size)
                        if (cards.indexOf(card) != to) reorder((cards - card).toMutableList().apply { add(to, card) })
                    }
                }
                when {
                    onPile -> if (h.at.y > PULL_Y && (if (stock) v.canDraw else v.canTake)) {
                        drawTo(stock, nearest(h.at.x, cards.size + 1), h.at)
                    } else hold(null) // Relâchée trop tôt : elle reste sur sa pile.
                    card != null && card in cards -> {
                        if (h.at.y < THROW_Y && v.canDiscard && card != v.taken) throwAway(card, h.at)
                        else drop(card, h.at, slot(cards.indexOf(card), cards.size).first)
                    }
                    else -> hold(null)
                }
            }
        }
    )
}

/** Agrandissement d'une carte tenue par le doigt. */
private const val HELD_ZOOM = 1.06f

/** Au-dessus de cette ligne, une carte de ma main lâchée est rejetée. */
private const val THROW_Y = 196f

/** Sous cette ligne, une carte tirée d'une pile est prise. */
private const val PULL_Y = 176f

/** Carte de ma main visible au point [p], ou la plus proche s'il est juste à côté. */
private fun cardAt(p: Offset, count: Int): Int? {
    if (count == 0) return null
    /** Bord gauche de la carte [i] à la hauteur du doigt, en tenant compte de son inclinaison. */
    fun left(i: Int): Float {
        val (at, tilt) = slot(i, count)
        return at.x + kotlin.math.tan(Math.toRadians(tilt.toDouble())).toFloat() * (at.y + HAND_H - p.y)
    }
    val margin = 26f
    if (p.x < left(0) - margin || p.x > left(count - 1) + HAND_W + margin) return null
    // Une carte recouvre la précédente : c'est la dernière dont le bord gauche est dépassé.
    val i = (count - 1 downTo 0).firstOrNull { p.x >= left(it) } ?: 0
    return i.takeIf { p.y > slot(i, count).first.y - margin }
}

private fun nearest(x: Float, count: Int) = (0 until count).minBy { abs(slot(it, count).first.x - x) }

/** Contour électrique autour de chaque combinaison formée : halo, trait brillant et arc qui crépite. */
@Composable
private fun MeldGlow(groups: List<List<Int>>, hand: List<Int>, poses: Map<Int, Pose>, held: Held?) {
    if (groups.isEmpty()) return
    val time by rememberInfiniteTransition(label = "electrique").animateFloat(0f, 1f, infiniteRepeatable(tween(4_000, easing = LinearEasing)), label = "temps")
    Canvas(Modifier.fillMaxSize().zIndex(26f)) {
        val u = density
        groups.forEachIndexed { g, cards ->
            // Tant qu'une carte du groupe est au bout du doigt, on ne l'entoure pas.
            if (held != null && held.card in cards) return@forEachIndexed
            // Ni tant qu'elles rejoignent leur place : le contour s'allume quand le groupe est formé.
            if (cards.any { c -> ((poses[c] ?: return@forEachIndexed).at.value - slot(hand.indexOf(c), hand.size).first).getDistance() > 30f }) return@forEachIndexed
            val color = Palette.Combinaisons[g % Palette.Combinaisons.size]
            val outline = Path()
            for (card in cards) outline.op(outline, shape(card, hand, poses, u) ?: return@forEachIndexed, PathOperation.Union)
            // Les cartes suivantes recouvrent la dernière du groupe : le contour ne suit que la partie visible.
            val end = hand.indexOf(cards.last())
            for (next in hand.drop(end + 1).take(2)) {
                if (next != held?.card) shape(next, hand, poses, u)?.let { outline.op(outline, it, PathOperation.Difference) }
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
private fun shape(card: Int, hand: List<Int>, poses: Map<Int, Pose>, u: Float): Path? {
    val at = poses[card]?.at?.value ?: return null
    val tilt = slot(hand.indexOf(card), hand.size).second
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

/** Couche des cartes posées à plat : légèrement couchées, dans la perspective de la table. */
internal fun Modifier.onFelt(rotation: Float = 0f, pitch: Float = 22f) = graphicsLayer {
    rotationX = pitch
    rotationZ = rotation
    cameraDistance = 14f * density
}

@Composable
private fun Piles(v: GinView, deal: Deal, launches: Map<Int, Launch>, lifted: Held?) {
    val glow = rememberInfiniteTransition(label = "halo").animateFloat(.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "halo")
    val halo = Palette.Or.copy(alpha = glow.value)
    val size = Modifier.size(PILE_W.dp, PILE_H.dp)

    // Talon : la tranche diminue avec le nombre de cartes.
    Box(
        Modifier.offset(STOCK.x.dp, STOCK.y.dp).semantics { contentDescription = "Talon, ${v.stock} cartes" },
        contentAlignment = Alignment.Center,
    ) {
        val left = v.stock + deal.pending
        val layers = 1 + left / 6
        for (i in layers downTo 1) CardBack(size.offset(y = (i * 1.6f).dp).onFelt())
        CardBack(size.onFelt(), border = if (v.canDraw) halo else null)
        PointsText("$left", 24f)
    }

    // Dernière carte déjà posée : la soulever puis la relâcher ne doit pas rejouer son arrivée.
    val landed = remember { intArrayOf(-1) }
    Box(Modifier.offset(DISCARD.x.dp, DISCARD.y.dp)) {
        v.under?.let { CardFace(it, size.onFelt(-6f)) } ?: Spacer(size)
        v.top?.takeIf { deal.turned && lifted?.card != it }?.let { top ->
            key(v.handNo, top) {
                val thrown = (v.eventType == "discard" || v.eventType == "knock") && v.eventCard == top
                // Première carte de la manche : elle vient du talon et se retourne.
                val turned = v.eventType == "deal" && deal.animated
                // La carte repart exactement comme elle était tenue, puis se redresse et se couche sur le tapis.
                val center = Offset(PILE_W / 2, PILE_H / 2)
                val from = remember {
                    if (turned) Launch(STOCK + center, 3f, 1.15f)
                    else if (thrown && v.eventWho != v.me) Launch(OPPONENT + center, 0f, .5f)
                    else launches[top] ?: Launch(DISCARD + center, 3f, 1f)
                }
                val move = remember { Animatable(if ((thrown || turned) && landed[0] != v.handNo * 100 + top) 1f else 0f) }
                LaunchedEffect(Unit) {
                    move.animateTo(0f, tween(if (turned) 420 else 330))
                    landed[0] = v.handNo * 100 + top
                }
                val hidden = turned && move.value > .5f
                val pose = size.graphicsLayer {
                        translationX = (from.center.x - DISCARD.x - center.x) * move.value * density
                        translationY = (from.center.y - DISCARD.y - center.y) * move.value * density
                        val zoom = 1f + move.value * (from.zoom - 1f)
                        scaleX = zoom
                        scaleY = zoom
                        if (turned) rotationY = if (hidden) (1f - move.value) * 180f else move.value * -180f
                        cameraDistance = 16f * density
                    }.onFelt(3f + move.value * (from.tilt - 3f), pitch = 22f * (1f - move.value))
                if (hidden) CardBack(pose) else CardFace(top, pose, border = if (v.canTake && deal.done) halo else null)
            }
        }
    }
}

@Composable
private fun OpponentHand(count: Int, deal: Deal) = repeat(count) { i ->
    key(deal, i) { if (deal.reached(i)) OpponentCard(i, count, deal) }
}

@Composable
private fun OpponentCard(i: Int, count: Int, deal: Deal) {
    val (place, tilt) = opponentSlot(i, count)
    // 1 = sur le talon, 0 = dans sa main.
    val move = remember { Animatable(if (deal.done) 0f else 1f) }
    LaunchedEffect(Unit) { move.animateTo(0f, tween(380)) }
    CardBack(
        Modifier.offset(place.x.dp, place.y.dp).size(34.dp, 48.dp).graphicsLayer {
            translationX = (STOCK.x + PILE_W / 2 - 17f - place.x) * move.value * density
            translationY = (STOCK.y + PILE_H / 2 - 24f - place.y) * move.value * density
            scaleX = 1f + move.value
            scaleY = 1f + move.value
            rotationZ = tilt * (1f - move.value)
        }
    )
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
    card: Int, index: Int, count: Int, pose: Pose, held: Held?, selected: Boolean, fresh: Boolean,
    /** La carte est en train d'être distribuée : trajet plus lent et plus régulier. */
    served: Boolean,
) {
    val (place, tilt) = slot(index, count)
    val target = if (selected) place - Offset(0f, 22f) else place
    val angle by animateFloatAsState(if (pose.dealt && held == null) tilt else 0f, label = "inclinaison")

    // Le retournement vit à part : ranger la main pendant qu'une carte arrive ne doit pas l'arrêter à mi-course.
    LaunchedEffect(pose) {
        if (pose.flip.value > 0f) {
            if (served) delay(140)
            pose.flip.animateTo(0f, tween(if (served) 260 else 300))
        }
    }
    LaunchedEffect(target) {
        if (!pose.dealt) {
            pose.dealt = true
            if (served) {
                pose.at.animateTo(target, tween(400))
                return@LaunchedEffect
            }
        }
        pose.at.animateTo(target, spring(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow))
    }

    val m = Modifier.zIndex(if (held != null) 30f else if (pose.dealt) 1f + index * .1f else 12f - index * .1f)
        .offset { (held?.at ?: pose.at.value).toPixels(density) }
        .size(HAND_W.dp, HAND_H.dp)
        .graphicsLayer {
            transformOrigin = TransformOrigin(.5f, 1f)
            rotationZ = angle
            rotationY = pose.flip.value
            cameraDistance = 16f * density
            val lift = if (held != null) HELD_ZOOM else 1f
            scaleX = lift
            scaleY = lift
        }
    if (pose.flip.value > 90f) CardBack(m)
    else CardFace(card, m, border = if (selected || held != null) Palette.Or else if (fresh) Color(0xFF1FA8FF) else null)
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
        "discard", "knock" -> if (mine) "Tu as rejeté : $card" else "$opponent a rejeté : $card"
        else -> null
    }
    return if (v.eventAuto && text != null) "Temps écoulé. $text" else text
}

// ---------------------------------------------------------------- Chrono, joueurs, menu

/** Chronomètre cerclé de laiton. L'arc se vide, puis vire au rouge sur la fin. */
@Composable
private fun Dial(clock: Clock, turn: Any, mine: Boolean, visible: Boolean, frozen: Boolean, onTick: () -> Unit) {
    var left by remember(clock, turn) { mutableFloatStateOf(clock.remaining().toFloat()) }
    LaunchedEffect(clock, turn, frozen) {
        var lastTick = Int.MAX_VALUE
        while (clock.running && !frozen && left > 0f) {
            delay(60)
            left = clock.remaining().toFloat()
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
internal fun BoxScope.TableMenu(vm: AppViewModel, game: GameDef, onClose: () -> Unit, onLeave: () -> Unit) {
    val sound by vm.effects.sound.collectAsState()
    val vibration by vm.effects.vibration.collectAsState()
    // Mon chrono m'attend pendant que je lis.
    DisposableEffect(vm) {
        vm.menuOpen(true)
        onDispose { vm.menuOpen(false) }
    }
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
            Rules(game)
        }
    }
}
