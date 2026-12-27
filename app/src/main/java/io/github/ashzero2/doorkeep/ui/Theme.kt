package io.github.ashzero2.doorkeep.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.ashzero2.doorkeep.R

@OptIn(ExperimentalTextApi::class)
private fun family(file: Int, vararg weights: Int) = FontFamily(weights.map {
    Font(file, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

private val Heading = family(R.font.familjen_grotesk, 500, 600)
private val Body = family(R.font.atkinson_hyperlegible_next, 400, 600)

private fun heading(size: Int) = TextStyle(fontFamily = Heading, fontWeight = FontWeight.SemiBold,
    fontSize = size.sp, lineHeight = 1.08.em, letterSpacing = (-0.02).em, lineBreak = LineBreak.Heading)

private fun body(size: Int, weight: Int = 400) = TextStyle(fontFamily = Body, fontWeight = FontWeight(weight),
    fontSize = size.sp, lineHeight = 1.45.em)

private val type = Typography(
    displayLarge = heading(68), displaySmall = heading(48),
    headlineLarge = heading(36), headlineMedium = heading(34), headlineSmall = heading(22),
    bodyLarge = body(19), bodyMedium = body(17), bodySmall = body(16),
    titleMedium = body(19, 600), titleSmall = body(16, 600), labelLarge = body(19, 600), labelMedium = body(17, 600),
)

@Composable
fun ScreenTheme(content: @Composable () -> Unit) {
    val ink = colorResource(R.color.ink)
    val ground = colorResource(R.color.ground)
    val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = ink, onPrimary = ground,
            background = ground, onBackground = ink,
            surface = ground, onSurface = ink, onSurfaceVariant = colorResource(R.color.soft),
            surfaceContainer = colorResource(R.color.surface), outline = ink,
            outlineVariant = colorResource(R.color.line),
            // The time picker uses these.
            surfaceContainerHighest = colorResource(R.color.surface),
            primaryContainer = colorResource(R.color.time), onPrimaryContainer = ground,
            tertiaryContainer = colorResource(R.color.time), onTertiaryContainer = ground,
        ),
        typography = type, content = content,
    )
}
