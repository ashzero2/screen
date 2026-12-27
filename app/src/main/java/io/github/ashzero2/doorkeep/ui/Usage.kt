package io.github.ashzero2.doorkeep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.AppTime
import io.github.ashzero2.doorkeep.DayUse
import io.github.ashzero2.doorkeep.averageDay
import io.github.ashzero2.doorkeep.durationText
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.core.*
import java.time.format.TextStyle

/** [times] is null while loading. An empty list also covers a phone that could not answer. */
@Composable
fun UsageScreen(state: State, now: Now, times: List<AppTime>?, week: List<DayUse>?, access: Boolean, fix: () -> Unit, nav: @Composable () -> Unit) {
    val limits = state.limitsOn(now.local.toLocalDate())
    val left = state.leftToday(now)
    val asked = left + state.opensToday(now)
    // A few seconds in an app is noise, unless it is one the user watches.
    val shown = times.orEmpty().filter { it.millis >= 60_000 || it.pkg in limits }
    val empty = times != null && shown.isEmpty() && asked == 0
    Page(nav = nav, bottom = {
        if (!access) MainButton(stringResource(R.string.open_settings), fix)
        Soft(stringResource(R.string.usage_private), Modifier.fillMaxWidth(), MaterialTheme.typography.bodySmall)
    }) {
        Title(when {
            !access -> stringResource(R.string.usage_off)
            empty -> stringResource(R.string.usage_empty)
            left > 0 -> pluralStringResource(R.plurals.usage_left, left, left)
            else -> stringResource(R.string.usage_today)
        }, Modifier.padding(top = 16.dp))
        when {
            !access -> Soft(stringResource(R.string.usage_off_body), Modifier.padding(top = 12.dp))
            empty -> {
                Soft(stringResource(R.string.usage_empty_body), Modifier.padding(top = 12.dp))
                KeeperArt(Keeper.ASKING, roomForKeeper(), Modifier.align(Alignment.CenterHorizontally).padding(top = 32.dp))
            }
            else -> {
                if (asked > 0) Soft(if (left > 0) pluralStringResource(R.plurals.usage_of_asked, asked, left, asked)
                    else pluralStringResource(R.plurals.usage_asked, asked, asked), Modifier.padding(top = 12.dp))
                if (week != null && averageDay(week).isNotEmpty()) Week(week)
                if (shown.isNotEmpty()) Section(stringResource(R.string.usage_time), Modifier.padding(top = 28.dp, bottom = 4.dp))
                shown.forEach { app ->
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(vertical = 6.dp),
                        Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        AppIcon(app.pkg)
                        Column(Modifier.weight(1f)) {
                            Text(app.name, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
                            limits[app.pkg]?.let {
                                if (it.daily) Soft(stringResource(R.string.usage_daily, duration(it.minutes)), style = MaterialTheme.typography.bodySmall) else
                                Soft(pluralStringResource(R.plurals.usage_opens, it.opens, state.opensUsed(app.pkg, now), it.opens), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        val minutes = (app.millis / 60_000).toInt()
                        Text(if (minutes == 0) stringResource(R.string.usage_under_minute) else duration(minutes),
                            color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** Eight days of total time as bars, today last. */
@Composable
private fun Week(week: List<DayUse>) {
    val most = week.maxOf { it.total }.coerceAtLeast(1)
    val locale = LocalConfiguration.current.locales[0]
    Section(stringResource(R.string.usage_week), Modifier.padding(top = 28.dp))
    Text(stringResource(R.string.usage_average, duration((averageDay(week).values.sum() / 60_000).toInt())), Modifier.padding(top = 2.dp, bottom = 16.dp),
        MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        week.forEachIndexed { i, day ->
            val spoken = day.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale) + ", " + duration((day.total / 60_000).toInt())
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height((96 * day.total / most).toInt().coerceAtLeast(3).dp)
                    .background(colorResource(if (i == week.lastIndex) R.color.open else R.color.closed), RoundedCornerShape(6.dp)))
                Soft(day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), Modifier.padding(top = 4.dp), MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun duration(minutes: Int) = durationText(LocalContext.current, minutes)
