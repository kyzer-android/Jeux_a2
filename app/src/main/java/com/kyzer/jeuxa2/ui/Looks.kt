package com.kyzer.jeuxa2.ui

import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as Easel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.jaipur.ARGENT
import com.kyzer.jeuxa2.jaipur.CUIR
import com.kyzer.jeuxa2.jaipur.DIAMANT
import com.kyzer.jeuxa2.jaipur.EPICES
import com.kyzer.jeuxa2.jaipur.Jaipur
import com.kyzer.jeuxa2.jaipur.OR
import com.kyzer.jeuxa2.jaipur.TISSU
import com.kyzer.jeuxa2.phase10.hue
import com.kyzer.jeuxa2.phase10.isSkip
import com.kyzer.jeuxa2.phase10.isWild
import com.kyzer.jeuxa2.phase10.value
import com.kyzer.jeuxa2.scene.Art
import com.kyzer.jeuxa2.scene.Backdrop
import com.kyzer.jeuxa2.scene.Layout
import com.kyzer.jeuxa2.scene.Look
import kotlin.math.ceil
import kotlin.math.roundToInt

val Art.res: Int
    get() = when (this) {
        Art.NOIR -> R.drawable.pion_noir
        Art.BLANC -> R.drawable.pion_blanc
        Art.IVOIRE -> R.drawable.pion_ivoire
        Art.BORDEAUX -> R.drawable.pion_bordeaux
        Art.GRAINE1 -> R.drawable.pion_graine1
        Art.GRAINE2 -> R.drawable.pion_graine2
        Art.GRAINE3 -> R.drawable.pion_graine3
        Art.FICHE_BLEUE -> R.drawable.pion_fiche_bleue
        Art.FICHE_ROUGE -> R.drawable.pion_fiche_rouge
        Art.DE1 -> R.drawable.pion_de1
        Art.DE2 -> R.drawable.pion_de2
        Art.DE3 -> R.drawable.pion_de3
        Art.DE4 -> R.drawable.pion_de4
        Art.DE5 -> R.drawable.pion_de5
        Art.DE6 -> R.drawable.pion_de6
    }

val Backdrop.res: Int
    get() = when (this) {
        Backdrop.AWALE -> R.drawable.plateau_awale
        Backdrop.OTHELLO -> R.drawable.plateau_othello
        Backdrop.BACKGAMMON -> R.drawable.plateau_backgammon
        Backdrop.JAIPUR -> R.drawable.plateau_jaipur
        Backdrop.SKIPBO -> R.drawable.plateau_skipbo
        Backdrop.PHASE10 -> R.drawable.plateau_phase10
        Backdrop.CRIBBAGE -> R.drawable.plateau_cribbage
    }

/** Teinte du dos des cartes de chaque jeu. */
private fun backColors(b: Backdrop) = when (b) {
    Backdrop.JAIPUR -> listOf(Color(0xFFF2B04A), Color(0xFFC2543A), Color(0xFF7A2436))
    Backdrop.SKIPBO -> listOf(Color(0xFF4FC3F7), Color(0xFF2D6FD8), Color(0xFF1B3A93))
    Backdrop.PHASE10 -> listOf(Color(0xFF8E7BFF), Color(0xFF5B3FD0), Color(0xFF2F1F86))
    else -> listOf(Color(0xFFFF8F5E), Color(0xFFE2474C), Color(0xFFA92245))
}

/** Skip-Bo : une teinte par tranche de trois numéros, claire puis foncée. */
private val Bands = listOf(
    Color(0xFF12B5C9) to Color(0xFF0A7D93), Color(0xFF3F7BF0) to Color(0xFF2247B8), Color(0xFF9257EA) to Color(0xFF5E2BB4), Color(0xFFF0508E) to Color(0xFFB3205E),
)

/** Phase 10 : quatre couleurs, chacune avec sa forme pour ceux qui les distinguent mal. */
private val Hues = listOf(Color(0xFFD81F31), Color(0xFF1560DC), Color(0xFF0E9F6E), Color(0xFFEE8200))

/** Marchandises de Jaipur : fond de carte, puis couleur du nom. */
private val Wares = listOf(
    Color(0xFFE3F4FF) to Color(0xFF1E88C9), Color(0xFFFFF2C4) to Color(0xFFC98A12), Color(0xFFE6EDF7) to Color(0xFF5F6C84), Color(0xFFEBE0FF) to Color(0xFF7C3AED),
    Color(0xFFDDF5E8) to Color(0xFF1F8A5B), Color(0xFFF5E3D0) to Color(0xFF8A4B25), Color(0xFFFFEBC8) to Color(0xFFA5692B),
)

/** Dessine une carte, un jeton ou un pion. */
@Composable
fun LookView(look: Look, modifier: Modifier = Modifier, edge: Color? = null, measurer: TextMeasurer = rememberTextMeasurer()) {
    val name = lookName(look)
    when (look) {
        is Look.Playing -> CardFace(look.card, modifier, edge)
        is Look.Back -> CardBack(modifier, edge, backColors(look.tint))
        is Look.Piece -> Box(modifier) {
            // Une ombre douce, sauf pour les fiches, plantées dans la planche.
            if (look.ratio == 1f) Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width * .55f, size.height * .6f)
                drawCircle(Brush.radialGradient(listOf(Color(0x73000000), Color.Transparent), c, size.width * .62f), size.width * .62f, c)
            }
            Image(painterResource(look.art.res), name, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
        else -> Spacer(modifier.semantics { contentDescription = name }.drawWithCache {
            val image = if (size.width < 1f) null else picture(look, edge, size, measurer, layoutDirection)
            onDrawBehind { if (image != null) drawImage(image, Offset(-size.width * SIDE, -size.width * SIDE)) }
        })
    }
}

/** Marges d'une image autour de l'objet, en largeurs d'objet : son ombre et l'épaisseur des piles de jetons dépassent. */
private const val SIDE = .12f
private const val FOOT = .36f

private data class Shot(val look: Look, val edge: Color?, val width: Int, val height: Int)

/** Les objets déjà dessinés, 32 Mo au plus. */
private val shots = object : LruCache<Shot, ImageBitmap>(32 * 1024) {
    override fun sizeOf(key: Shot, value: ImageBitmap) = value.width * value.height / 256 + 1
}

/**
 * Dessine l'objet une seule fois, par le processeur, puis le garde comme image : la carte graphique n'a plus qu'à la déplacer.
 * Refaire ces dessins à chaque image coûtait cher, et la table de Jaipur faisait planter l'émulateur.
 */
private fun Density.picture(look: Look, edge: Color?, box: Size, measurer: TextMeasurer, direction: LayoutDirection): ImageBitmap {
    val key = Shot(look, edge, box.width.roundToInt(), box.height.roundToInt())
    shots.get(key)?.let { return it }
    val side = box.width * SIDE
    val foot = box.width * FOOT
    val image = ImageBitmap(ceil(box.width + side * 2).toInt(), ceil(box.height + side + foot).toInt())
    CanvasDrawScope().draw(this, direction, Easel(image), Size(box.width + side * 2, box.height + side + foot)) {
        inset(side, side, side, foot) {
            when (look) {
                is Look.Number -> numberCard(look, measurer, edge)
                is Look.Phase -> phaseCard(look.card, measurer, edge)
                is Look.Ware -> wareCard(look.kind, measurer, edge)
                is Look.Token -> token(look, measurer)
                is Look.Bonus -> bonus(look, measurer)
                is Look.Cube -> cube(look.value, measurer)
                else -> Unit
            }
        }
    }
    shots.put(key, image)
    return image
}

/** Ce que lit un lecteur d'écran. */
private fun lookName(look: Look) = when (look) {
    is Look.Number -> if (look.value == 0) "joker" else "${look.value}"
    is Look.Phase -> if (look.card.isWild) "joker" else if (look.card.isSkip) "Passe" else "${look.card.value} ${listOf("rouge", "bleu", "vert", "orange")[look.card.hue]}"
    is Look.Ware -> Jaipur.NAMES[look.kind]
    is Look.Token -> "jeton ${Jaipur.NAMES[look.kind]}, vaut ${look.value}"
    is Look.Bonus -> "bonus ${look.title}"
    is Look.Cube -> "videau ${look.value}"
    is Look.Piece -> look.art.name.lowercase()
    else -> "carte"
}

/** Les deux ou trois objets qui représentent un jeu dans la liste. */
@Composable
fun GameIcon(layout: Layout, side: Float) = Box(Modifier.size(side.dp)) {
    layout.icon.sortedBy { it.z }.forEach { s ->
        LookView(s.look, Modifier.offset(((s.x - s.w / 2) * side).dp, (s.y * side - s.h * side / 2).dp).size((s.w * side).dp, (s.h * side).dp).rotate(s.tilt))
    }
}

// ---------------------------------------------------------------- Outils de dessin

/** Écrit [text] centré en [at], ou commençant là si [left]. [size] en pixels ; réduit pour tenir dans [room]. */
internal fun DrawScope.label(
    m: TextMeasurer, text: String, at: Offset, size: Float, color: Color = Color.White, font: FontFamily = Outfit, left: Boolean = false, shadow: Boolean = true, room: Float = Float.MAX_VALUE,
) {
    fun measure(px: Float) = m.measure(
        text,
        TextStyle(
            color = color, fontFamily = font, fontWeight = if (font == Outfit) FontWeight.ExtraBold else FontWeight.Bold, fontSize = px.toSp(),
            shadow = if (shadow) Shadow(Color(0xBF04163A), Offset.Zero, px * .25f) else null,
        ),
        softWrap = false, maxLines = 1,
    )
    var t = measure(size)
    if (t.size.width > room) t = measure(size * room / t.size.width)
    drawText(t, topLeft = Offset(if (left) at.x else at.x - t.size.width / 2f, at.y - t.size.height / 2f))
}

private fun shape(vararg xy: Float) = Path().apply {
    moveTo(xy[0], xy[1])
    for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
    close()
}

/** Dessine dans un carré de 100 unités, posé en [at] et large de [side] pixels. */
private fun DrawScope.units(at: Offset, side: Float, block: DrawScope.() -> Unit) = translate(at.x, at.y) { scale(side / 100f, side / 100f, pivot = Offset.Zero) { block() } }

private fun DrawScope.sheet(edge: Color?) {
    val w = size.width
    val r = CornerRadius(w * .13f)
    cardShadow(r)
    drawRoundRect(Brush.linearGradient(listOf(Color.White, Color.White, Color(0xFFDFD9EA)), Offset(w * .3f, 0f), Offset(w * .7f, size.height)), cornerRadius = r)
    drawRoundRect(edge ?: Color(0x33302050), cornerRadius = r, style = Stroke(if (edge != null) w * .045f else w * .012f))
}

/** Le joker : quatre pétales, un par couleur. */
private fun DrawScope.flower(c: Offset, r: Float, inks: List<Color>) {
    inks.forEachIndexed { i, ink -> rotate(i * 90f + 45f, c) { drawOval(ink, Offset(c.x - r * .42f, c.y - r * 1.12f), Size(r * .84f, r * 1.08f)) } }
    drawCircle(Color(0xFFFFC04A), r * .34f, c)
    drawCircle(Color.White, r * .34f, c, style = Stroke(r * .1f))
}

// ---------------------------------------------------------------- Cartes

private fun DrawScope.numberCard(look: Look.Number, m: TextMeasurer, edge: Color?) {
    val w = size.width
    val h = size.height
    sheet(edge)
    val inks = Bands.map { it.first }
    if (look.value == 0) {
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFFF3CF), Color(0xFFFFE1A0))), Offset(w * .07f, w * .07f), Size(w * .86f, h - w * .14f), CornerRadius(w * .09f))
        flower(Offset(w / 2, h / 2), w * .36f, inks)
        label(m, "Joker", Offset(w / 2, h * .87f), w * .17f, Color(0xFF8F4A08), Rond, shadow = false)
        flower(Offset(w * .19f, h * .13f), w * .11f, inks)
        return
    }
    val (light, deep) = Bands[(look.value - 1) / 3]
    drawRoundRect(Brush.verticalGradient(listOf(light, deep), h * .3f, h * .95f), Offset(w * .07f, h * .3f), Size(w * .86f, h * .65f), CornerRadius(w * .09f))
    label(m, "${look.value}", Offset(w * .1f, h * .165f), w * .34f, deep, Rond, left = true, shadow = false)
    label(m, "${look.value}", Offset(w / 2, h * .63f), w * .6f, Color.White, Rond)
    if (look.joker) flower(Offset(w * .82f, h * .15f), w * .12f, inks)
}

private fun DrawScope.phaseCard(card: Int, m: TextMeasurer, edge: Color?) {
    val w = size.width
    val h = size.height
    sheet(edge)
    if (card.isWild) {
        flower(Offset(w / 2, h * .55f), w * .34f, Hues)
        flower(Offset(w * .2f, h * .14f), w * .13f, Hues)
        return
    }
    if (card.isSkip) {
        val gray = Color(0xFF5B6478)
        drawCircle(gray, w * .25f, Offset(w / 2, h * .57f), style = Stroke(w * .1f))
        drawLine(gray, Offset(w * .33f, h * .69f), Offset(w * .67f, h * .45f), w * .1f)
        label(m, "Passe", Offset(w * .36f, h * .14f), w * .22f, gray, Rond, shadow = false)
        return
    }
    val ink = Hues[card.hue]
    label(m, "${card.value}", Offset(w * .09f, h * .18f), w * .42f, ink, Rond, left = true, shadow = false)
    hueMark(card.hue, Offset(w * .24f, h * .39f), w * .09f)
    hueMark(card.hue, Offset(w * .6f, h * .68f), w * .21f)
}

/** Coeur rouge, losange bleu, rond vert, triangle orange. */
private fun DrawScope.hueMark(hue: Int, c: Offset, s: Float) {
    val ink = Hues[hue]
    when (hue) {
        0 -> drawPath(Path().apply {
            moveTo(c.x, c.y + s * 1.15f)
            cubicTo(c.x - s * 2.2f, c.y - s * .35f, c.x - s * .8f, c.y - s * 1.7f, c.x, c.y - s * .55f)
            cubicTo(c.x + s * .8f, c.y - s * 1.7f, c.x + s * 2.2f, c.y - s * .35f, c.x, c.y + s * 1.15f)
        }, ink)
        1 -> drawPath(shape(c.x, c.y - s * 1.28f, c.x + s * 1.28f, c.y, c.x, c.y + s * 1.28f, c.x - s * 1.28f, c.y), ink)
        2 -> drawCircle(ink, s, c)
        else -> drawPath(shape(c.x, c.y - s * 1.08f, c.x + s * 1.11f, c.y + s * .84f, c.x - s * 1.11f, c.y + s * .84f), ink)
    }
}

private fun DrawScope.wareCard(kind: Int, m: TextMeasurer, edge: Color?) {
    val w = size.width
    val h = size.height
    val (pale, ink) = Wares[kind]
    sheet(edge)
    val at = Offset(w * .06f, w * .06f)
    val inner = Size(w * .88f, h - w * .12f)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White, pale)), at, inner, CornerRadius(w * .09f))
    drawRoundRect(ink.copy(alpha = .45f), at, inner, CornerRadius(w * .09f), style = Stroke(w * .018f))
    units(Offset(w * .08f, h * .1f), w * .84f) { ware(kind) }
    drawRoundRect(ink, Offset(w * .06f, h * .78f), Size(w * .88f, h * .18f), CornerRadius(w * .08f))
    label(m, Jaipur.NAMES[kind], Offset(w / 2, h * .87f), w * .215f, Color.White, Rond, shadow = false, room = w * .8f)
}

private fun DrawScope.token(look: Look.Token, m: TextMeasurer) {
    val r = size.width / 2
    val (pale, ink) = Wares[look.kind]
    val step = r * .1f
    for (i in minOf(look.left, 6) - 1 downTo 0) {
        val c = Offset(r, r + i * step)
        drawCircle(Color(0x2E000000), r, c + Offset(r * .06f, r * .1f))
        drawCircle(ink, r, c)
        drawCircle(Color.White.copy(alpha = .6f), r, c, style = Stroke(r * .04f))
    }
    drawCircle(pale, r * .84f, Offset(r, r))
    units(Offset(r * .2f, r * .26f), r * .98f) { ware(look.kind) }
    label(m, "${look.value}", Offset(r * 1.38f, r * 1.2f), r * .98f, ink, Rond, shadow = false)
}

private fun DrawScope.bonus(look: Look.Bonus, m: TextMeasurer) {
    val r = size.width / 2
    for (i in minOf(look.left, 5) - 1 downTo 0) {
        val c = Offset(r, r + i * r * .11f)
        drawCircle(if (i == 0) Color(0xFF1B4F86) else Color(0xFF0C2A47), r, c)
        drawCircle(Color(0xFFFFC04A), r, c, style = Stroke(r * .07f))
    }
    label(m, look.title, Offset(r, r * .76f), r * .74f, Color.White, Rond)
    label(m, look.gain, Offset(r, r * 1.42f), r * .46f, Color(0xFFFFD98A), room = r * 1.6f)
}

private fun DrawScope.cube(value: Int, m: TextMeasurer) {
    val w = size.width
    val r = CornerRadius(w * .2f)
    drawRoundRect(Color(0x55000000), Offset(w * .06f, w * .12f), Size(w, w), r)
    drawRoundRect(Color(0xFFB9A67C), Offset(0f, w * .08f), Size(w, w * .92f), r)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFFFDF2), Color(0xFFE9DBB6))), Offset.Zero, Size(w, w * .88f), r)
    label(m, "$value", Offset(w / 2, w * .44f), w * .52f, Color(0xFF8E1D33), Rond, shadow = false)
}

// ---------------------------------------------------------------- Marchandises, dans un carré de 100

private fun DrawScope.ware(kind: Int) = when (kind) {
    DIAMANT -> diamond()
    OR -> gold()
    ARGENT -> silver()
    TISSU -> cloth()
    EPICES -> spices()
    CUIR -> leather()
    else -> camel()
}

private fun DrawScope.diamond() {
    drawPath(shape(22f, 34f, 36f, 18f, 64f, 18f, 78f, 34f, 50f, 82f), Color(0xFF38B6F1))
    drawPath(shape(36f, 18f, 64f, 18f, 60f, 34f, 40f, 34f), Color(0xFFBDE9FF))
    drawPath(shape(22f, 34f, 36f, 18f, 40f, 34f), Color(0xFF6CCBF7))
    drawPath(shape(64f, 18f, 78f, 34f, 60f, 34f), Color(0xFF1C8FD0))
    drawPath(shape(40f, 34f, 60f, 34f, 50f, 82f), Color(0xFFE4F7FF))
    drawPath(shape(60f, 34f, 78f, 34f, 50f, 82f), Color(0xFF1479B8))
}

private fun DrawScope.gold() {
    fun bar(x: Float, y: Float) {
        drawPath(shape(x, y + 22, x + 7, y + 4, x + 33, y + 4, x + 40, y + 22), Color(0xFFC98A12))
        drawPath(shape(x + 7, y + 4, x + 12, y - 4, x + 38, y - 4, x + 33, y + 4), Color(0xFFFFD34D))
        drawPath(shape(x + 33, y + 4, x + 38, y - 4, x + 46, y + 14, x + 40, y + 22), Color(0xFFF6B51E))
    }
    bar(5f, 56f)
    bar(49f, 56f)
    bar(27f, 30f)
}

private fun DrawScope.silver() {
    val cup = Path().apply {
        moveTo(27f, 16f)
        lineTo(73f, 16f)
        cubicTo(73f, 48f, 62f, 54f, 54f, 57f)
        lineTo(54f, 72f)
        cubicTo(58f, 78f, 68f, 78f, 70f, 85f)
        lineTo(30f, 85f)
        cubicTo(32f, 78f, 42f, 78f, 46f, 72f)
        lineTo(46f, 57f)
        cubicTo(38f, 54f, 27f, 48f, 27f, 16f)
        close()
    }
    drawPath(cup, Brush.linearGradient(listOf(Color(0xFF8E9BB0), Color(0xFFF4F8FD), Color(0xFFA9B5C8), Color(0xFF76839A)), Offset(26f, 0f), Offset(74f, 0f)))
    drawOval(Color(0xFF5F6C84), Offset(27f, 11f), Size(46f, 10f))
    drawCircle(Color(0xFF3FA9F5), 5f, Offset(50f, 36f))
}

private fun DrawScope.cloth() {
    for ((deep, light, y) in listOf(
        Triple(Color(0xFF7C3AED), Color(0xFFA78BFA), 62f), Triple(Color(0xFFDB2777), Color(0xFFF9A8D4), 44f), Triple(Color(0xFF0891B2), Color(0xFF7DE3F4), 26f),
    )) {
        drawRoundRect(deep, Offset(14f, y), Size(72f, 19f), CornerRadius(9f))
        drawOval(light, Offset(16f, y), Size(16f, 19f))
        drawCircle(deep, 4.2f, Offset(24f, y + 9.5f), style = Stroke(2.2f))
        drawLine(Color.White.copy(alpha = .45f), Offset(40f, y + 5), Offset(78f, y + 5), 2f, StrokeCap.Round)
    }
}

private fun DrawScope.spices() {
    drawPath(Path().apply {
        moveTo(18f, 58f)
        quadraticBezierTo(42f, 44f, 50f, 16f)
        quadraticBezierTo(58f, 44f, 82f, 58f)
        close()
    }, Color(0xFFE8590C))
    drawPath(Path().apply {
        moveTo(18f, 58f)
        quadraticBezierTo(42f, 44f, 50f, 16f)
        quadraticBezierTo(50f, 44f, 46f, 58f)
        close()
    }, Color(0xFFFF922B))
    drawPath(Path().apply {
        moveTo(12f, 56f)
        lineTo(88f, 56f)
        cubicTo(86f, 78f, 70f, 86f, 50f, 86f)
        cubicTo(30f, 86f, 14f, 78f, 12f, 56f)
        close()
    }, Color(0xFF2F9E6E))
    drawRect(Color(0xFF57C793), Offset(12f, 55f), Size(76f, 6f))
    for (i in 0..4) drawCircle(Color(0xFFFFE08A), 2.6f, Offset(26f + i * 12, 71f))
}

private fun DrawScope.leather() {
    drawArc(Color(0xFF6B3A1E), 180f, 180f, false, Offset(33f, 17f), Size(34f, 34f), style = Stroke(6f))
    drawRoundRect(Color(0xFF8A4B25), Offset(17f, 34f), Size(66f, 50f), CornerRadius(10f))
    drawPath(Path().apply {
        moveTo(17f, 44f)
        quadraticBezierTo(17f, 34f, 27f, 34f)
        lineTo(73f, 34f)
        quadraticBezierTo(83f, 34f, 83f, 44f)
        lineTo(83f, 52f)
        quadraticBezierTo(50f, 74f, 17f, 52f)
        close()
    }, Color(0xFFB2703F))
    drawPath(Path().apply {
        moveTo(20f, 51f)
        quadraticBezierTo(50f, 70f, 80f, 51f)
    }, Color(0xFFF0CFA0), style = Stroke(1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
    drawRoundRect(Color(0xFFFFC04A), Offset(43f, 56f), Size(14f, 12f), CornerRadius(3f))
    drawCircle(Color(0xFF8A4B25), 2.4f, Offset(50f, 62f))
}

private fun DrawScope.camel() {
    val coat = Color(0xFFD9A25F)
    val dark = Color(0xFFB47C3C)
    fun line(color: Color, width: Float, path: Path.() -> Unit) = drawPath(Path().apply(path), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    for (x in listOf(37f, 66f)) line(dark, 7f) { moveTo(x, 60f); lineTo(x + 1, 84f) }
    for (x in listOf(29f, 58f)) line(coat, 7.5f) { moveTo(x, 58f); lineTo(x - 1, 85f) }
    drawOval(coat, Offset(21f, 41f), Size(50f, 26f))
    drawPath(Path().apply {
        moveTo(22f, 52f)
        quadraticBezierTo(28f, 24f, 37f, 38f)
        quadraticBezierTo(45f, 46f, 49f, 38f)
        quadraticBezierTo(57f, 22f, 69f, 50f)
        close()
    }, coat)
    line(coat, 11f) { moveTo(66f, 54f); quadraticBezierTo(80f, 54f, 79f, 28f) }
    rotate(12f, Offset(84f, 24f)) { drawOval(coat, Offset(73f, 17.5f), Size(22f, 13f)) }
    rotate(-23f, Offset(76f, 17f)) { drawOval(dark, Offset(73.4f, 12.5f), Size(5.2f, 9f)) }
    drawCircle(Color(0xFF2A1320), 1.8f, Offset(83f, 22f))
    line(dark, 2.4f) { moveTo(22f, 52f); quadraticBezierTo(15f, 58f, 17f, 68f) }
    drawPath(Path().apply {
        moveTo(38f, 37f)
        quadraticBezierTo(44f, 46f, 49f, 37f)
        lineTo(54f, 60f)
        lineTo(34f, 60f)
        close()
    }, Color(0xFFC2334A))
    drawRect(Color(0xFFFFC04A), Offset(34f, 57f), Size(20f, 4f))
}
