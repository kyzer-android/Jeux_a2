package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import com.kyzer.jeuxa2.ginrami.GinResult
import com.kyzer.jeuxa2.ginrami.GinRules
import com.kyzer.jeuxa2.ginrami.GinView
import com.kyzer.jeuxa2.ginrami.Melds
import com.kyzer.jeuxa2.ginrami.Phase
import com.kyzer.jeuxa2.ginrami.cardName
import com.kyzer.jeuxa2.ginrami.rank

private const val PER_ROW = 6
private val PileWidth = 72.dp
private val PileHeight = 102.dp

@Composable
fun GinTable(
    v: GinView,
    opponent: String,
    connected: Boolean,
    act: (type: String, card: Int) -> Unit,
    onLeave: () -> Unit,
) {
    // Ordre choisi par le joueur. Purement local : l'autre n'en sait rien.
    var order by remember { mutableStateOf(sortByMelds(v.hand)) }
    var bySuit by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    val hand = remember(order, v.hand) { reconcile(order, v.hand) }
    val picked = selected?.takeIf { it in v.hand && it != v.taken && v.canDiscard }
    val best = remember(v.hand) { Melds.best(v.hand) }
    val groups = remember(best) {
        best.melds.flatMapIndexed { i, meld -> meld.map { it to i } }.toMap()
    }
    val over = v.phase == Phase.HAND_OVER || v.phase == Phase.MATCH_OVER
    val throwCard: (Int) -> Unit = { c -> selected = null; act("discard", c) }

    if (over && v.result != null) {
        ResultScreen(v, v.result, opponent, connected, { act("ready", -1) }, onLeave)
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Header(v, opponent, connected, onLeave)
        OpponentHand(v.oppCount)

        Column(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Pile("Talon : ${v.stock}", active = v.canDraw, onClick = { act("stock", -1) }) { border ->
                    CardBack(Modifier.fillMaxSize(), border)
                }
                Pile("Défausse", active = v.canTake, onClick = { act("take", -1) }) { border ->
                    if (v.top != null) CardFace(v.top, Modifier.fillMaxSize(), border)
                    else Box(Modifier.fillMaxSize().border(1.dp, Palette.Relief, RoundedCornerShape(8.dp)))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                lastMove(v, opponent)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Discret, textAlign = TextAlign.Center)
                }
                Text(
                    prompt(v, opponent), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    color = if (v.myTurn) Palette.Safran else Palette.Creme,
                )
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Points morts : ${best.deadwood}")
            TextButton({
                bySuit = !bySuit
                order = if (bySuit) v.hand.sorted() else sortByMelds(v.hand)
            }) { Text(if (bySuit) "Ranger par combinaisons" else "Ranger par couleurs") }
        }
        Hand(
            cards = hand,
            groups = groups,
            selected = picked,
            fresh = v.drawn,
            onTap = { c -> selected = if (selected == c) null else c },
            onMove = { c, to -> order = (hand - c).toMutableList().apply { add(to.coerceIn(0, size), c) } },
            onThrow = { c -> if (v.canDiscard && c != v.taken) throwCard(c) },
        )
        Spacer(Modifier.height(10.dp))
        Actions(v, picked, connected, act, throwCard) { c -> selected = null; act("knock", c) }
    }
}

// -------------------------------------------------------------------- Haut de table

@Composable
private fun Header(v: GinView, opponent: String, connected: Boolean, onLeave: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Toi ${v.scores[v.me]}", Modifier.weight(1f), fontWeight = FontWeight.Bold,
            color = if (v.myTurn) Palette.Safran else Palette.Creme,
        )
        TextButton(onLeave) { Text("Quitter") }
        Text(
            "$opponent ${v.scores[1 - v.me]}", Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End,
            color = if (v.myTurn) Palette.Creme else Palette.Safran, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    if (!connected) Disconnected(opponent)
}

@Composable
private fun Disconnected(opponent: String) = Text(
    "Connexion perdue avec $opponent. La partie reprendra toute seule dès son retour.",
    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Relief).padding(10.dp),
    color = Palette.Alerte, style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun OpponentHand(count: Int) = Row(
    Modifier.fillMaxWidth().padding(top = 6.dp),
    horizontalArrangement = Arrangement.spacedBy((-12).dp, Alignment.CenterHorizontally),
) {
    repeat(count) { CardBack(Modifier.size(32.dp, 45.dp)) }
}

@Composable
private fun Pile(label: String, active: Boolean, onClick: () -> Unit, card: @Composable (androidx.compose.ui.graphics.Color?) -> Unit) =
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(PileWidth, PileHeight).clickable(enabled = active, onClickLabel = label, onClick = onClick)) {
            card(if (active) Palette.Safran else null)
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.Discret)
    }

private fun prompt(v: GinView, opponent: String) = when {
    !v.myTurn -> "Au tour de $opponent"
    v.phase == Phase.OFFER -> "Prends la carte retournée, ou passe"
    v.phase == Phase.DRAW && v.mustStock -> "Pioche au talon"
    v.phase == Phase.DRAW -> "Pioche une carte"
    else -> "Choisis une carte à rejeter"
}

private fun lastMove(v: GinView, opponent: String): String? {
    val mine = v.eventWho == v.me
    val card = v.eventCard?.cardName
    return when (v.eventType) {
        "deal" -> if (mine) "Tu as donné" else "$opponent a donné"
        "pass" -> if (mine) "Tu as passé" else "$opponent a passé"
        "take" -> if (mine) "Tu as pris : $card" else "$opponent a pris : $card"
        "stock" -> if (mine) v.drawn?.let { "Tu as pioché : ${it.cardName}" } else "$opponent a pioché au talon"
        "discard" -> if (mine) "Tu as rejeté : $card" else "$opponent a rejeté : $card"
        else -> null
    }
}

// -------------------------------------------------------------------- Main du joueur

/** Garde l'ordre du joueur et met les nouvelles cartes à la fin. Nouvelle donne : tri automatique. */
private fun reconcile(order: List<Int>, hand: List<Int>): List<Int> {
    val kept = order.filter { it in hand }
    return if (kept.size < hand.size - 1) sortByMelds(hand) else kept + (hand - kept.toSet())
}

private fun sortByMelds(hand: List<Int>): List<Int> = Melds.best(hand).let { a ->
    a.melds.flatten() + a.rest.sortedBy { it.rank }
}

@Composable
private fun Hand(
    cards: List<Int>,
    groups: Map<Int, Int>,
    selected: Int?,
    fresh: Int?,
    onTap: (Int) -> Unit,
    onMove: (card: Int, to: Int) -> Unit,
    onThrow: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 5.dp
        val cardWidth = minOf((maxWidth - gap * (PER_ROW - 1)) / PER_ROW, 84.dp)
        val cardHeight = cardWidth * 1.4f
        val lift = 8.dp
        val density = LocalDensity.current

        /** Position de l'emplacement [i], chaque rangée étant centrée. */
        fun slot(i: Int): IntOffset = with(density) {
            val row = i / PER_ROW
            val inRow = minOf(cards.size - row * PER_ROW, PER_ROW)
            val rowWidth = cardWidth * inRow + gap * (inRow - 1)
            val x = (maxWidth - rowWidth) / 2 + (cardWidth + gap) * (i % PER_ROW)
            IntOffset(x.roundToPx(), (lift + (cardHeight + gap) * row).roundToPx())
        }

        Box(Modifier.fillMaxWidth().height(lift + cardHeight * 2 + gap)) {
            cards.forEachIndexed { i, card ->
                key(card) {
                    val home = slot(i) - IntOffset(0, if (card == selected) with(density) { lift.roundToPx() } else 0)
                    val position by animateIntOffsetAsState(home, label = "carte")
                    var drag by remember { mutableStateOf<Offset?>(null) }

                    // Les gestes vivent plus longtemps qu'une recomposition : on lit toujours la version à jour.
                    val drop by rememberUpdatedState { d: Offset ->
                        val at = home + d.round()
                        if (at.y < -with(density) { cardHeight.roundToPx() } / 2) onThrow(card)
                        else onMove(card, cards.indices.minBy { (slot(it) - at).squared() })
                    }
                    val tap by rememberUpdatedState { onTap(card) }

                    CardFace(
                        card,
                        Modifier
                            .zIndex(if (drag != null) 1f else 0f)
                            .offset { drag?.let { home + it.round() } ?: position }
                            .size(cardWidth, cardHeight)
                            .pointerInput(card) { detectTapGestures { tap() } }
                            .pointerInput(card) {
                                detectDragGestures(
                                    onDragStart = { drag = Offset.Zero },
                                    onDragCancel = { drag = null },
                                    onDragEnd = { drag?.let { drop(it) }; drag = null },
                                ) { change, amount ->
                                    change.consume()
                                    drag = (drag ?: Offset.Zero) + amount
                                }
                            },
                        border = when (card) {
                            selected -> Palette.Safran
                            fresh -> Palette.Combinaisons[0] // carte tout juste piochée
                            else -> null
                        },
                        band = groups[card]?.let { Palette.Combinaisons[it % Palette.Combinaisons.size] },
                    )
                }
            }
        }
    }
}

private fun IntOffset.squared() = x.toLong() * x + y.toLong() * y

@Composable
private fun Actions(
    v: GinView,
    picked: Int?,
    connected: Boolean,
    act: (String, Int) -> Unit,
    onDiscard: (Int) -> Unit,
    onKnock: (Int) -> Unit,
) = Row(Modifier.fillMaxWidth().height(50.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val half = Modifier.weight(1f)
    when {
        v.canPass -> {
            SecondButton("Passer", half) { act("pass", -1) }
            MainButton("Prendre", half) { act("take", -1) }
        }
        v.canDraw -> {
            SecondButton("Défausse", half, enabled = v.canTake) { act("take", -1) }
            MainButton("Talon", half) { act("stock", -1) }
        }
        v.canDiscard -> {
            val dead = remember(v.hand, picked) { picked?.let { Melds.best(v.hand - it).deadwood } }
            SecondButton("Rejeter", half, enabled = picked != null) { picked?.let(onDiscard) }
            MainButton(
                when {
                    dead == null -> "Frapper"
                    dead == 0 -> "Gin !"
                    else -> "Frapper à $dead"
                },
                half, enabled = dead != null && dead <= GinRules.KNOCK_MAX,
            ) { picked?.let(onKnock) }
        }
    }
}

// -------------------------------------------------------------------- Fin de main

@Composable
private fun ResultScreen(
    v: GinView,
    r: GinResult,
    opponent: String,
    connected: Boolean,
    onReady: () -> Unit,
    onLeave: () -> Unit,
) {
    val won = r.winner == v.me
    val matchOver = v.phase == Phase.MATCH_OVER
    val winner = if (won) "Tu marques" else "$opponent marque"

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!connected) Disconnected(opponent)
            Text(
                when {
                    matchOver -> if (won) "Tu gagnes la partie !" else "$opponent gagne la partie"
                    r.type == "void" -> "Main nulle"
                    r.type == "gin" -> "Gin !"
                    r.type == "undercut" -> "Contre !"
                    else -> "Frappe réussie"
                },
                style = MaterialTheme.typography.displaySmall,
                color = if (won) Palette.Safran else Palette.Creme,
            )
            Text(
                when (r.type) {
                    "void" -> "Le talon est épuisé : personne ne marque."
                    "gin" -> "$winner ${r.points} points : ${r.defenderDead} points morts et ${GinRules.GIN_BONUS} de bonus."
                    "undercut" -> "$winner ${r.points} points : l'écart de ${r.knockerDead - r.defenderDead} et ${GinRules.UNDERCUT_BONUS} de bonus."
                    else -> "$winner ${r.points} points : ${r.defenderDead} moins ${r.knockerDead}."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Tapis).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                Score("Toi", v.scores[v.me])
                Score(opponent, v.scores[1 - v.me])
            }
            if (r.knocker >= 0) {
                val knocker = if (r.knocker == v.me) "Ta main" else "Main de $opponent"
                val defender = if (r.knocker == v.me) "Main de $opponent" else "Ta main"
                Shown("$knocker : ${r.knockerDead} points morts", r.knockerMelds, r.knockerRest)
                Shown("$defender : ${r.defenderDead} points morts", r.defenderMelds, r.defenderRest)
                if (r.laidOff.isNotEmpty()) Shown("Cartes ajoutées aux combinaisons adverses", listOf(r.laidOff), emptyList())
            }
        }
        Spacer(Modifier.height(10.dp))
        val waiting = v.me in v.ready
        MainButton(
            when {
                waiting -> "En attente de $opponent…"
                matchOver -> "Revanche"
                else -> "Main suivante"
            },
            Modifier.fillMaxWidth(), enabled = !waiting, onClick = onReady,
        )
        TextButton(onLeave, Modifier.align(Alignment.CenterHorizontally)) { Text("Quitter") }
    }
}

@Composable
private fun Score(name: String, score: Int) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(name, color = Palette.Discret, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text("$score", style = MaterialTheme.typography.headlineMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Shown(title: String, melds: List<List<Int>>, rest: List<Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            melds.forEachIndexed { i, m -> SmallCards(m, Palette.Combinaisons[i % Palette.Combinaisons.size]) }
            if (rest.isNotEmpty()) SmallCards(rest.sortedBy { it.rank }, null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmallCards(cards: List<Int>, band: androidx.compose.ui.graphics.Color?, width: Dp = 38.dp) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        cards.forEach { CardFace(it, Modifier.width(width).height(width * 1.4f), band = band) }
    }
