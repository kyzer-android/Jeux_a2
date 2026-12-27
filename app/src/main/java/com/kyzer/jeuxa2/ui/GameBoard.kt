package com.kyzer.jeuxa2.ui

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.kyzer.jeuxa2.AppViewModel
import com.kyzer.jeuxa2.R
import com.kyzer.jeuxa2.net.SessionState
import com.kyzer.jeuxa2.scene.Arrival
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Décor fixe de chaque jeu, choisi pour aller avec les couleurs de son plateau. */
private fun landscapeOf(gameId: String) = when (gameId) {
    "gin-rami" -> R.drawable.decor_grece
    "ramicube" -> R.drawable.decor_iles
    "awale" -> R.drawable.decor_savane
    "othello" -> R.drawable.decor_cerisiers
    "backgammon" -> R.drawable.decor_lavande
    "jaipur" -> R.drawable.decor_desert
    "skip-bo" -> R.drawable.decor_plage
    "phase-10" -> R.drawable.decor_aurore
    else -> R.drawable.decor_automne
}

/** Plateau en 3D de chaque jeu ; null pour le Ramicube, dessiné par [RamiBoard]. */
private fun boardOf(gameId: String) = when (gameId) {
    "ramicube" -> null
    "awale" -> R.drawable.plateau_awale
    "othello" -> R.drawable.plateau_othello
    "backgammon" -> R.drawable.plateau_backgammon
    "jaipur" -> R.drawable.plateau_jaipur
    "skip-bo" -> R.drawable.plateau_skipbo
    "phase-10" -> R.drawable.plateau_phase10
    "cribbage" -> R.drawable.plateau_cribbage
    else -> R.drawable.plateau_ginrami
}

/** Vrai pendant que les éléments de la table se mettent en place, juste après l'arrivée du plateau. */
private val LocalFresh = compositionLocalOf { false }

/** Fait glisser cet élément depuis le bord ([dx], [dy] en dp), une seule fois, quand le plateau vient d'arriver. */
fun Modifier.enters(dx: Float = 0f, dy: Float = 0f): Modifier = composed {
    val fresh = LocalFresh.current
    val x = remember { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(Unit) { x.animateTo(1f, tween(450)) }
    if (x.value >= 1f) Modifier else Modifier.graphicsLayer {
        alpha = x.value
        translationX = dx * density * (1 - x.value)
        translationY = dy * density * (1 - x.value)
    }
}

/**
 * Le décor et le plateau, communs à tous les jeux, puis la table elle-même ([content]).
 * Au début d'une partie, le plateau arrive d'une façon tirée au hasard ; la table n'apparaît qu'une fois celui-ci posé,
 * ce qui lance alors seulement la distribution. [over] reste affiché d'une partie à la suivante.
 */
@Composable
fun GameBoard(s: SessionState.Playing, vm: AppViewModel, over: @Composable () -> Unit, content: @Composable () -> Unit) {
    val match = s.view.optString("match")
    val arrival = remember(match) { vm.arrivalFor(match) }
    val time = remember(match) { Animatable(if (arrival == null) END else 0f) }
    val curtain = remember { Animatable(if (arrival == null) 0f else 1f) }
    var seen by remember { mutableStateOf(arrival == null) }
    val ready by remember(match) { derivedStateOf { arrival == null || time.value >= arrival.readyAt } }
    val fresh by remember(match) { derivedStateOf { arrival != null && time.value < arrival.endAt } }
    val landscape by rememberUpdatedState(LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE)

    LaunchedEffect(match) {
        if (arrival == null) return@LaunchedEffect
        // On attend la fin de la rotation du téléphone, sinon le mouvement se perd.
        while (!landscape) delay(30)
        time.animateTo(arrival.endAt.toFloat(), tween(arrival.endAt, easing = LinearEasing))
    }
    LaunchedEffect(Unit) {
        while (!landscape) delay(30)
        curtain.animateTo(0f, tween(450))
    }
    LaunchedEffect(ready) { if (ready) seen = true }

    fun pose() = arrival?.pose(time.value) ?: Arrival.Pose()

    Image(
        painterResource(landscapeOf(s.gameId)), null,
        Modifier.fillMaxSize().graphicsLayer {
            // Le décor recule très légèrement au début. Il déborde toujours un peu : la secousse ne découvre pas ses bords.
            val near = 1.03f + .07f * (1 - (time.value / 1_400f).coerceIn(0f, 1f)).let { it * it }
            scaleX = near
            scaleY = near
            translationY = pose().shake * density
        },
        contentScale = ContentScale.Crop,
    )
    StageLayer {
        Canvas(Modifier.fillMaxSize()) { pose().let { groundShadow(it.shadow, it.spread) } }
        Box(
            Modifier.align(Alignment.Center).requiredSize(1000.dp, 620.dp).graphicsLayer {
                val p = pose()
                transformOrigin = if (p.tilt != 0f) TransformOrigin(.5f, .74f) else TransformOrigin.Center
                scaleX = p.scale
                scaleY = p.scale * p.squash
                translationY = (p.dy + p.shake) * density
                rotationZ = p.turn
                rotationX = p.tilt
                cameraDistance = 14 * density
                alpha = p.alpha
                // Le reflet ne doit toucher que le plateau, pas son contour transparent.
                compositingStrategy = if (arrival?.shine(time.value) != null) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }.drawWithContent {
                drawContent()
                arrival?.shine(time.value)?.let { shine(it) }
            },
            contentAlignment = Alignment.Center,
        ) {
            val board = boardOf(s.gameId)
            if (board == null) RamiBoard(Modifier.requiredSize(STAGE_W.dp, STAGE_H.dp))
            else Image(painterResource(board), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
        if (fresh) Canvas(Modifier.fillMaxSize()) { dust(pose().dust) }
    }
    if (ready) CompositionLocalProvider(LocalFresh provides fresh, content = content)
    if (seen) over()
    if (curtain.value > 0f) Canvas(Modifier.fillMaxSize()) { drawRect(Color(0xFF08182C), alpha = curtain.value) }
}

/** Après la dernière image de n'importe quelle arrivée. */
private const val END = 1e6f

/** Ombre du plateau sur le sol. */
private fun DrawScope.groundShadow(force: Float, spread: Float) {
    if (force <= 0f) return
    val u = density
    translate(422 * u, 330 * u) {
        scale(4.3f * spread, .95f * spread, pivot = Offset.Zero) {
            val r = 100 * u
            val ink = Color(0xFF050F23)
            drawCircle(
                Brush.radialGradient(0f to ink.copy(alpha = .42f * force), .7f to ink.copy(alpha = .25f * force), 1f to Color.Transparent, center = Offset.Zero, radius = r),
                radius = r, center = Offset.Zero,
            )
        }
    }
}

/** Reflet doré qui balaie le plateau. */
private fun DrawScope.shine(part: Float) {
    val x = (-.25f + 1.5f * part) * size.width
    val half = size.width * .13f
    val gold = Color(0xFFFFF0C8)
    drawRect(
        Brush.linearGradient(listOf(gold.copy(alpha = 0f), gold.copy(alpha = .42f), gold.copy(alpha = 0f)), Offset(x - half, 0f), Offset(x + half, size.height * .25f)),
        blendMode = BlendMode.SrcAtop,
    )
}

/** Poussière soulevée quand le plateau tombe. */
private fun DrawScope.dust(part: Float) {
    if (part <= 0f || part >= 1f) return
    val u = density
    val p = 1 - (1 - part) * (1 - part) * (1 - part)
    for (i in 0 until 26) {
        val a = i / 26f * Arrival.FULL_CIRCLE + .2f
        val far = 1 + .34f * p * (1 + .4f * sin(i * 7.3f))
        val at = Offset((422 + cos(a) * 345 * far) * u, (228 + sin(a) * 172 * far) * u)
        val r = (9 + 11 * abs(sin(i * 3.1f))) * (.5f + p) * u
        val white = Color(0xFFFFFAF0)
        drawCircle(Brush.radialGradient(listOf(white.copy(alpha = .8f * (1 - p)), white.copy(alpha = 0f)), at, r), r, at)
    }
}
