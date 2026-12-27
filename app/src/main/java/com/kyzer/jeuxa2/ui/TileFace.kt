package com.kyzer.jeuxa2.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.kyzer.jeuxa2.ramicube.color
import com.kyzer.jeuxa2.ramicube.isJoker
import com.kyzer.jeuxa2.ramicube.number
import com.kyzer.jeuxa2.ramicube.tileName

/** Hauteur d'une tuile pour une largeur de 1. */
const val TILE_RATIO = 1.28f

private val Inks = listOf(Color(0xFF1C1E29), Color(0xFFD81F31), Color(0xFF1560DC), Color(0xFFEE8200))

/**
 * Une tuile de Ramicube : ivoire, en relief, le numéro dans sa couleur. La petite forme dessous répète la couleur
 * pour ceux qui les distinguent mal : rond noir, cœur rouge, losange bleu, triangle orange.
 */
@Composable
fun TileFace(tile: Int, modifier: Modifier = Modifier, border: Color? = null, measurer: TextMeasurer = rememberTextMeasurer()) =
    Canvas(modifier.semantics { contentDescription = tile.tileName }) {
        val w = size.width
        body()
        if (tile.isJoker) joker() else {
            val ink = Inks[tile.color]
            val style = TextStyle(color = ink, fontFamily = Rond, fontWeight = FontWeight.Bold, fontSize = (w * .62f).toSp())
            val text = measurer.measure("${tile.number}", style, softWrap = false, maxLines = 1)
            drawText(text, topLeft = Offset((w - text.size.width) / 2f, size.height * .39f - text.size.height / 2f))
            mark(tile.color, ink)
        }
        border?.let { drawRoundRect(it, cornerRadius = CornerRadius(w * .16f), style = Stroke(w * .075f)) }
    }

/** Dos d'une tuile : la même, sans numéro. */
@Composable
fun TileBack(modifier: Modifier = Modifier) = Canvas(modifier) { body() }

private fun DrawScope.body() {
    val w = size.width
    val r = CornerRadius(w * .16f)
    val edge = w * .09f
    // Ombre, tranche plus sombre, puis face bombée.
    for (i in 1..3) drawRoundRect(Color.Black.copy(alpha = .09f), Offset(-w * .012f * i, w * .035f * i), Size(w * (1 + .024f * i), size.height), r)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFD9CDB4), Color(0xFFAE9F82))), cornerRadius = r)
    val face = Size(w, size.height - edge)
    drawRoundRect(Brush.linearGradient(listOf(Color(0xFFFFFDF6), Color(0xFFF6EEDC), Color(0xFFE9DEC6)), Offset.Zero, Offset(w * .6f, face.height)), size = face, cornerRadius = r)
    drawRoundRect(Color.White.copy(alpha = .8f), Offset(w * .03f, w * .03f), Size(w * .94f, face.height - w * .06f), r, style = Stroke(w * .025f))
}

private fun DrawScope.mark(color: Int, ink: Color) {
    val c = Offset(size.width / 2, size.height * .755f)
    val s = size.width * .095f
    when (color) {
        0 -> drawCircle(ink, s, c)
        1 -> drawPath(Path().apply {
            moveTo(c.x, c.y + s * 1.15f)
            cubicTo(c.x - s * 2.2f, c.y - s * .35f, c.x - s * .8f, c.y - s * 1.7f, c.x, c.y - s * .55f)
            cubicTo(c.x + s * .8f, c.y - s * 1.7f, c.x + s * 2.2f, c.y - s * .35f, c.x, c.y + s * 1.15f)
        }, ink)
        2 -> drawPath(polygon(c, s * 1.25f, 4), ink)
        else -> drawPath(polygon(c + Offset(0f, s * .2f), s * 1.3f, 3), ink)
    }
}

/** Le joker : une fleur de quatre pétales, un par couleur. */
private fun DrawScope.joker() {
    val c = Offset(size.width / 2, size.height * .46f)
    val r = size.width * .30f
    Inks.forEachIndexed { i, ink ->
        rotate(i * 90f + 45f, c) { drawOval(ink, Offset(c.x - r * .42f, c.y - r * 1.12f), Size(r * .84f, r * 1.08f)) }
    }
    drawCircle(Color(0xFFFFC04A), r * .34f, c)
    drawCircle(Color.White, r * .34f, c, style = Stroke(size.width * .03f))
}

private fun polygon(c: Offset, r: Float, sides: Int) = Path().apply {
    for (i in 0 until sides) {
        val a = Math.toRadians(-90.0 + i * 360.0 / sides)
        val p = c + Offset((kotlin.math.cos(a) * r).toFloat(), (kotlin.math.sin(a) * r).toFloat())
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}
