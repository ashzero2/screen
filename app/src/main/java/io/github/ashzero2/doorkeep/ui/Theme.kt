package io.github.ashzero2.doorkeep.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
private fun family(file: Int, vararg weights: Int) =
    FontFamily(
        weights.map {
            Font(
                file,
                FontWeight(it),
                variationSettings = FontVariation.Settings(FontVariation.weight(it)),
            )
        }
    )

private val Heading = family(R.font.familjen_grotesk, 500, 600)
private val Body = family(R.font.atkinson_hyperlegible_next, 400, 600)

private fun heading(size: Int) =
    TextStyle(
        fontFamily = Heading,
        fontWeight = FontWeight.SemiBold,
        fontSize = size.sp,
        lineHeight = 1.08.em,
        letterSpacing = (-0.02).em,
        lineBreak = LineBreak.Heading,
    )

private fun body(size: Int, weight: Int = 400) =
    TextStyle(
        fontFamily = Body,
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = 1.45.em,
    )

private val type =
    Typography(
        displayLarge = heading(68),
        displaySmall = heading(48),
        headlineLarge = heading(36),
        headlineMedium = heading(34),
        headlineSmall = heading(22),
        bodyLarge = body(19),
        bodyMedium = body(17),
        bodySmall = body(16),
        titleMedium = body(19, 600),
        titleSmall = body(16, 600),
        labelLarge = body(19, 600),
        labelMedium = body(17, 600),
    )

/** The wallpaper's version of each of the app's colours. Android supplies them from version 12. */
@RequiresApi(31)
private fun fromWallpaper(id: Int, dark: Boolean) =
    when (id) {
        R.color.ink ->
            if (dark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900
        R.color.ground ->
            if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_10
        R.color.soft ->
            if (dark) android.R.color.system_neutral2_200 else android.R.color.system_neutral2_700
        R.color.surface ->
            if (dark) android.R.color.system_neutral2_800 else android.R.color.system_accent1_50
        R.color.line ->
            if (dark) android.R.color.system_neutral2_700 else android.R.color.system_neutral2_100
        R.color.time ->
            if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
        R.color.track ->
            if (dark) android.R.color.system_accent1_700 else android.R.color.system_accent1_100
        R.color.header ->
            if (dark) android.R.color.system_accent1_800 else android.R.color.system_accent1_700
        R.color.header_soft -> android.R.color.system_accent1_100
        R.color.header_line -> android.R.color.system_accent1_400
        else -> id // amber and white stay as they are
    }

/** One of the app's colours, by its name in colors.xml. The screens and the door both ask here. */
fun Context.tint(id: Int, wallpaper: Boolean): Int =
    getColor(
        if (wallpaper && Build.VERSION.SDK_INT >= 31)
            fromWallpaper(
                id,
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES,
            )
        else id
    )

private val LocalWallpaper = staticCompositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun tint(id: Int): Color {
    LocalConfiguration.current // so a change of theme is noticed
    return Color(LocalContext.current.tint(id, LocalWallpaper.current))
}

@Composable
fun ScreenTheme(wallpaper: Boolean = false, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalWallpaper provides wallpaper) {
        val ink = tint(R.color.ink)
        val ground = tint(R.color.ground)
        val surface = tint(R.color.surface)
        val soft = tint(R.color.soft)
        val time = tint(R.color.time)
        val track = tint(R.color.track)
        val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
        MaterialTheme(
            colorScheme =
                base.copy(
                    primary = time,
                    onPrimary = ground,
                    primaryContainer = track,
                    onPrimaryContainer = ink,
                    secondaryContainer = track,
                    onSecondaryContainer = ink,
                    tertiaryContainer = track,
                    onTertiaryContainer = ink,
                    background = ground,
                    onBackground = ink,
                    surface = ground,
                    onSurface = ink,
                    onSurfaceVariant = soft,
                    surfaceContainerLow = surface,
                    surfaceContainer = surface,
                    surfaceContainerHigh = surface,
                    surfaceContainerHighest = surface,
                    outline = soft,
                    outlineVariant = tint(R.color.line),
                    inverseSurface = ink,
                    inverseOnSurface = ground,
                ),
            typography = type,
            content = content,
        )
    }
