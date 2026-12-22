package com.kyzer.jeuxa2.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.ginrami.CARREAU
import com.kyzer.jeuxa2.ginrami.COEUR
import com.kyzer.jeuxa2.ginrami.PIQUE
import com.kyzer.jeuxa2.ginrami.cardName
import com.kyzer.jeuxa2.ginrami.rankLabel
import com.kyzer.jeuxa2.ginrami.suit

/**
 * Une carte : grand rang en haut, grand symbole en bas, lisible même petite.
 * Les symboles sont dessinés, pas écrits : certains téléphones les remplacent par des emojis.
 */
@Composable
fun CardFace(card: Int, modifier: Modifier = Modifier, border: Color? = null, band: Color? = null) {
    val measurer = rememberTextMeasurer()
    val ink = if (card.suit == COEUR || card.suit == CARREAU) Palette.Rouge else Palette.Encre
    val symbol = remember(card.suit) { suitPath(card.suit) }
    Box(modifier.semantics { contentDescription = card.cardName }) {
        Canvas(Modifier.fillMaxSize()) {
            val r = CornerRadius(size.width * 0.12f)
            drawRoundRect(Palette.Creme, cornerRadius = r)
            if (band != null) {
                clipRect(top = size.height * 0.92f) { drawRoundRect(band, cornerRadius = r) }
            }
            val style = TextStyle(
                color = ink, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                fontSize = (size.width * 0.46f).toSp(),
            )
            val text = measurer.measure(card.rankLabel, style, softWrap = false, maxLines = 1)
            drawText(text, topLeft = Offset(size.width * 0.10f, size.height * 0.02f))
            drawSymbol(symbol, ink, Offset(size.width * 0.40f, size.height * 0.50f), size.width * 0.48f)
            drawRoundRect(
                border ?: Palette.Encre.copy(alpha = 0.35f), cornerRadius = r,
                style = Stroke(if (border != null) 3.dp.toPx() else 1.dp.toPx()),
            )
        }
    }
}

/** Dos de carte : deux cercles qui se croisent, un par joueur. */
@Composable
fun CardBack(modifier: Modifier = Modifier, border: Color? = null) {
    Canvas(modifier) {
        val r = CornerRadius(size.width * 0.12f)
        drawRoundRect(Palette.Creme, cornerRadius = r)
        val m = size.width * 0.08f
        drawRoundRect(
            Palette.Relief, Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m), CornerRadius(size.width * 0.07f),
        )
        val radius = size.width * 0.22f
        val stroke = Stroke(size.width * 0.05f)
        drawCircle(Palette.Safran, radius, center.copy(x = center.x - radius * 0.5f), style = stroke)
        drawCircle(Palette.Creme, radius, center.copy(x = center.x + radius * 0.5f), style = stroke)
        drawRoundRect(
            border ?: Palette.Encre.copy(alpha = 0.35f), cornerRadius = r,
            style = Stroke(if (border != null) 3.dp.toPx() else 1.dp.toPx()),
        )
    }
}

private fun DrawScope.drawSymbol(path: Path, color: Color, at: Offset, side: Float) =
    translate(at.x, at.y) { scale(side, side, pivot = Offset.Zero) { drawPath(path, color) } }

/** Symboles dessinés dans un carré de 1 sur 1. */
private fun suitPath(suit: Int) = Path().apply {
    fun circle(x: Float, y: Float, r: Float) = addOval(Rect(x - r, y - r, x + r, y + r))
    fun stem() {
        moveTo(0.5f, 0.55f)
        quadraticBezierTo(0.5f, 0.9f, 0.3f, 0.98f)
        lineTo(0.7f, 0.98f)
        quadraticBezierTo(0.5f, 0.9f, 0.5f, 0.55f)
        close()
    }
    when (suit) {
        PIQUE -> {
            moveTo(0.5f, 0.02f)
            cubicTo(0.62f, 0.25f, 0.95f, 0.36f, 0.95f, 0.61f)
            cubicTo(0.95f, 0.83f, 0.62f, 0.85f, 0.5f, 0.65f)
            cubicTo(0.38f, 0.85f, 0.05f, 0.83f, 0.05f, 0.61f)
            cubicTo(0.05f, 0.36f, 0.38f, 0.25f, 0.5f, 0.02f)
            close()
            stem()
        }
        COEUR -> {
            moveTo(0.5f, 0.96f)
            cubicTo(0.35f, 0.75f, 0.03f, 0.58f, 0.03f, 0.32f)
            cubicTo(0.03f, 0.02f, 0.4f, -0.02f, 0.5f, 0.24f)
            cubicTo(0.6f, -0.02f, 0.97f, 0.02f, 0.97f, 0.32f)
            cubicTo(0.97f, 0.58f, 0.65f, 0.75f, 0.5f, 0.96f)
            close()
        }
        CARREAU -> {
            moveTo(0.5f, 0f)
            quadraticBezierTo(0.66f, 0.28f, 0.9f, 0.5f)
            quadraticBezierTo(0.66f, 0.72f, 0.5f, 1f)
            quadraticBezierTo(0.34f, 0.72f, 0.1f, 0.5f)
            quadraticBezierTo(0.34f, 0.28f, 0.5f, 0f)
            close()
        }
        else -> {
            circle(0.5f, 0.25f, 0.22f)
            circle(0.26f, 0.58f, 0.22f)
            circle(0.74f, 0.58f, 0.22f)
            circle(0.5f, 0.5f, 0.12f)
            stem()
        }
    }
}
