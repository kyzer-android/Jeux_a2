package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.kyzer.jeuxa2.scene.Fan
import com.kyzer.jeuxa2.scene.HandOrder
import com.kyzer.jeuxa2.scene.LEAVE_Y
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.ceil

// Positions sur la scène de 844 x 390 (coin haut gauche des cartes). Les piles tombent sur les deux anneaux du tapis.
internal val STOCK = Offset(341f, 134f)
internal val DISCARD = Offset(431f, 134f)
private val OPPONENT = Offset(386f, 40f)
internal const val PILE_W = 72f
internal const val PILE_H = 102f
private val FAN = Fan()

/** Emplacement et inclinaison de la carte [i] d'une main de [n] cartes tenue en éventail. */
internal fun slot(i: Int, n: Int): Pair<Offset, Float> = FAN.slot(i, n).let { Offset(it.x, it.y) to it.tilt }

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

/** Une carte de ma main au moment où elle part vers la défausse : centre, inclinaison et taille, pour repartir de là. */
private class Launch(val center: Offset, val tilt: Float, val zoom: Float)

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
    val hand = remember(order, v.hand) { HandOrder.arrange(order, v.hand, landing?.first) }
    // Une carte piochée garde la place où elle a été posée.
    LaunchedEffect(v.hand) { if (landing != null && v.canDiscard) { order = hand; landing = null } }

    val picked = selected?.takeIf { it in v.hand && it != v.taken && v.canDiscard }
    val best = remember(v.hand) { Melds.best(v.hand) }
    val groups = remember(hand) { Melds.arranged(hand).map { hand.slice(it) } }
    // Les positions appartiennent à la table, pas aux cartes affichées : changer de place dans la main ne les perd pas.
    val poses = remember(deal) { mutableMapOf<Int, Pose>() }
    LaunchedEffect(v.hand) { poses.keys.retainAll(v.hand.toSet()) }

    /** Point de départ d'une carte que je rejette. */
    val launches = remember { mutableMapOf<Int, Launch>() }
    fun launchFromHand(card: Int) {
        val at = poses[card]?.at?.value ?: return
        launches[card] = Launch(at + Offset(HAND_W / 2, HAND_H / 2), slot(hand.indexOf(card), hand.size).second, HAND_W / PILE_W)
    }

    // Branche d'essai seulement : dit au robot ce qui est à l'écran.
    LaunchedEffect(v, deal.done, hand) {
        val j = org.json.JSONObject().put("game", "gin-rami").put("dealt", deal.done).put("mine", v.myTurn).put("hand", v.handNo).put("main", org.json.JSONArray(hand)).put("end", v.result != null)
            .put("pass", v.canPass).put("draw", v.canDraw).put("take", v.canTake).put("throw", v.canDiscard).put("taken", v.taken ?: -1).put("drawn", v.drawn ?: -1).put("top", v.top ?: -1).put("move", v.stock * 100 + v.hand.size * 10 + v.turn)
        android.util.Log.i("TABLE", j.toString())
    }

    OpponentHand(v.oppCount, deal)
    Piles(v, deal, launches, lifted = held?.takeIf { !it.mine })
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
                FAN, i, hand.size,
                poses.getOrPut(card) { Pose(landing?.second ?: if (card == v.taken) DISCARD else STOCK, faceUp = card == v.taken) },
                held?.takeIf { it.mine && it.card == card }, raised = card == picked, edge = FreshEdge.takeIf { card == v.drawn }, served = !deal.done,
                back = { CardBack(it) }, face = { m, edge -> CardFace(card, m, border = edge) },
            )
        }
    }
    if (deal.done) MeldGlow(FAN, groups, hand, poses, held?.takeIf { it.mine })

    // La carte tirée d'une pile, sous le doigt.
    held?.takeIf { !it.mine }?.let { h ->
        val m = Modifier.zIndex(34f).heldAt(h)
        if (h.card == null) CardBack(m) else CardFace(h.card, m, border = Palette.Or)
    }

    if (deal.done) HandGestures(
        FAN, hand, z = 35f,
        loose = { p ->
            val stock = p.x < (STOCK.x + PILE_W + DISCARD.x) / 2
            val near = p.x in STOCK.x - 14f..DISCARD.x + PILE_W + 14f && p.y in STOCK.y - 14f..STOCK.y + PILE_H + 2f
            if (!near || !(if (stock) v.canDraw else v.canTake)) null
            else if (stock) Loose("stock", STOCK, drag = true) else Loose("take", DISCARD, drag = true, card = v.top)
        },
        onHold = { held = it },
        onOrder = { order = it },
        onTap = { card -> selected = if (selected == card) null else card },
        onTapLoose = { pile -> landing = null; vm.act(pile) },
        onRelease = { h ->
            val card = h.card!!
            val away = h.at.y < LEAVE_Y && v.canDiscard && card != v.taken
            poses[card] = Pose.dropped(h.at, parked = away)
            held = null
            if (away) {
                launches[card] = Launch(h.at + Offset(HAND_W / 2, HAND_H * .47f), 0f, HELD_ZOOM * HAND_W / PILE_W)
                selected = null
                endTurn("discard", card)
            }
        },
        onDrop = { h, place ->
            // Relâchée trop tôt, elle reste sur sa pile.
            held = null
            if (place != null) {
                landing = place to h.at
                vm.act(h.id)
            }
        },
    )
    // Sans réponse de l'autre téléphone, la carte lâchée revient dans la main.
    LaunchedEffect(frozen) { if (!frozen) poses.values.forEach { it.parked = false } }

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
