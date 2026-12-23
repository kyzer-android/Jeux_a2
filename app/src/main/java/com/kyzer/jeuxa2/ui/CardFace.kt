package com.kyzer.jeuxa2.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.kyzer.jeuxa2.ginrami.CARREAU
import com.kyzer.jeuxa2.ginrami.COEUR
import com.kyzer.jeuxa2.ginrami.PIQUE
import com.kyzer.jeuxa2.ginrami.cardName
import com.kyzer.jeuxa2.ginrami.rankLabel
import com.kyzer.jeuxa2.ginrami.suit

/**
 * Une carte. Les symboles sont dessinés, pas écrits : certains téléphones les remplacent par des emojis.
 * [band] colore le haut de la carte quand elle appartient à une combinaison.
 */
@Composable
fun CardFace(card: Int, modifier: Modifier = Modifier, border: Color? = null, band: Color? = null) {
    val measurer = rememberTextMeasurer()
    val ink = if (card.suit == COEUR || card.suit == CARREAU) Palette.Rouge else Palette.Encre
    val symbol = remember(card.suit) { suitPath(card.suit) }
    Canvas(modifier.semantics { contentDescription = card.cardName }) {
        val w = size.width
        val r = CornerRadius(w * 0.13f)
        cardShadow(r)
        drawRoundRect(
            Brush.linearGradient(listOf(Color.White, Color.White, Color(0xFFDFD9EA)), Offset(w * .3f, 0f), Offset(w * .7f, size.height)), cornerRadius = r,
        )
        if (band != null) clipRect(bottom = size.height * 0.07f) { drawRoundRect(band, cornerRadius = r) }
        val style = TextStyle(
            color = ink, fontFamily = Oswald, fontWeight = FontWeight.Bold,
            fontSize = (w * 0.40f).toSp(), letterSpacing = (-w * 0.012f).toSp(),
        )
        val text = measurer.measure(card.rankLabel, style, softWrap = false, maxLines = 1)
        // Le rang et son petit symbole restent visibles quand les cartes se chevauchent.
        drawText(text, topLeft = Offset(w * 0.09f, size.height * 0.235f - text.size.height / 2f))
        drawSymbol(symbol, ink, Offset(w * 0.10f, size.height * 0.42f), w * 0.24f)
        drawSymbol(symbol, ink, Offset(w * 0.37f, size.height * 0.53f), w * 0.56f)
        drawRoundRect(border ?: Color(0x33302050), cornerRadius = r, style = Stroke(if (border != null) w * .045f else w * .012f))
    }
}

/** Dos de carte : deux anneaux croisés, un par joueur. */
@Composable
fun CardBack(modifier: Modifier = Modifier, border: Color? = null) = Canvas(modifier) {
    val w = size.width
    val r = CornerRadius(w * 0.13f)
    cardShadow(r)
    drawRoundRect(Color(0xFFFFF8EE), cornerRadius = r)
    val m = w * 0.07f
    val inner = Size(w - 2 * m, size.height - 2 * m)
    drawRoundRect(
        Brush.linearGradient(listOf(Color(0xFFFF8F5E), Color(0xFFE2474C), Color(0xFFA92245)), Offset.Zero, Offset(w, size.height)),
        Offset(m, m), inner, CornerRadius(w * 0.09f),
    )
    drawRoundRect(Color(0x88FFECD6), Offset(m * 1.5f, m * 1.5f), Size(inner.width - m, inner.height - m), CornerRadius(w * 0.07f), Stroke(w * .015f))
    val radius = w * 0.20f
    drawCircle(Color(0x99FFE7CF), radius, center.copy(x = center.x - radius * 0.5f), style = Stroke(w * 0.045f))
    drawCircle(Color(0x99FFE7CF), radius, center.copy(x = center.x + radius * 0.5f), style = Stroke(w * 0.045f))
    if (border != null) drawRoundRect(border, cornerRadius = r, style = Stroke(w * .05f))
}

/** Ombre douce, moins coûteuse qu'une vraie ombre pour une vingtaine de cartes animées. */
private fun DrawScope.cardShadow(r: CornerRadius) {
    val step = size.width * .022f
    for (i in 3 downTo 1) {
        drawRoundRect(
            Color.Black.copy(alpha = .11f), Offset(-step * i, step * (1.2f - i * .4f)),
            Size(size.width + step * i * 1.4f, size.height + step * i * 1.2f), CornerRadius(r.x + step * i),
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
            circle(0.5f, 0.24f, 0.21f)
            circle(0.25f, 0.57f, 0.21f)
            circle(0.75f, 0.57f, 0.21f)
            circle(0.5f, 0.48f, 0.13f)
            stem()
        }
    }
}
