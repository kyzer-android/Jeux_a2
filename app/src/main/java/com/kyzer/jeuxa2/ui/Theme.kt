package com.kyzer.jeuxa2.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Toutes les couleurs de l'app. */
object Palette {
    val Fond = Color(0xFF241A2E)
    val Tapis = Color(0xFF33253F)
    val Relief = Color(0xFF47345A)
    val Creme = Color(0xFFFBF3E4)
    val Discret = Color(0xFFC3B2CE)
    val Safran = Color(0xFFF2B84B)
    val Rouge = Color(0xFFC93A2D)
    val Encre = Color(0xFF241F2C)
    val Alerte = Color(0xFFFF9C8A)

    /** Une teinte par combinaison dans la main. */
    val Combinaisons = listOf(Color(0xFF3FA796), Color(0xFF8E6BD1), Color(0xFFD97B29))
}

private val Scheme = darkColorScheme(
    primary = Palette.Safran,
    onPrimary = Palette.Encre,
    background = Palette.Fond,
    onBackground = Palette.Creme,
    surface = Palette.Tapis,
    onSurface = Palette.Creme,
    surfaceVariant = Palette.Relief,
    onSurfaceVariant = Palette.Discret,
    surfaceContainerHigh = Palette.Tapis,
    outline = Palette.Discret,
    error = Palette.Alerte,
)

private val Serif = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)

private val Type = Typography(
    displaySmall = Serif.copy(fontSize = 38.sp, lineHeight = 42.sp),
    headlineMedium = Serif.copy(fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = Serif.copy(fontSize = 20.sp, lineHeight = 26.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun JeuxTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)

private val ButtonShape = RoundedCornerShape(12.dp)
private val ButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick, modifier.heightIn(min = 50.dp), enabled, ButtonShape, contentPadding = ButtonPadding,
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = Palette.Relief.copy(alpha = 0.6f),
            disabledContentColor = Palette.Discret.copy(alpha = 0.7f),
        ),
    ) { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }

@Composable
fun SecondButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(
        onClick, modifier.heightIn(min = 50.dp), enabled, ButtonShape, contentPadding = ButtonPadding,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Creme),
        border = BorderStroke(1.dp, Palette.Discret.copy(alpha = if (enabled) 0.6f else 0.25f)),
    ) { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
