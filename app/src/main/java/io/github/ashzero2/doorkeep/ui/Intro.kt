package io.github.ashzero2.doorkeep.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.appLabel
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs

/** The first thing anyone sees: what the app does, before it asks for anything. */
@Composable
fun Intro(next: () -> Unit) = Page(bottom = {
    Soft(stringResource(R.string.welcome_promise), Modifier.fillMaxWidth().padding(bottom = 8.dp), MaterialTheme.typography.bodySmall)
    MainButton(stringResource(R.string.intro_start), next)
}) {
    KeeperArt(Keeper.ASKING, roomForKeeper(), Modifier.align(Alignment.CenterHorizontally))
    Title(stringResource(R.string.intro_title), Modifier.padding(top = 20.dp), MaterialTheme.typography.headlineLarge)
    Soft(stringResource(R.string.intro_body), Modifier.padding(top = 12.dp), MaterialTheme.typography.bodyLarge)
}

/** Half-hour steps are as fine as a guess gets. */
const val MOST_GUESSED = 24

@Composable
fun Guess(half: Int, change: (Int) -> Unit, back: () -> Unit, next: () -> Unit) = Page(back, bottom = {
    MainButton(stringResource(R.string.guess_check), next)
}) {
    Title(stringResource(R.string.guess_title))
    Soft(stringResource(R.string.guess_body), Modifier.padding(top = 12.dp))
    val text = duration(half * 30)
    Text(text, Modifier.padding(top = if (isCompact()) 24.dp else 64.dp).align(Alignment.CenterHorizontally),
        MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.displayLarge)
    Soft(stringResource(R.string.guess_unit), Modifier.align(Alignment.CenterHorizontally))
    val label = stringResource(R.string.guess_title)
    Slider(half.toFloat(), { change(it.toInt()) }, Modifier.padding(top = 24.dp).semantics { contentDescription = label },
        valueRange = 1f..MOST_GUESSED.toFloat(), steps = MOST_GUESSED - 2,
        colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            inactiveTrackColor = colorResource(R.color.surface)))
}

/** The guess beside the truth. [average] is null while loading and empty when the phone remembers nothing. */
@Composable
fun Reveal(guess: Int, average: Map<String, Long>?, back: () -> Unit, next: () -> Unit) {
    if (average == null) return Page { }
    val real = (average.values.sum() / 60_000).toInt()
    if (real < 1) return Page(back, bottom = { MainButton(stringResource(R.string.next), next) }) {
        Title(stringResource(R.string.reveal_none))
        Soft(stringResource(R.string.reveal_none_body), Modifier.padding(top = 12.dp))
        KeeperArt(Keeper.CURIOUS, roomForKeeper(), Modifier.align(Alignment.CenterHorizontally).padding(top = 32.dp))
    }
    val context = LocalContext.current
    Page(back, bottom = { MainButton(stringResource(R.string.reveal_next), next) }) {
        Title(stringResource(R.string.reveal_title, duration(real)), style = MaterialTheme.typography.headlineLarge)
        val gap = real - guess
        Soft(when {
            abs(gap) < 15 -> stringResource(R.string.reveal_right)
            gap > 0 -> stringResource(R.string.reveal_more, duration(gap))
            else -> stringResource(R.string.reveal_less, duration(-gap))
        }, Modifier.padding(top = 12.dp), MaterialTheme.typography.bodyLarge)

        // The real bar grows past the guess: the one moment here that moves.
        val grown = remember { Animatable(0f) }
        LaunchedEffect(Unit) { grown.animateTo(1f, tween(900, 250)) }
        val most = maxOf(guess, real).toFloat()
        Bar(stringResource(R.string.reveal_guess), duration(guess), guess / most, colorResource(R.color.surface), Modifier.padding(top = 28.dp))
        Bar(stringResource(R.string.reveal_real), duration(real), real / most * grown.value, colorResource(R.color.open), Modifier.padding(top = 12.dp))

        val days = (real * 365L / 1440).toInt()
        if (days > 0) Text(pluralStringResource(R.plurals.reveal_year, days, days), Modifier.padding(top = 24.dp),
            MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
        Section(stringResource(R.string.reveal_top), Modifier.padding(top = 28.dp, bottom = 4.dp))
        average.entries.filter { it.value >= 60_000 }.sortedByDescending { it.value }.take(4).forEach { (pkg, ms) ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 52.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                AppIcon(pkg)
                Text(remember(pkg) { appLabel(context, pkg) }, Modifier.weight(1f), MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
                Text(duration((ms / 60_000).toInt()), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Soft(stringResource(R.string.reveal_source), Modifier.padding(top = 12.dp), MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Bar(label: String, value: String, part: Float, color: Color, modifier: Modifier) =
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Soft(label)
            Text(value, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
        }
        Box(Modifier.padding(top = 4.dp).fillMaxWidth(part.coerceIn(0.01f, 1f)).height(24.dp).background(color, RoundedCornerShape(8.dp)))
    }

/** Asked during setup because the notice before time is up needs it. */
@Composable
fun AskNotices(allow: () -> Unit, notNow: () -> Unit) = Page(bottom = {
    MainButton(stringResource(R.string.note_allow_notifications), allow)
    QuietButton(stringResource(R.string.not_now), onClick = notNow)
}) {
    KeeperArt(Keeper.CURIOUS, roomForKeeper(), Modifier.align(Alignment.CenterHorizontally))
    Title(stringResource(R.string.notices_title), Modifier.padding(top = 24.dp))
    Soft(stringResource(R.string.notices_body), Modifier.padding(top = 12.dp), MaterialTheme.typography.bodyLarge)
}
