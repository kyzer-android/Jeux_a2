package com.kyzer.jeuxa2.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyzer.jeuxa2.R

// ---------------------------------------------------------------- Couleurs et textes

object Palette {
    val Fond = Color(0xFF0E2A47)
    val Panneau = Color(0xEB123A5E)
    val Bord = Color(0x669FD0FF)
    val Discret = Color(0xFFCFE3F5)
    val Or = Color(0xFFFFC04A)
    val OrClair = Color(0xFFFFD98A)
    val Encre = Color(0xFF1C1A26)
    val Rouge = Color(0xFFD81F3C)
    val Alerte = Color(0xFFFF9C8A)
    val Vert = Color(0xFF3FE0A8)

    /** Une teinte par combinaison dans la main. */
    val Combinaisons = listOf(Color(0xFF1FE6FF), Color(0xFFB678FF), Color(0xFF45F5A0))
}

val Outfit = FontFamily(Font(R.font.outfit_600, FontWeight.SemiBold), Font(R.font.outfit_800, FontWeight.ExtraBold))
val Oswald = FontFamily(Font(R.font.oswald_700, FontWeight.Bold))

val Rond = FontFamily(Font(R.font.fredoka_700, FontWeight.Bold))

private fun text(size: Int, line: Int, bold: Boolean = false) = TextStyle(
    fontFamily = Outfit, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp,
)

@Composable
fun JeuxTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Palette.Or, onPrimary = Palette.Encre, background = Palette.Fond, onBackground = Color.White,
        surface = Color(0xFF123A5E), onSurface = Color.White, surfaceContainerHigh = Color(0xFF17456E),
        onSurfaceVariant = Palette.Discret, outline = Palette.Discret, error = Palette.Alerte,
    ),
    typography = Typography(
        displaySmall = text(34, 40, true), headlineMedium = text(26, 31, true), headlineSmall = text(22, 27, true), titleLarge = text(20, 25, true),
        bodyLarge = text(16, 22), bodyMedium = text(14, 19), labelLarge = text(16, 20, true), bodySmall = text(13, 17), labelSmall = text(12, 16),
    ),
    content = content,
)

// ---------------------------------------------------------------- Scène de jeu

/** Taille de référence de la table : tous les éléments y sont placés en dp, puis mis à l'échelle de l'écran. */
const val STAGE_W = 844
const val STAGE_H = 390

/** Le décor est plus grand que la scène, pour couvrir aussi les tablettes. */
private const val SCENE_W = 1000f
private const val SCENE_H = 620f

/** Affiche le décor plein écran et, au centre, une scène de 844 x 390 agrandie pour remplir l'écran. */
@Composable
fun Stage(veil: Brush? = null, veilAlpha: () -> Float = { 1f }, content: @Composable BoxScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val scale = minOf(constraints.maxWidth / STAGE_W.toFloat(), constraints.maxHeight / STAGE_H.toFloat())
    val scene = painterResource(R.drawable.table)
    Canvas(Modifier.fillMaxSize()) {
        val k = maxOf(scale, size.width / SCENE_W, size.height / SCENE_H)
        val s = Size(SCENE_W * k, SCENE_H * k)
        translate((size.width - s.width) / 2, (size.height - s.height) / 2) { with(scene) { draw(s) } }
        veil?.let { drawRect(it, alpha = veilAlpha()) }
    }
    StageLayer(content)
}

/** La scène seule, sans décor : pour poser quelque chose par-dessus une table, aux mêmes coordonnées. */
@Composable
fun StageLayer(content: @Composable BoxScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val scale = minOf(constraints.maxWidth / STAGE_W.toFloat(), constraints.maxHeight / STAGE_H.toFloat())
    CompositionLocalProvider(LocalDensity provides Density(scale, 1f)) {
        Box(Modifier.align(Alignment.Center).requiredSize(STAGE_W.dp, STAGE_H.dp), content = content)
    }
}

// ---------------------------------------------------------------- Boutons et avatars

enum class Tone(val top: Color, val middle: Color, val bottom: Color, val edge: Color, val ink: Color) {
    OR(Color(0xFFFFE08A), Color(0xFFFFB52E), Color(0xFFF0901A), Color(0xFF8F4A08), Color(0xFF2B1500)),
    ROUGE(Color(0xFFF0626C), Color(0xFFC92A4C), Color(0xFF9C1C40), Color(0xFF560D24), Color.White),
    BLEU(Color(0xFF5AA9EE), Color(0xFF2A74BE), Color(0xFF1C5796), Color(0xFF0C2F57), Color.White),
    INACTIF(Color(0xFF50687F), Color(0xFF435A70), Color(0xFF3A4F64), Color(0xFF1D2C3B), Color(0xFFC6D3DF)),
}

/** Bouton en relief, qui s'enfonce quand on appuie. */
@Composable
fun GameButton(
    label: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.OR,
    detail: String? = null,
    enabled: Boolean = true,
    minHeight: Dp = 54.dp,
    fontSize: TextUnit = 17.sp,
    padding: Dp = 16.dp,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val t = if (enabled) tone else Tone.INACTIF
    val sink = if (pressed) 4.dp else 0.dp
    Box(
        modifier.defaultMinSize(minHeight = minHeight)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .drawBehind {
                val relief = 5.dp.toPx()
                val r = CornerRadius(minOf(16.dp.toPx(), size.height / 2.4f))
                val face = Size(size.width, size.height - relief)
                drawRoundRect(t.edge, Offset(0f, relief), face, r)
                val y = sink.toPx()
                drawRoundRect(Brush.verticalGradient(listOf(t.top, t.middle, t.bottom), y, y + face.height), Offset(0f, y), face, r)
                // Liseré de lumière sur le bord, plutôt qu'un reflet rectangulaire.
                val edge = 1.5.dp.toPx()
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = if (enabled) .75f else .25f), Color.Transparent), y, y + face.height * .7f),
                    Offset(edge, y + edge), Size(face.width - 2 * edge, face.height - 2 * edge), r, style = Stroke(edge),
                )
            }
            .padding(start = padding, end = padding, top = 6.dp, bottom = 11.dp),
        contentAlignment = if (detail == null) Alignment.Center else Alignment.CenterStart,
    ) {
        Column(Modifier.offset(y = sink)) {
            Text(
                label, color = t.ink, fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = fontSize, lineHeight = fontSize * 1.2f,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (detail == null) TextAlign.Center else TextAlign.Start,
            )
            detail?.let { Text(it, color = t.ink, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** Couleurs des grandes actions de la table. */
enum class Glow(val light: Color, val main: Color, val deep: Color, val edge: Color) {
    FEU(Color(0xFFFFD34D), Color(0xFFFF7A1A), Color(0xFFE0342B), Color(0xFF7A1410)),
    EMERAUDE(Color(0xFF7CFFB2), Color(0xFF14C97C), Color(0xFF068A68), Color(0xFF034A3C)),
    ROSE(Color(0xFFFF9AC4), Color(0xFFF23A83), Color(0xFFB5145F), Color(0xFF5E0733)),
    AZUR(Color(0xFF8FE3FF), Color(0xFF1E9BFF), Color(0xFF1557D6), Color(0xFF0A2C78)),
}

/** Grande action de la table : halo qui respire, reflet qui passe, texte rond cerclé. */
@Composable
fun ActionButton(
    label: String, glow: Glow, modifier: Modifier = Modifier, detail: String? = null, enabled: Boolean = true,
    /** Taille des textes, pour qu'un mot long tienne ; null pour la taille habituelle. */
    labelSize: Float? = null, detailSize: Float = 13f, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val time = rememberInfiniteTransition(label = "action")
    val breath by time.animateFloat(.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "halo")
    val shine by time.animateFloat(-.6f, 2.6f, infiniteRepeatable(tween(2_600, easing = LinearEasing)), label = "reflet")
    val sink = if (pressed) 4.dp else 0.dp
    Box(
        modifier.defaultMinSize(minHeight = 62.dp).graphicsLayer { alpha = if (enabled) 1f else .45f }
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .drawBehind {
                val relief = 6.dp.toPx()
                val y = sink.toPx()
                val face = Size(size.width, size.height - relief)
                val r = CornerRadius(face.height / 2)
                if (enabled) for (i in 1..5) {
                    val g = i * 2.4.dp.toPx()
                    drawRoundRect(glow.light.copy(alpha = .11f * breath), Offset(-g, -g), Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(r.x + g))
                }
                drawRoundRect(glow.edge, Offset(0f, relief), face, r)
                drawRoundRect(Brush.verticalGradient(listOf(glow.light, glow.main, glow.deep), y, y + face.height), Offset(0f, y), face, r)
                val shape = Path().apply { addRoundRect(RoundRect(0f, y, face.width, y + face.height, r)) }
                clipPath(shape) {
                    // Bombé brillant sur la moitié haute, puis reflet oblique qui traverse le bouton.
                    drawOval(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = .62f), Color.White.copy(alpha = .06f)), y, y + face.height * .52f),
                        Offset(face.width * .05f, y - face.height * .32f), Size(face.width * .9f, face.height * .84f),
                    )
                    if (enabled) {
                        val x = face.width * shine
                        val w = face.width * .22f
                        drawRect(
                            Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .55f), Color.Transparent), Offset(x - w, y), Offset(x + w, y + face.height * .6f)),
                            Offset(0f, y), face,
                        )
                    }
                }
                val edge = 2.dp.toPx()
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White, glow.light.copy(alpha = .4f)), y, y + face.height),
                    Offset(edge / 2, y + edge / 2), Size(face.width - edge, face.height - edge), r, style = Stroke(edge),
                )
            }.padding(bottom = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.offset(y = sink), horizontalAlignment = Alignment.CenterHorizontally) {
            PointsText(label, labelSize ?: if (detail == null) 22f else 20f, outline = glow.edge)
            detail?.let { PointsText(it, detailSize, outline = glow.edge) }
        }
    }
}

/** Personnages proposés aux joueurs. Le robot est réservé au bot. */
val Avatars = linkedMapOf(
    "renard" to R.drawable.avatar_renard, "hibou" to R.drawable.avatar_hibou, "chat" to R.drawable.avatar_chat,
    "panda" to R.drawable.avatar_panda, "lapin" to R.drawable.avatar_lapin, "ours" to R.drawable.avatar_ours,
    "grenouille" to R.drawable.avatar_grenouille, "koala" to R.drawable.avatar_koala,
)

private val Laiton = Brush.linearGradient(listOf(Color(0xFFFFE9B5), Color(0xFFB2772C), Color(0xFFFFD98C)))

@Composable
fun AvatarImage(id: String, size: Dp, modifier: Modifier = Modifier, active: Boolean = false, label: String? = null) = Image(
    painterResource(if (id == "robot") R.drawable.avatar_robot else Avatars[id] ?: R.drawable.avatar_renard),
    contentDescription = label,
    modifier.size(size)
        .shadow(if (active) 14.dp else 6.dp, CircleShape, ambientColor = if (active) Palette.Or else Color.Black, spotColor = if (active) Palette.Or else Color.Black)
        .border(size * .055f, Laiton, CircleShape).padding(size * .045f).clip(CircleShape),
)

/** Nombre de points : chiffres ronds et blancs, cerclés de bleu nuit, avec un relief. */
@Composable
fun PointsText(text: String, size: Float, modifier: Modifier = Modifier, color: Color = Color.White, outline: Color = Color(0xFF0A2C5C)) {
    val base = TextStyle(fontFamily = Rond, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size * 1.1f).sp)
    val ring = with(LocalDensity.current) { (size * .20f).sp.toPx() }
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(ring, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    Box(modifier, contentAlignment = Alignment.Center) {
        // Le même texte trois fois : le relief, le cerclage, puis le chiffre.
        Text(text, Modifier.offset(y = (size * .07f).dp).clearAndSetSemantics { }, style = base.copy(color = Color(0xFF051B3B), drawStyle = stroke), maxLines = 1, softWrap = false)
        Text(text, Modifier.clearAndSetSemantics { }, style = base.copy(color = outline, drawStyle = stroke), maxLines = 1, softWrap = false)
        Text(text, style = base.copy(color = color), maxLines = 1, softWrap = false)
    }
}
