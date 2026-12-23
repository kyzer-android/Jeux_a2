package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.core.Clock
import com.kyzer.jeuxa2.core.Effects
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.ramicube.Board
import com.kyzer.jeuxa2.ramicube.Rack
import com.kyzer.jeuxa2.ramicube.RamiBot
import com.kyzer.jeuxa2.ramicube.RamiPhase
import com.kyzer.jeuxa2.ramicube.RamiResult
import com.kyzer.jeuxa2.ramicube.RamiRules
import com.kyzer.jeuxa2.ramicube.RamiView
import com.kyzer.jeuxa2.ramicube.RamicubeDef
import com.kyzer.jeuxa2.ramicube.Referee
import com.kyzer.jeuxa2.ramicube.Rows
import com.kyzer.jeuxa2.ramicube.Sets
import com.kyzer.jeuxa2.ramicube.Verdict
import com.kyzer.jeuxa2.ramicube.json
import com.kyzer.jeuxa2.ramicube.penalty
import com.kyzer.jeuxa2.ramicube.tiles
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.roundToInt

// Zones de la scène de 844 x 390 : la table au centre, le chevalet dessous, les joueurs à gauche, les actions à droite.
private const val TABLE_X = 112f
private const val TABLE_Y = 9f
private const val TABLE_W = 624f
private const val TABLE_H = 256f
private const val RACK_Y = 277f
private const val RACK_FLOOR = 56f

/** D'où viennent les tuiles : la pioche, à droite, et la place de l'adversaire, en haut à gauche. */
private val POOL = Offset(768f, 268f)
private val SEAT = Offset(20f, 20f)

/** Place et largeur d'une tuile à l'écran. */
private data class Spot(val at: Offset, val w: Float)

/** Une combinaison à l'écran, pour savoir où tombe une tuile. */
private class SetBox(val row: Int, val set: Int, val left: Float, val right: Float, val tiles: List<Int>)

/** Où ira la tuile tenue si on la lâche ici. */
private sealed interface Drop {
    /** Les tuiles qui bougent : celle que l'on tient, ou toute la combinaison formée à laquelle elle appartient. */
    val tiles: List<Int>

    data class OnRack(val slot: Int, override val tiles: List<Int>) : Drop
    data class InSet(val row: Int, val set: Int, val at: Int, override val tiles: List<Int>) : Drop
    data class Apart(val row: Int, val index: Int, override val tiles: List<Int>) : Drop
}

/** Tout ce qui est affiché, avec sa place exacte. */
private class Scene(val rows: Rows, val line: List<Int?>) {
    private val fitted = Board.fit(rows)
    private val zoom = fitted.second
    val tileW = TABLE_W / zoom.columns
    val tileH = tileW * TILE_RATIO
    val pitch = TABLE_H / zoom.rows
    val rowCount = zoom.rows
    val columns = (line.size / Rack.FLOORS).coerceAtLeast(1)
    val slotW = TABLE_W / columns
    val rackW = minOf(slotW, 39f)
    val spots = HashMap<Int, Spot>()
    val boxes = mutableListOf<SetBox>()

    init {
        rows.forEachIndexed { r, row ->
            var x = TABLE_X + (TABLE_W - Board.width(row.filter { it.isNotEmpty() }) * tileW) / 2
            row.forEachIndexed { s, set ->
                if (set.isNotEmpty()) {
                    set.forEachIndexed { i, t -> spots[t] = Spot(Offset(x + i * tileW, rowY(r)), tileW) }
                    boxes += SetBox(r, s, x, x + set.size * tileW, set)
                    x += (set.size + Board.GAP) * tileW
                }
            }
        }
        line.forEachIndexed { i, t -> if (t != null) spots[t] = slotSpot(i) }
    }

    fun rowY(row: Int) = TABLE_Y + row * pitch + (pitch - tileH) / 2
    fun slotSpot(i: Int) = Spot(Offset(TABLE_X + i % columns * slotW + (slotW - rackW) / 2, RACK_Y + i / columns * RACK_FLOOR + 2f), rackW)

    fun slotAt(p: Offset): Int {
        val column = ((p.x - TABLE_X) / slotW).toInt().coerceIn(0, columns - 1)
        val floor = ((p.y - RACK_Y) / RACK_FLOOR).toInt().coerceIn(0, Rack.FLOORS - 1)
        return floor * columns + column
    }

    /** La tuile sous le doigt, ou la plus proche si l'on vise un peu à côté. */
    fun tileAt(p: Offset): Int? = spots.entries.map { (t, s) ->
        val dx = maxOf(s.at.x - p.x, 0f, p.x - s.at.x - s.w)
        val dy = maxOf(s.at.y - p.y, 0f, p.y - s.at.y - s.w * TILE_RATIO)
        t to dx * dx + dy * dy
    }.minByOrNull { it.second }?.takeIf { it.second <= 12f * 12f }?.first

    /**
     * [center] : milieu de la tuile tenue. [group] : la combinaison formée sur le chevalet qui la suit, ou la tuile seule.
     * [allowed] : cette combinaison de la table peut-elle recevoir une tuile ?
     */
    fun dropAt(center: Offset, tile: Int, group: List<Int>, mine: Boolean, allowed: (List<Int>) -> Boolean): Drop? {
        val alone = listOf(tile)
        // Sur le chevalet, on range tuile par tuile, même dans une combinaison formée.
        if (center.y > RACK_Y - 6f) return if (mine) Drop.OnRack(slotAt(center), alone) else null
        val row = ((center.y - TABLE_Y) / pitch).toInt().coerceIn(0, rowCount - 1)
        if (row >= rows.size) return Drop.Apart(rows.size, 0, group)
        val apart = Drop.Apart(row, boxes.filter { it.row == row && (it.left + it.right) / 2 < center.x }.maxOfOrNull { it.set + 1 } ?: 0, group)
        if (group.size > 1) {
            // Une combinaison entière va à part, sauf si l'on vise précisément une autre qui l'accepte.
            val box = boxes.firstOrNull { it.row == row && center.x in it.left..it.right }?.takeIf { allowed(it.tiles) } ?: return apart
            val moved = Board.accepted(box.tiles, group, tile) ?: return apart
            return Drop.InSet(row, box.set, ((center.x - box.left) / tileW).roundToInt().coerceIn(0, box.tiles.size), moved)
        }
        val near = boxes.filter { it.row == row && it.tiles != listOf(tile) }
            .map { it to maxOf(it.left - center.x, 0f, center.x - it.right) }.minByOrNull { it.second }
        if (near != null && near.second <= tileW * .8f && allowed(near.first.tiles))
            return Drop.InSet(row, near.first.set, ((center.x - near.first.left) / tileW).roundToInt().coerceIn(0, near.first.tiles.size), alone)
        return apart
    }

    /** Cadre qui s'éclaire là où la tuile va tomber : (coin, taille). */
    fun frame(drop: Drop): Pair<Offset, Size> = when (drop) {
        is Drop.OnRack -> slotSpot(drop.slot).let { it.at to Size(it.w, it.w * TILE_RATIO) }
        is Drop.InSet -> boxes.first { it.row == drop.row && it.set == drop.set }.let { b ->
            Offset(b.left - 4f, rowY(drop.row) - 4f) to Size(b.right - b.left + 8f, tileH + 8f)
        }
        is Drop.Apart -> {
            val before = boxes.lastOrNull { it.row == drop.row && it.set < drop.index }
            val after = boxes.firstOrNull { it.row == drop.row && it.set >= drop.index }
            val w = tileW * drop.tiles.size
            val x = if (before == null && after == null) TABLE_X + (TABLE_W - w) / 2
            else if (before == null) after!!.left - w - tileW * .4f
            else if (after == null) before.right + tileW * .4f
            else (before.right + after.left - w) / 2
            Offset(x.coerceIn(TABLE_X, maxOf(TABLE_X, TABLE_X + TABLE_W - w)), rowY(drop.row)) to Size(w, tileH)
        }
    }
}

/** Position animée d'une tuile. */
private class TilePose(start: Spot) {
    val at = Animatable(start.at, Offset.VectorConverter)
    val w = Animatable(start.w)
}

/** La tuile sous le doigt, et la combinaison [group] qui la suit quand elle passe sur la table. */
private class HeldTile(val tile: Int, val group: List<Int>, val w: Float, start: Offset) {
    var at by mutableStateOf(start)

    /** Place d'une tuile du groupe : à son rang, à côté de celle que l'on tient. */
    fun placeOf(t: Int) = at + Offset((group.indexOf(t) - group.indexOf(tile)) * w * HELD, 0f)

    companion object {
        /** Agrandissement d'une tuile tenue. */
        const val HELD = 1.12f
    }
}

@Composable
fun RamiTable(v: RamiView, s: SessionState.Playing, vm: AppViewModel, onLeave: () -> Unit) {
    val fx = vm.effects
    val myAvatar by vm.avatar.collectAsState()
    var menu by remember { mutableStateOf(false) }

    // Mon coup en cours. Il part chez l'autre à chaque tuile posée, mais c'est ma version qui s'affiche ici.
    var mine by remember(v.match, v.turnNo) { mutableStateOf(if (v.myTurn) v.draft else null) }
    var slots by remember(v.match, v.handNo) { mutableStateOf(emptyList<Int?>()) }
    var sent by remember(v.match, v.turnNo) { mutableStateOf(false) }
    // Sans réponse de l'autre téléphone, on rend la main plutôt que de rester bloqué.
    LaunchedEffect(sent) { if (sent) { delay(3_000); sent = false } }

    val rows = (if (v.myTurn) mine else v.draft) ?: v.table
    val before = remember(v.table) { v.table.tiles.toSet() }
    val onTable = remember(rows) { rows.tiles.toSet() }
    val line = remember(slots, v.rack, onTable) { Rack.sync(slots, v.rack.filter { it !in onTable }) }
    val scene = remember(rows, line) { Scene(rows, line) }
    val verdict = remember(v.table, v.rack, rows, v.myTurn) { if (v.myTurn) Referee.check(v.table, v.rack, v.iOpened, rows) else Verdict.Nothing }

    // Distribution : les tuiles arrivent une par une. Une partie reprise s'affiche d'un coup.
    val dealing = remember(v.match, v.handNo) { v.eventType == "deal" && v.table.isEmpty() }
    var dealt by remember(v.match, v.handNo) { mutableStateOf(!dealing) }
    LaunchedEffect(v.match, v.handNo) {
        if (!dealt) {
            repeat(RamiRules.RACK) { fx.play(Sfx.CARD); delay(120) }
            delay(700)
            dealt = true
        }
    }
    val playing = v.myTurn && dealt && !sent

    LaunchedEffect(v.myTurn, v.turnNo, dealt) {
        if (v.myTurn && dealt) {
            fx.play(Sfx.MY_TURN)
            fx.buzz()
        }
    }
    LaunchedEffect(v.draft, v.eventType, v.turnNo) { if (dealt && !v.myTurn) fx.play(Sfx.CARD) }

    fun act(type: String, table: Rows? = null) =
        vm.act(JSONObject().put("t", type).put("n", v.turnNo).apply { table?.let { put("table", it.json()) } })

    fun show(next: Rows) {
        mine = Board.fit(next).first.also { act("draft", it) }
        fx.play(Sfx.CARD)
    }

    /** Avant sa première pose, un joueur ne touche pas aux combinaisons déjà là. */
    fun mayUse(set: List<Int>) = v.iOpened || set.none { it in before }

    fun drop(tile: Int, target: Drop) {
        val inHand = tile in v.rack
        when (target) {
            is Drop.OnRack -> {
                slots = Rack.place(if (tile in onTable) Rack.sync(slots, v.rack.filter { it !in onTable || it == tile }) else line, tile, target.slot)
                if (tile in onTable && inHand) show(Board.without(rows, tile))
            }
            is Drop.InSet -> {
                val from = rows.getOrNull(target.row)?.getOrNull(target.set)?.indexOf(tile) ?: -1
                val at = if (from in 0 until target.at) target.at - 1 else target.at
                show(if (target.tiles.size > 1) Board.join(rows, target.tiles, target.row, target.set) else Board.insert(Board.without(rows, tile), tile, target.row, target.set, at))
            }
            is Drop.Apart -> show(Board.add(Board.without(rows, tile), target.tiles, target.row, target.index))
        }
    }

    /** Un simple appui fait le geste évident : poser la combinaison formée, compléter la table, ou reprendre sa tuile. */
    fun tap(tile: Int) {
        if (!playing) return
        if (tile in onTable) {
            if (tile in v.rack) show(Board.without(rows, tile))
            return
        }
        val slot = line.indexOf(tile)
        val floor = slot / scene.columns * scene.columns
        val group = Sets.formed(line.subList(floor, floor + scene.columns)).firstOrNull { slot - floor in it }
        if (group != null) {
            show(Board.addAnywhere(rows, line.subList(floor + group.first, floor + group.last + 1).filterNotNull()))
            return
        }
        val open = if (v.iOpened) rows else null
        open?.let { RamiBot.attach(it, tile) }?.let(::show)
    }

    Image(painterResource(R.drawable.paysage), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    StageLayer {
        Decor()
        Tiles(v, scene, rows, line, before, dealing, dealt, playing, verdict, ::mayUse, ::drop, ::tap)

        Seat(s.opponent, s.opponentAvatar, v, 1 - v.me, v.oppCount, s.clock.takeIf { dealt && !v.myTurn }, frozen = false, null, Modifier.offset(4.dp, 4.dp))
        Seat("Toi", myAvatar, v, v.me, line.count { it != null }, s.clock.takeIf { dealt && v.myTurn }, frozen = sent, { fx.play(Sfx.TICK) }, Modifier.offset(4.dp, 266.dp))
        Box(Modifier.offset(3.dp, 130.dp).size(97.dp, 132.dp).zIndex(36f), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().plate().padding(horizontal = 5.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(prompt(v, verdict, s.opponent, dealt), style = Embossed.copy(fontSize = 14.sp, lineHeight = 17.sp), textAlign = TextAlign.Center)
                lastMove(v, s.opponent)?.takeIf { dealt }?.let {
                    Text(it, style = Embossed.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Discret), textAlign = TextAlign.Center)
                }
            }
        }

        Column(Modifier.offset(743.dp, 6.dp).width(97.dp).zIndex(36f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val w = Modifier.fillMaxWidth()
            GameButton("Menu", w, Tone.BLEU, minHeight = 42.dp, fontSize = 15.sp, padding = 6.dp) { menu = true }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GameButton("789", Modifier.weight(1f).semantics { contentDescription = "Ranger par suites" }, Tone.BLEU, minHeight = 44.dp, fontSize = 14.sp, padding = 2.dp) {
                    slots = Rack.byRuns(line.filterNotNull())
                }
                GameButton("777", Modifier.weight(1f).semantics { contentDescription = "Ranger par groupes" }, Tone.BLEU, minHeight = 44.dp, fontSize = 14.sp, padding = 2.dp) {
                    slots = Rack.byGroups(line.filterNotNull())
                }
            }
        }
        if (playing) Column(Modifier.offset(743.dp, 134.dp).size(97.dp, 246.dp).zIndex(36f), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom)) {
            val w = Modifier.fillMaxWidth()
            val touched = mine != null && mine != v.table
            if (touched) ActionButton("Annuler", Glow.ROSE, w) {
                mine = null
                act("draft", v.table)
            }
            if (verdict == Verdict.Nothing || !touched) ActionButton(if (v.pool > 0) "Piocher" else "Passer", Glow.AZUR, w, if (v.pool > 0) "reste ${v.pool}" else null) {
                sent = true
                mine = null
                act("draw")
            } else ActionButton("Valider", Glow.EMERAUDE, w, enabled = verdict == Verdict.Fine) {
                sent = true
                act("commit", rows)
            }
        }

        if (!s.connected) Text(
            "Connexion perdue avec ${s.opponent}. La partie reprendra toute seule dès son retour.",
            Modifier.align(Alignment.TopCenter).offset(y = 20.dp).width(420.dp).zIndex(45f).clip(RoundedCornerShape(14.dp)).background(Palette.Panneau)
                .border(1.5.dp, Palette.Alerte, RoundedCornerShape(14.dp)).padding(12.dp),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
        v.result?.let { r -> key(v.match, v.handNo) { RoundEnd(v, r, s, fx, onReady = { vm.act("ready") }, onLeave) } }
        if (menu) TableMenu(vm, RamicubeDef, onClose = { menu = false }, onLeave = { menu = false; onLeave() })
    }
}

// ---------------------------------------------------------------- Décor

private val Wood = listOf(Color(0xFFE9B06B), Color(0xFFC98743), Color(0xFF9A5E28))

/** La table de feutrine bleue cerclée de cuir, et le chevalet en bois à deux étages. */
@Composable
private fun Decor() = Canvas(Modifier.fillMaxSize()) {
    val u = density
    fun at(x: Float, y: Float) = Offset(x * u, y * u)
    fun box(w: Float, h: Float) = Size(w * u, h * u)
    fun round(r: Float) = CornerRadius(r * u)

    for (i in 1..5) drawRoundRect(Color.Black.copy(alpha = .07f), at(102f - i, 0f + i * 2), box(640f + 2 * i, 272f + i), round(24f))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF8E3450), Color(0xFF5B1830), Color(0xFF3B0D1E)), 0f, 272f * u), at(102f, 0f), box(640f, 272f), round(22f))
    drawRoundRect(Color(0xFFE9C27C), at(107f, 4.5f), box(630f, 263f), round(18f), style = Stroke(1.6f * u))
    val felt = at(109f, 6.5f) to box(626f, 259f)
    drawRoundRect(
        Brush.radialGradient(listOf(Color(0xFF2F83EA), Color(0xFF165FC6), Color(0xFF0C469D)), at(424f, 110f), 420f * u), felt.first, felt.second, round(16f),
    )
    // Ombre du rebord sur le tapis.
    for (i in 0..5) drawRoundRect(Color(0xFF04204E).copy(alpha = .10f), at(109f + i, 6.5f + i), box(626f - 2 * i, 259f - 2 * i), round(16f - i), style = Stroke(1.5f * u))

    for (i in 1..4) drawRoundRect(Color.Black.copy(alpha = .08f), at(104f - i, 273f + i), box(640f + 2 * i, 116f), round(12f))
    drawRoundRect(Brush.verticalGradient(listOf(Wood[2], Color(0xFF7A4519)), 273f * u, 390f * u), at(104f, 273f), box(640f, 117f), round(12f))
    for (floor in 0 until Rack.FLOORS) {
        val y = RACK_Y - 2f + floor * RACK_FLOOR
        // Fond incliné, puis le rebord qui retient les tuiles.
        drawRoundRect(Brush.verticalGradient(listOf(Wood[1], Wood[0]), y * u, (y + 46f) * u), at(108f, y), box(632f, RACK_FLOOR - 2f), round(7f))
        for (i in 0..3) drawLine(Color(0xFF7A4519).copy(alpha = .13f), at(112f, y + 9f + i * 11f), at(736f, y + 7f + i * 11.6f), 1.2f * u)
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFFD79B), Wood[1]), (y + 48f) * u, (y + 55f) * u), at(106f, y + 48f), box(636f, 7f), round(3f))
    }
}

// ---------------------------------------------------------------- Tuiles et gestes

@Composable
private fun BoxScope.Tiles(
    v: RamiView, scene: Scene, rows: Rows, line: List<Int?>, before: Set<Int>, dealing: Boolean, dealt: Boolean, playing: Boolean, verdict: Verdict,
    mayUse: (List<Int>) -> Boolean, onDrop: (Int, Drop) -> Unit, onTap: (Int) -> Unit,
) {
    var held by remember(v.match, v.turnNo) { mutableStateOf<HeldTile?>(null) }
    var target by remember(v.match, v.turnNo) { mutableStateOf<Drop?>(null) }
    val poses = remember(v.match, v.handNo) { mutableMapOf<Int, TilePose>() }
    // Au premier affichage d'une manche en cours, tout est déjà en place.
    var settled by remember(v.match, v.handNo) { mutableStateOf(false) }
    val measurer = rememberTextMeasurer(cacheSize = 40)
    LaunchedEffect(v.match, v.handNo) { settled = true }

    // Combinaisons à revoir, pour les entourer pendant qu'on réarrange.
    val wrong = remember(rows, verdict) {
        if (verdict is Verdict.Wrong || (!v.myTurn && v.draft != null)) rows.flatten().filter { it.isNotEmpty() && !Sets.valid(it) }.flatten().toSet() else emptySet()
    }
    val formed = remember(line, scene) {
        (0 until Rack.FLOORS).flatMap { f -> Sets.formed(line.subList(f * scene.columns, (f + 1) * scene.columns)).map { it.first + f * scene.columns..it.last + f * scene.columns } }
    }
    RackGlow(scene, line, formed, held)

    // Là où la tuile va tomber.
    target?.let { t ->
        val (at, size) = scene.frame(t)
        Canvas(Modifier.fillMaxSize().zIndex(12f)) {
            val r = CornerRadius(7f * density)
            drawRoundRect(Color(0x5529C6FF), at * density, size * density, r)
            drawRoundRect(Color(0xFF7FE3FF), at * density, size * density, r, style = Stroke(2f * density))
        }
    }

    val rackOrder = line.filterNotNull()
    for (tile in rows.tiles + rackOrder) key(v.match, v.handNo, tile) {
        val spot = scene.spots.getValue(tile)
        val fromRack = tile in v.rack
        val pose = poses.getOrPut(tile) {
            TilePose(
                if (dealing && !dealt && fromRack) Spot(POOL, 39f)
                else if (!settled) spot
                else if (fromRack) Spot(POOL, 39f)
                else Spot(SEAT, 26f)
            )
        }
        val wait = if (dealing && !dealt && fromRack) 120L * rackOrder.indexOf(tile) else 0L
        val border = when {
            held?.tile == tile || (held != null && target?.tiles?.contains(tile) == true) -> Palette.Or
            tile in wrong -> Color(0xFFFF4B4B)
            tile !in rackOrder && tile !in before -> Palette.Or
            tile == v.drawn && tile in rackOrder -> Color(0xFF1FA8FF)
            else -> null
        }
        PlacedTile(
            tile, spot, pose, held?.takeIf { tile in it.group }, follows = held?.tile == tile || target?.tiles?.contains(tile) == true, wait, border, measurer,
        )
    }
    LaunchedEffect(rows, line) { poses.keys.retainAll(scene.spots.keys) }

    TileGestures(
        scene, line, playing, v, mayUse,
        groupOf = { tile -> line.indexOf(tile).let { i -> formed.firstOrNull { i in it } }?.map { line[it]!! } ?: listOf(tile) },
        onHold = { h, t -> held = h; target = t },
        onDrop = { h, drop ->
            // Chaque tuile repart de l'endroit où on l'a lâchée.
            for (t in (target?.tiles.orEmpty() + h.tile).distinct()) poses[t] = TilePose(Spot(h.placeOf(t), h.w * HeldTile.HELD))
            held = null
            target = null
            drop?.let { onDrop(h.tile, it) }
        },
        onTap = onTap,
    )
}

@Composable
private fun PlacedTile(tile: Int, spot: Spot, pose: TilePose, held: HeldTile?, follows: Boolean, wait: Long, border: Color?, measurer: TextMeasurer) {
    LaunchedEffect(spot, pose) {
        if (wait > 0) delay(wait)
        launch { pose.w.animateTo(spot.w, spring(1f, Spring.StiffnessMediumLow)) }
        pose.at.animateTo(spot.at, spring(.86f, Spring.StiffnessMediumLow))
    }
    val moving = pose.at.isRunning
    // La tuile tenue colle au doigt ; les autres de sa combinaison la rejoignent, ou retournent à leur place, en glissant.
    val pull by animateFloatAsState(if (held != null && follows) 1f else 0f, tween(130), label = "suivre")
    TileFace(
        tile,
        Modifier.zIndex(if (held != null && follows) 32f else if (moving) 15f else 13f).size(spot.w.dp, (spot.w * TILE_RATIO).dp).graphicsLayer {
            val near = if (held == null) 0f else if (held.tile == tile) 1f else pull
            val p = if (held == null) pose.at.value else pose.at.value + (held.placeOf(tile) - pose.at.value) * near
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = p.x * density
            translationY = p.y * density
            val zoom = (pose.w.value / spot.w).let { it + (HeldTile.HELD - it) * near }
            scaleX = zoom
            scaleY = zoom
        },
        border, measurer,
    )
}

/** Contour lumineux des combinaisons formées sur le chevalet : un appui les pose d'un coup. */
@Composable
private fun RackGlow(scene: Scene, line: List<Int?>, formed: List<IntRange>, held: HeldTile?) {
    if (formed.isEmpty()) return
    val breath by rememberInfiniteTransition(label = "chevalet").animateFloat(.45f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "halo")
    Canvas(Modifier.fillMaxSize().zIndex(14f)) {
        val u = density
        formed.forEachIndexed { i, range ->
            if (held != null && range.any { line[it] == held.tile }) return@forEachIndexed
            val color = Palette.Combinaisons[i % Palette.Combinaisons.size]
            val first = scene.slotSpot(range.first)
            val last = scene.slotSpot(range.last)
            val at = Offset(first.at.x - 1f, first.at.y - 1f) * u
            val size = Size(last.at.x + last.w - first.at.x + 2f, first.w * TILE_RATIO + 2f) * u
            val r = CornerRadius(7f * u)
            drawRoundRect(color.copy(alpha = .22f * breath), at, size, r, style = Stroke(11f * u))
            drawRoundRect(color.copy(alpha = .35f * breath), at, size, r, style = Stroke(6.5f * u))
            drawRoundRect(color, at, size, r, style = Stroke(3f * u))
            drawRoundRect(Color.White.copy(alpha = .8f), at, size, r, style = Stroke(1f * u))
        }
    }
}

/** Tous les gestes du jeu, sur une seule couche. On peut ranger son chevalet même quand ce n'est pas son tour. */
@Composable
private fun TileGestures(
    sceneNow: Scene, lineNow: List<Int?>, playingNow: Boolean, viewNow: RamiView, mayUseNow: (List<Int>) -> Boolean,
    groupOf: (Int) -> List<Int>, onHold: (HeldTile, Drop?) -> Unit, onDrop: (HeldTile, Drop?) -> Unit, onTap: (Int) -> Unit,
) {
    // Le geste vit plus longtemps qu'une recomposition : on lit toujours la version à jour.
    val scene by rememberUpdatedState(sceneNow)
    val line by rememberUpdatedState(lineNow)
    val playing by rememberUpdatedState(playingNow)
    val v by rememberUpdatedState(viewNow)
    val mayUse by rememberUpdatedState(mayUseNow)
    val group by rememberUpdatedState(groupOf)
    val hold by rememberUpdatedState(onHold)
    val drop by rememberUpdatedState(onDrop)
    val tap by rememberUpdatedState(onTap)

    Box(Modifier.fillMaxSize().zIndex(35f).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            // Lue à chaque geste : l'écran a pu tourner depuis le démarrage.
            val unit = density
            val p = down.position / unit
            val tile = scene.tileAt(p) ?: return@awaitEachGesture
            val inRack = tile in line
            val mine = tile in v.rack
            if (!inRack && (!playing || !(mine || v.iOpened))) return@awaitEachGesture
            val home = scene.spots[tile] ?: return@awaitEachGesture
            val grip = Offset((p.x - home.at.x).coerceIn(2f, home.w - 2f), (p.y - home.at.y).coerceIn(2f, home.w * TILE_RATIO - 2f))
            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            if (start == null) {
                if (currentEvent.changes.all { !it.pressed }) tap(tile)
                return@awaitEachGesture
            }
            val h = HeldTile(tile, if (inRack) group(tile) else listOf(tile), home.w, start.position / unit - grip)
            fun target(): Drop? {
                val center = h.at + Offset(home.w / 2, home.w * TILE_RATIO / 2)
                val d = scene.dropAt(center, tile, h.group, mine) { mayUse(it) }
                // Hors de son tour, on ne fait que ranger.
                return d.takeIf { playing || d is Drop.OnRack }
            }
            hold(h, target())
            val finished = drag(down.id) { change ->
                change.consume()
                h.at = change.position / unit - grip
                hold(h, target())
            }
            // Le tour a pu finir pendant le geste : la tuile n'est peut-être plus là.
            val valid = finished && h.group.all { scene.spots.containsKey(it) }
            drop(h, if (valid) target() else null)
        }
    })
}

// ---------------------------------------------------------------- Joueurs

/** Fond bleu nuit derrière un texte posé sur le paysage. */
private fun Modifier.plate() = clip(RoundedCornerShape(12.dp)).background(Palette.Panneau).border(1.dp, Palette.Bord, RoundedCornerShape(12.dp))

/** Un joueur : son avatar, cerclé du temps qui reste quand c'est à lui, ses tuiles et ses points. */
@Composable
private fun Seat(name: String, avatar: String, v: RamiView, player: Int, count: Int, clock: Clock?, frozen: Boolean, onTick: (() -> Unit)?, modifier: Modifier) {
    val active = v.phase == RamiPhase.PLAY && v.turn == player
    // Les points de la manche ne montent qu'une fois comptés (voir RoundEnd).
    var counted by remember(v.match, v.handNo) { mutableStateOf(false) }
    LaunchedEffect(v.result) { if (v.result != null) { delay(countingMs(v.result) + 900); counted = true } }
    val score by animateIntAsState(if (counted) v.scores[player] else v.scoreBefore(player), tween(800), label = "score")

    Column(modifier.width(97.dp).zIndex(36f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
            AvatarImage(avatar, 48.dp, active = active)
            if (clock != null) TimeRing(clock, v.turnNo, frozen, onTick)
        }
        Column(Modifier.fillMaxWidth().plate().padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(name, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = Embossed)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    TileBack(Modifier.size(20.dp, 25.dp).semantics { contentDescription = "$name : $count tuiles" })
                    Text("$count", color = Palette.Encre, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column {
                    PointsText("$score", 17f)
                    Text(
                        if (v.target <= RamiRules.MAX_ROUNDS) "manche ${v.handNo}/${maxOf(v.target, v.handNo)}" else "sur ${v.target}",
                        fontSize = 10.sp, lineHeight = 12.sp, color = Palette.OrClair, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeRing(clock: Clock, turn: Any, frozen: Boolean, onTick: (() -> Unit)?) {
    var left by remember(clock, turn) { mutableLongStateOf(clock.remaining()) }
    LaunchedEffect(clock, turn, frozen) {
        var last = Int.MAX_VALUE
        while (clock.running && !frozen && left > 0) {
            delay(80)
            left = clock.remaining()
            val second = ceil(left / 1000f).toInt()
            if (second in 1..5 && second < last) {
                last = second
                onTick?.invoke()
            }
        }
    }
    val part = (left / clock.totalMs.toFloat()).coerceIn(0f, 1f)
    val seconds = ceil(part * clock.totalMs / 1000).toInt()
    val color = if (part > .5f) Palette.Vert else if (part > .22f) Palette.Or else Color(0xFFFF5A4D)
    Box(Modifier.fillMaxSize().semantics { contentDescription = "Temps restant : $seconds secondes" }) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 5f * density
            val inset = Offset(w / 2, w / 2)
            val box = Size(size.width - w, size.height - w)
            drawArc(Color(0x80041426), 0f, 360f, false, inset, box, style = Stroke(w))
            drawArc(color, -90f, 360f * part, false, inset, box, style = Stroke(w, cap = StrokeCap.Round))
        }
        Text(
            "$seconds",
            Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(9.dp)).background(Color(0xE60C2A47)).padding(horizontal = 5.dp, vertical = 1.dp),
            fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.ExtraBold, color = if (part > .22f) Color.White else color,
        )
    }
}

private fun prompt(v: RamiView, verdict: Verdict, opponent: String, dealt: Boolean) = when {
    !dealt -> "Distribution…"
    v.phase != RamiPhase.PLAY -> "Fin de la manche"
    !v.myTurn -> "Au tour de $opponent"
    verdict is Verdict.Wrong -> verdict.why
    verdict == Verdict.Fine -> "Tu peux valider"
    !v.iOpened -> "Pose ${RamiRules.OPENING} points, ou pioche"
    v.pool == 0 -> "Pose une tuile, ou passe"
    else -> "Pose une tuile, ou pioche"
}

private fun lastMove(v: RamiView, opponent: String): String? {
    val mine = v.eventWho == v.me
    val tiles = if (v.eventCount > 1) "${v.eventCount} tuiles" else "1 tuile"
    val text = when (v.eventType) {
        "deal" -> if (mine) "Tu commences" else "$opponent commence"
        "draw" -> if (mine) "Tu as pioché" else "$opponent a pioché"
        "play" -> (if (mine) "Tu as posé " else "$opponent a posé ") + tiles
        "pass" -> if (mine) "Tu as passé" else "$opponent a passé"
        else -> null
    }
    return if (v.eventAuto && text != null) "Temps écoulé. $text" else text
}

// ---------------------------------------------------------------- Fin de manche

/** Durée du comptage : une tuile après l'autre. */
private fun countingMs(r: RamiResult) = 900L + r.racks.maxOf { it.size } * 170L

/** Les tuiles restées sur les chevalets se comptent une à une, puis les points vont au gagnant. */
@Composable
private fun RoundEnd(v: RamiView, r: RamiResult, s: SessionState.Playing, fx: Effects, onReady: () -> Unit, onLeave: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(0) }
    var total by remember { mutableStateOf(false) }
    var fast by remember { mutableStateOf(false) }
    val won = r.winner == v.me
    val over = v.phase == RamiPhase.MATCH_OVER
    LaunchedEffect(Unit) {
        fx.play(Sfx.KNOCK)
        delay(900)
        visible = true
        val most = r.racks.maxOf { it.size }
        while (shown < most) {
            delay(if (fast) 30 else 170)
            shown++
            fx.play(Sfx.TICK)
        }
        delay(500)
        total = true
        fx.play(if (won) Sfx.WIN else Sfx.LOSE)
    }
    if (!visible) return

    val pop = remember { Animatable(.3f) }
    LaunchedEffect(total) { if (total) pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    val measurer = rememberTextMeasurer(cacheSize = 40)
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxSize().zIndex(40f).background(Color(0x66061524)).pointerInput(Unit) { detectTapGestures { fast = true } })
    Column(
        Modifier.offset(126.dp, 14.dp).size(596.dp, 362.dp).zIndex(41f).clip(shape).background(Palette.Panneau).border(1.5.dp, Palette.Bord, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title(v, r, s.opponent, total), style = Embossed.copy(fontSize = 25.sp, lineHeight = 30.sp), textAlign = TextAlign.Center)
        for (player in listOf(1 - v.me, v.me)) {
            val left = r.racks[player].sortedBy { it.penalty }
            if (left.isEmpty()) continue
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (player == v.me) "Il te restait" else "Il restait à ${s.opponent}", fontSize = 13.sp, lineHeight = 16.sp, color = Palette.OrClair)
                    // Assez petites pour tenir sur trois rangées, même avec un chevalet plein.
                    val perLine = maxOf(15, (left.size + 2) / 3)
                    val w = minOf(28f, 460f / perLine)
                    left.chunked(perLine).forEachIndexed { l, tiles ->
                        Row(Modifier.height((w * TILE_RATIO).dp)) {
                            tiles.forEachIndexed { i, t -> if (l * perLine + i < shown) TileFace(t, Modifier.size(w.dp, (w * TILE_RATIO).dp), null, measurer) }
                        }
                    }
                }
                PointsText("${left.take(shown).sumOf { it.penalty }}", 38f)
            }
        }
        Spacer(Modifier.weight(1f))
        if (total) {
            if (r.winner >= 0) PointsText("+${r.points}", 46f, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, color = Color(0xFFFFE08A))
            Text(outlook(v, s.opponent), style = Embossed.copy(fontSize = 15.sp, lineHeight = 19.sp), textAlign = TextAlign.Center)
            val waiting = v.me in v.ready
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GameButton("Quitter", Modifier.weight(1f), Tone.BLEU, minHeight = 50.dp, padding = 6.dp, onClick = onLeave)
                GameButton(
                    if (waiting) "En attente…" else if (over) "Revanche" else "Manche suivante", Modifier.weight(1.6f),
                    enabled = !waiting, minHeight = 50.dp, padding = 6.dp, onClick = onReady,
                )
            }
        }
    }
}

private fun title(v: RamiView, r: RamiResult, opponent: String, total: Boolean): String {
    val won = r.winner == v.me
    return when {
        total && v.phase == RamiPhase.MATCH_OVER -> if (v.scores[v.me] > v.scores[1 - v.me]) "Tu gagnes la partie !" else "$opponent gagne la partie"
        r.out -> if (won) "Ramicube ! Tu as tout posé" else "Ramicube ! $opponent a tout posé"
        r.winner < 0 -> "Plus aucun coup possible : égalité"
        else -> "Plus aucun coup possible : " + if (won) "ton chevalet est le plus léger" else "le chevalet de $opponent est le plus léger"
    }
}

private fun outlook(v: RamiView, opponent: String): String {
    val score = "Toi ${v.scores[v.me]}, $opponent ${v.scores[1 - v.me]}"
    return when {
        v.phase == RamiPhase.MATCH_OVER -> score
        v.target > RamiRules.MAX_ROUNDS -> "$score. Le premier à ${v.target} gagne."
        v.handNo >= v.target -> "$score. Égalité : on joue une manche de plus."
        else -> "$score. Manche ${v.handNo} sur ${v.target}."
    }
}
