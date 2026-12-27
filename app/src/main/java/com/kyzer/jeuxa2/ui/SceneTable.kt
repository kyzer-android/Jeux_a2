package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import com.kyzer.jeuxa2.core.Common
import com.kyzer.jeuxa2.core.Sfx
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.scene.Act
import com.kyzer.jeuxa2.scene.Cue
import com.kyzer.jeuxa2.scene.End
import com.kyzer.jeuxa2.scene.EndLine
import com.kyzer.jeuxa2.scene.Layout
import com.kyzer.jeuxa2.scene.Mark
import com.kyzer.jeuxa2.scene.Next
import com.kyzer.jeuxa2.scene.Pick
import com.kyzer.jeuxa2.scene.Pt
import com.kyzer.jeuxa2.scene.Seat
import com.kyzer.jeuxa2.scene.Shade
import com.kyzer.jeuxa2.scene.Sprite
import com.kyzer.jeuxa2.scene.Table
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Position animée d'un objet : centre, largeur, inclinaison, opacité. */
private class SpritePose(at: Offset, w: Float, tilt: Float, alpha: Float) {
    val at = Animatable(at, Offset.VectorConverter)
    val w = Animatable(w)
    val tilt = Animatable(tilt)
    val alpha = Animatable(alpha)
}

/** L'objet tenu par le doigt. [at] : son centre. */
private class HeldSprite(val key: String, start: Offset) {
    var at by mutableStateOf(start)
}

private const val HELD_ZOOM = 1.1f

/** L'écran de tous les jeux décrits par une [Layout] : il dessine la table, l'anime, et transmet les gestes. */
@Composable
fun SceneTable(layout: Layout, s: SessionState.Playing, vm: AppViewModel, onLeave: () -> Unit) {
    val fx = vm.effects
    val myAvatar by vm.avatar.collectAsState()
    val c = remember(s.view) { Common(s.view) }
    var menu by remember { mutableStateOf(false) }
    var sort by remember(c.match) { mutableIntStateOf(0) }
    var ids by remember(c.match, c.turnNo) { mutableStateOf(emptyList<String>()) }
    val pick = Pick(ids, sort)
    val table = remember(s.view, ids, sort) { layout.table(s.view, pick, s.opponent) }

    // Distribution : rien n'est touchable avant la fin. Une partie reprise s'affiche d'un coup.
    var dealt by remember(c.match, c.handNo) { mutableStateOf(table.intro == 0) }
    LaunchedEffect(c.match, c.handNo) {
        if (!dealt) {
            repeat(table.intro / 160) { fx.play(Sfx.CARD); delay(130) }
            delay(table.intro % 160 + 250L)
            dealt = true
        }
    }
    // Un coup envoyé bloque les gestes jusqu'à la réponse, ou deux secondes si l'autre téléphone ne répond pas.
    var sent by remember(s.view) { mutableStateOf(false) }
    LaunchedEffect(sent, s.view) { if (sent) { delay(2_000); sent = false } }

    // Les décalages d'animation ne servent qu'à l'arrivée d'un coup, pas quand on choisit une carte.
    val lag = remember(c.moveNo) { table.sprites.maxOfOrNull { it.delay } ?: 0 }
    var calm by remember(c.moveNo) { mutableStateOf(false) }
    var banner by remember(c.moveNo) { mutableStateOf<String?>(null) }
    LaunchedEffect(c.moveNo) {
        val text = table.banner
        val cue = table.cue
        if (table.intro == 0 && cue == Cue.CARD) fx.play(Sfx.CARD)
        delay(lag + 60L)
        calm = true
        if (cue == Cue.KNOCK) fx.play(Sfx.KNOCK) else if (cue == Cue.TICK) fx.play(Sfx.TICK)
        if (text != null) {
            banner = text
            delay(1_500)
            banner = null
        }
    }
    LaunchedEffect(table.me.active, c.turnNo, dealt) {
        if (table.me.active && dealt) {
            fx.play(Sfx.MY_TURN)
            fx.buzz()
        }
    }

    // Branche d'essai seulement : dit au robot ce qui est à l'écran.
    LaunchedEffect(table, dealt, sent) {
        val j = org.json.JSONObject().put("game", s.gameId).put("move", c.moveNo).put("turn", c.turnNo).put("hand", c.handNo).put("stage", c.stage.name).put("mine", table.me.active).put("dealt", dealt).put("sent", sent)
            .put("ids", org.json.JSONArray(ids)).put("prompt", table.prompt).put("scores", org.json.JSONArray(c.scores)).put("end", table.end != null)
            .put("acts", org.json.JSONArray(table.acts.map { (if (it.on) "" else "-") + it.id }))
            .put("tap", org.json.JSONObject().apply {
                table.zones.filter { it.tap }.forEach { put(it.id, "${(it.x + it.w / 2).toInt()},${(it.y + it.h / 2).toInt()}") }
                table.zones.filter { !it.tap }.forEach { put("!" + it.id, "${(it.x + it.w / 2).toInt()},${(it.y + it.h / 2).toInt()}") }
                table.sprites.filter { it.tap || it.drag }.forEach { put(it.key, "${it.x.toInt()},${it.y.toInt()}") }
            })
        layout.def.bot?.play(s.view)?.let { a -> if (a.optJSONArray("g") != null) a.remove("g"); j.put("bot", a) }
        android.util.Log.i("TABLE", j.toString())
    }

    fun apply(n: Next) {
        ids = n.pick.ids
        sort = n.pick.sort
        n.send?.let {
            sent = true
            vm.act(it)
        }
    }

    Image(painterResource(R.drawable.paysage), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    StageLayer {
        // L'image du plateau déborde de la scène, pour couvrir les écrans plus hauts ou plus larges.
        Image(painterResource(table.backdrop.res), null, Modifier.align(Alignment.Center).requiredSize(1000.dp, 620.dp), contentScale = ContentScale.FillBounds)
        SceneObjects(
            c, table, calm, ready = dealt && !sent && table.me.active && c.playing,
            onTap = { apply(layout.tap(s.view, pick, it)) },
            onDrop = { id, zone -> apply(layout.drop(s.view, pick, id, zone)) },
        )

        SeatPlate(s.opponent, s.opponentAvatar, table.opp, s.clock.takeIf { dealt && table.opp.active }, c.turnNo, false, null, Modifier.offset(4.dp, 4.dp))
        SeatPlate("Toi", myAvatar, table.me, s.clock.takeIf { dealt && table.me.active }, c.turnNo, sent, { fx.play(Sfx.TICK) }, Modifier.offset(4.dp, 266.dp))
        Prompt(if (dealt) table.prompt else "Distribution…", table.note.takeIf { dealt })

        Column(Modifier.offset(743.dp, 6.dp).width(97.dp).zIndex(47f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GameButton("Menu", Modifier.fillMaxWidth(), Tone.BLEU, minHeight = 42.dp, fontSize = 15.sp, padding = 6.dp) { menu = true }
            if (dealt) table.tools.forEach { a ->
                GameButton(a.label, Modifier.fillMaxWidth(), Tone.BLEU, a.detail, a.on, minHeight = 44.dp, fontSize = 12.5.sp, padding = 6.dp) { if (!sent) apply(layout.press(s.view, pick, a.id)) }
            }
        }
        if (dealt && !sent) Column(Modifier.offset(743.dp, 104.dp).size(97.dp, 276.dp).zIndex(47f), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.Bottom)) {
            table.acts.forEach { a -> key(a.id) { BigButton(a) { apply(layout.press(s.view, pick, a.id)) } } }
        }

        banner?.let { text -> key(c.moveNo) { Banner(text) } }
        if (!s.connected) Text(
            "Connexion perdue avec ${s.opponent}. La partie reprendra toute seule dès son retour.",
            Modifier.align(Alignment.TopCenter).offset(y = 20.dp).width(420.dp).zIndex(49.5f).clip(RoundedCornerShape(14.dp)).background(Palette.Panneau)
                .border(1.5.dp, Palette.Alerte, RoundedCornerShape(14.dp)).padding(12.dp),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
        table.end?.let { end ->
            key(c.match, c.handNo) {
                EndPanel(end, onSound = { fx.play(if (end.winner > 0) Sfx.WIN else if (end.winner < 0) Sfx.LOSE else Sfx.KNOCK) }, onReady = { vm.act("ready") }, onLeave = onLeave)
            }
        }
        if (menu) TableMenu(vm, layout.def, onClose = { menu = false }, onLeave = { menu = false; onLeave() })
    }
}

// ---------------------------------------------------------------- Objets et gestes

@Composable
private fun BoxScope.SceneObjects(c: Common, table: Table, calm: Boolean, ready: Boolean, onTap: (String) -> Unit, onDrop: (String, String?) -> Unit) {
    val measurer = rememberTextMeasurer(cacheSize = 80)
    var held by remember(c.match, c.turnNo) { mutableStateOf<HeldSprite?>(null) }
    val poses = remember(c.match, c.handNo) { mutableMapOf<String, SpritePose>() }
    // Au premier affichage d'une manche déjà commencée, tout est en place ; ensuite, ce qui apparaît arrive de quelque part.
    var settled by remember(c.match, c.handNo) { mutableStateOf(table.intro > 0) }
    LaunchedEffect(c.match, c.handNo) { settled = true }

    Marks(table.marks.filter { !it.over }, measurer, 5f)
    for (sprite in table.sprites) key(c.match, c.handNo, sprite.key) {
        val pose = poses.getOrPut(sprite.key) {
            val from = sprite.from?.takeIf { settled }
            if (from == null) SpritePose(Offset(sprite.x, sprite.y), sprite.w, sprite.tilt, sprite.alpha) else SpritePose(Offset(from.x, from.y), from.w, 0f, 1f)
        }
        SpriteView(sprite, pose, held?.takeIf { it.key == sprite.key }, if (calm) 0 else sprite.delay, measurer)
    }
    LaunchedEffect(table) { poses.keys.retainAll(table.sprites.map { it.key }.toSet()) }
    Marks(table.marks.filter { it.over }, measurer, 44f)

    // Le geste vit plus longtemps qu'une recomposition : on lit toujours la version à jour.
    val now by rememberUpdatedState(table)
    val able by rememberUpdatedState(ready)
    val tap by rememberUpdatedState(onTap)
    val drop by rememberUpdatedState(onDrop)
    val hold by rememberUpdatedState { h: HeldSprite? -> held = h }
    val release by rememberUpdatedState { h: HeldSprite, w: Float ->
        // L'objet repart de l'endroit où on l'a lâché.
        if (table.sprites.any { it.key == h.key }) poses[h.key] = SpritePose(h.at, w, 0f, 1f)
        held = null
    }
    Box(Modifier.fillMaxSize().zIndex(46f).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!able) return@awaitEachGesture
            // Lue à chaque geste : l'écran a pu tourner depuis le démarrage.
            val unit = density
            val p = down.position / unit
            val id = now.hit(Pt(p.x, p.y))
            val grabbed = now.hit(Pt(p.x, p.y), dragOnly = true)?.let { k -> now.sprites.firstOrNull { it.key == k } }
            if (id == null && grabbed == null) return@awaitEachGesture
            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            fun lifted() = currentEvent.changes.firstOrNull { it.id == down.id }?.position
            if (start == null) {
                val up = lifted()
                if (currentEvent.changes.any { it.pressed } || !able || up == null) return@awaitEachGesture
                // Un geste très vif arrive en deux temps, posé puis levé plus loin : c'est un glissement, pas un appui.
                if (grabbed != null && (up - down.position).getDistance() > viewConfiguration.touchSlop * 2) {
                    val at = up / unit - (p - Offset(grabbed.x, grabbed.y))
                    release(HeldSprite(grabbed.key, at), grabbed.w * HELD_ZOOM)
                    drop(grabbed.key, now.drop(Pt(at.x, at.y)))
                } else id?.let(tap)
                return@awaitEachGesture
            }
            if (grabbed == null) {
                // Le doigt a un peu glissé sur quelque chose qui ne se déplace pas : c'était un appui.
                var end = start.position
                val finished = drag(down.id) { change -> change.consume(); end = change.position }
                if (finished && able && id != null && now.hit(Pt(end.x / unit, end.y / unit)) == id) tap(id)
                return@awaitEachGesture
            }
            // Le point de l'objet tenu par le doigt ne bouge pas pendant le glissement.
            val grip = p - Offset(grabbed.x, grabbed.y)
            val h = HeldSprite(grabbed.key, start.position / unit - grip)
            hold(h)
            val finished = drag(down.id) { change ->
                change.consume()
                h.at = change.position / unit - grip
            }
            // C'est l'endroit où le doigt se lève qui compte, même si le dernier mouvement n'a pas été signalé.
            if (finished) lifted()?.let { h.at = it / unit - grip }
            release(h, grabbed.w * HELD_ZOOM)
            if (finished && able) drop(h.key, now.drop(Pt(h.at.x, h.at.y)))
        }
    })
}

@Composable
private fun SpriteView(s: Sprite, pose: SpritePose, held: HeldSprite?, wait: Int, measurer: TextMeasurer) {
    LaunchedEffect(s.x, s.y, s.w, s.tilt, s.alpha, pose) {
        if (wait > 0) delay(wait.toLong())
        launch { pose.w.animateTo(s.w, spring(1f, Spring.StiffnessMediumLow)) }
        launch { pose.tilt.animateTo(s.tilt, spring(1f, Spring.StiffnessMediumLow)) }
        launch { pose.alpha.animateTo(s.alpha, tween(if (s.alpha < 1f) 480 else 120)) }
        pose.at.animateTo(Offset(s.x, s.y), spring(.86f, Spring.StiffnessMediumLow))
    }
    // Une autre face : l'objet se retourne.
    var shown by remember(pose) { mutableStateOf(s.look) }
    val turn = remember(pose) { Animatable(1f) }
    LaunchedEffect(s.look, pose) {
        if (shown != s.look) {
            if (wait > 0) delay(wait.toLong())
            turn.animateTo(0f, tween(110))
            shown = s.look
        }
        if (turn.value < 1f) turn.animateTo(1f, tween(130))
    }
    val moving = pose.at.isRunning
    val edge = if (s.edge == 0L) null else Color(s.edge)
    Box(
        Modifier.zIndex(if (held != null) 45f else if (moving) 24f + s.z * .05f else 6f + s.z * .05f).size(s.w.dp, s.h.dp).graphicsLayer {
            val at = held?.at ?: pose.at.value
            val zoom = if (held != null) HELD_ZOOM else pose.w.value / s.w
            translationX = (at.x - s.w / 2) * density
            translationY = (at.y - s.h / 2) * density
            scaleX = zoom * turn.value
            scaleY = zoom
            rotationZ = if (held != null) 0f else pose.tilt.value
            alpha = pose.alpha.value * if (s.dim) .55f else 1f
        },
    ) {
        if (edge != null) Canvas(Modifier.fillMaxSize()) { halo(Offset.Zero, size, size.width * .13f, edge, density) }
        LookView(shown, Modifier.fillMaxSize(), edge, measurer)
    }
}

/** Contour lumineux, du plus large et pâle au plus fin. */
private fun DrawScope.halo(at: Offset, box: Size, radius: Float, color: Color, u: Float) {
    val r = CornerRadius(radius)
    drawRoundRect(color.copy(alpha = .22f), at, box, r, style = Stroke(11f * u))
    drawRoundRect(color.copy(alpha = .35f), at, box, r, style = Stroke(6.5f * u))
    drawRoundRect(color, at, box, r, style = Stroke(2.6f * u))
}

// ---------------------------------------------------------------- Repères dessinés

@Composable
private fun Marks(marks: List<Mark>, measurer: TextMeasurer, z: Float) {
    if (marks.isEmpty()) return
    Canvas(Modifier.fillMaxSize().zIndex(z)) { marks.forEach { mark(it, measurer) } }
}

private fun DrawScope.mark(m: Mark, t: TextMeasurer) {
    val u = density
    when (m) {
        is Mark.Text -> label(t, m.text, Offset(m.x, m.y) * u, m.size * u, Color(m.color), left = m.left)
        is Mark.Chip -> chip(m, t)
        is Mark.Ring -> {
            val at = Offset(m.x - m.rx, m.y - m.ry) * u
            val box = Size(2 * m.rx * u, 2 * m.ry * u)
            val color = Color(m.color)
            val w = if (m.thin) 1.7f else 2.8f
            if (m.fill) drawOval(color.copy(alpha = .35f), at, box)
            drawOval(color.copy(alpha = .2f), at, box, style = Stroke(w * 3.2f * u))
            drawOval(color.copy(alpha = .35f), at, box, style = Stroke(w * 2f * u))
            drawOval(color, at, box, style = Stroke(w * u))
        }
        is Mark.Halo -> halo(Offset(m.x, m.y) * u, Size(m.w * u, m.h * u), 9f * u, Color(m.color), u)
        is Mark.Spot -> {
            drawRoundRect(
                Color.White.copy(alpha = .5f), Offset(m.x, m.y) * u, Size(m.w * u, m.h * u), CornerRadius(minOf(12f, m.w * .13f) * u),
                style = Stroke(1.5f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * u, 4f * u))),
            )
            if (m.text.isNotEmpty()) label(t, m.text, Offset(m.x + m.w / 2, m.y + m.h / 2) * u, m.w * .42f * u, Color.White.copy(alpha = .6f), Rond, shadow = false)
        }
        is Mark.Panel -> drawRoundRect(Color(0x59081430), Offset(m.x, m.y) * u, Size(m.w * u, m.h * u), CornerRadius(12f * u))
        is Mark.Dot -> {
            drawCircle(Color.White.copy(alpha = .28f), m.r * 2.1f * u, Offset(m.x, m.y) * u)
            drawCircle(Color.White.copy(alpha = .88f), m.r * u, Offset(m.x, m.y) * u)
        }
        is Mark.Trail -> {
            val path = Path().apply { m.points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * u, p.y * u) else lineTo(p.x * u, p.y * u) } }
            val dash = PathEffect.dashPathEffect(floatArrayOf(2f * u, 6f * u))
            drawPath(path, Color(0x99000000), style = Stroke(5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
            drawPath(path, Color.White, style = Stroke(2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
        }
        is Mark.Share -> {
            val dark = Color(0xFF1A1E28)
            val pale = Color(0xFFF3EDDF)
            val r = CornerRadius(8f * u)
            drawRoundRect(Palette.Panneau, Offset(m.x - 15, m.y - 8) * u, Size(30f * u, (m.h + 16) * u), CornerRadius(15f * u))
            // Le bas d'abord, sur toute la hauteur, puis le haut par-dessus.
            drawRoundRect(if (m.dark) pale else dark, Offset(m.x - 8, m.y) * u, Size(16f * u, m.h * u), r)
            drawRoundRect(if (m.dark) dark else pale, Offset(m.x - 8, m.y) * u, Size(16f * u, m.h * m.part * u), r)
        }
        is Mark.Dial -> {
            val at = Offset(m.x, m.y) * u
            val r = m.r * u
            drawCircle(Brush.verticalGradient(listOf(Color(0xFF2A5E8E), Color(0xFF0C2A47)), at.y - r, at.y + r), r, at)
            drawCircle(Palette.Or, r, at, style = Stroke(2.2f * u))
            val inner = r - 4 * u
            drawArc(Palette.Vert, -90f, 360f * m.part.coerceIn(0f, 1f), false, at - Offset(inner, inner), Size(2 * inner, 2 * inner), style = Stroke(4.5f * u, cap = StrokeCap.Round))
            label(t, m.text, at - Offset(0f, 4 * u), r * .75f, font = Rond)
            label(t, m.below, at + Offset(0f, r * .52f), r * .32f, Palette.OrClair)
        }
        is Mark.Steps -> m.labels.forEachIndexed { i, text ->
            val at = Offset(m.x + (i - (m.labels.size - 1) / 2f) * m.gap, m.y) * u
            drawCircle(if (i < m.done) Palette.Vert else if (i == m.done) Palette.Or else Color.White.copy(alpha = .2f), 10f * u, at)
            if (i < m.done) drawPath(Path().apply {
                moveTo(at.x - 4 * u, at.y)
                lineTo(at.x - u, at.y + 3.4f * u)
                lineTo(at.x + 4.4f * u, at.y - 3.4f * u)
            }, Color(0xFF07573F), style = Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            else label(t, text, at, 10.5f * u, if (i == m.done) Color(0xFF2B1500) else Color.White, shadow = false)
        }
    }
}

private fun DrawScope.chip(m: Mark.Chip, t: TextMeasurer) {
    val u = density
    val px = m.size * u
    // Largeur estimée : les pastilles ne portent que des nombres et des mots courts.
    val w = maxOf(m.text.length * px * .58f + px * .9f, px * 1.6f)
    val h = px * 1.55f
    val at = Offset(m.x * u - w / 2, m.y * u - h / 2)
    val r = CornerRadius(h / 2)
    drawRoundRect(Color(0x55000000), at + Offset(0f, 1.5f * u), Size(w, h), r)
    drawRoundRect(Color(m.color), at, Size(w, h), r)
    drawRoundRect(Color.White.copy(alpha = .55f), at, Size(w, h), r, style = Stroke(.9f * u))
    label(t, m.text, Offset(m.x, m.y) * u, px, font = Rond, shadow = false, room = w - px * .5f)
}

// ---------------------------------------------------------------- Plaques, messages et boutons

private fun Modifier.plaque() = clip(RoundedCornerShape(12.dp)).background(Palette.Panneau).border(1.dp, Palette.Bord, RoundedCornerShape(12.dp))

@Composable
private fun SeatPlate(name: String, avatar: String, seat: Seat, clock: Clock?, turn: Int, frozen: Boolean, onTick: (() -> Unit)?, modifier: Modifier) =
    Column(modifier.width(97.dp).zIndex(47f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
            AvatarImage(avatar, 48.dp, active = seat.active)
            if (clock != null) TimeRing(clock, turn, frozen, onTick)
        }
        Column(Modifier.fillMaxWidth().plaque().padding(horizontal = 6.dp, vertical = 3.dp)) {
            Text(name, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = Embossed)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                seat.icon?.let { LookView(it, Modifier.size(16.dp, (16 * it.ratio).dp)) }
                PointsText("${seat.score}", 17f)
                Text(seat.unit, fontSize = 11.sp, lineHeight = 13.sp, color = Palette.OrClair, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Text(seat.sub, fontSize = 10.sp, lineHeight = 12.sp, color = Palette.Discret, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }

@Composable
private fun Prompt(text: String, note: String?) = Box(Modifier.offset(3.dp, 130.dp).size(97.dp, 134.dp).zIndex(47f), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().plaque().padding(horizontal = 5.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = Embossed.copy(fontSize = 14.sp, lineHeight = 17.sp), textAlign = TextAlign.Center)
        note?.let {
            Text(it, style = Embossed.copy(fontSize = 11.sp, lineHeight = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Palette.Discret), textAlign = TextAlign.Center, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Grand bouton d'action ; le texte rapetisse pour que les mots longs tiennent. */
@Composable
private fun BigButton(a: Act, onClick: () -> Unit) {
    val glow = when (a.shade) {
        Shade.FEU -> Glow.FEU
        Shade.EMERAUDE -> Glow.EMERAUDE
        Shade.ROSE -> Glow.ROSE
        Shade.AZUR -> Glow.AZUR
    }
    val size = minOf(if (a.detail == null) 22f else 20f, 84f / (a.label.length * .56f))
    val small = a.detail?.let { minOf(13f, 86f / (it.length * .53f)) } ?: 13f
    ActionButton(a.label, glow, Modifier.fillMaxWidth(), a.detail, a.on, size, small, onClick)
}

/** Annonce en grand, au milieu de la table. */
@Composable
private fun Banner(text: String) {
    val pop = remember { Animatable(.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    Box(Modifier.offset(122.dp, 160.dp).size(600.dp, 70.dp).zIndex(45.5f), contentAlignment = Alignment.Center) {
        PointsText(text, 44f, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, color = Color(0xFFFFE08A))
    }
}

// ---------------------------------------------------------------- Fin de manche

@Composable
private fun EndPanel(e: End, onSound: () -> Unit, onReady: () -> Unit, onLeave: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(0) }
    var fast by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // On laisse voir le dernier coup, puis les lignes arrivent une à une.
        delay(e.delay.toLong())
        visible = true
        while (shown < e.lines.size) {
            delay(if (fast) 60 else 500)
            shown++
        }
        delay(if (fast) 0 else 350)
        shown++
        onSound()
    }
    if (!visible) return
    val measurer = rememberTextMeasurer(cacheSize = 40)
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxSize().zIndex(48f).background(Color(0x66061524)).pointerInput(Unit) { detectTapGestures { fast = true } })
    Column(
        Modifier.offset(126.dp, 14.dp).size(596.dp, 362.dp).zIndex(49f).clip(shape).background(Palette.Panneau).border(1.5.dp, Palette.Bord, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(e.title, style = Embossed.copy(fontSize = 25.sp, lineHeight = 30.sp), textAlign = TextAlign.Center)
        e.lines.take(shown).forEach { EndRow(it, measurer) }
        Spacer(Modifier.weight(1f))
        if (shown > e.lines.size) {
            if (e.gain.isNotEmpty()) PointsText(e.gain, 40f, color = Color(0xFFFFE08A))
            Text(e.summary, style = Embossed.copy(fontSize = 14.sp, lineHeight = 18.sp), textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GameButton("Quitter", Modifier.weight(1f), Tone.BLEU, minHeight = 50.dp, padding = 6.dp, onClick = onLeave)
                GameButton(
                    if (e.waiting) "En attente…" else if (e.over) "Revanche" else "Manche suivante", Modifier.weight(1.6f),
                    enabled = !e.waiting, minHeight = 50.dp, padding = 6.dp, onClick = onReady,
                )
            }
        }
    }
}

@Composable
private fun EndRow(l: EndLine, measurer: TextMeasurer) = Row(
    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(l.label, fontSize = 13.sp, lineHeight = 16.sp, color = Palette.OrClair)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            // Assez petites pour laisser la place au détail, même avec une main pleine.
            val w = if (l.looks.size > 7) 27f else 33f
            l.looks.forEach { LookView(it, Modifier.size(w.dp, (w * it.ratio).dp), null, measurer) }
            if (l.detail.isNotEmpty()) Text(l.detail, Modifier.padding(start = if (l.looks.isEmpty()) 0.dp else 8.dp), fontSize = 13.sp, lineHeight = 16.sp)
        }
    }
    PointsText(l.value, if (l.value.length > 4) 21f else 33f)
}
