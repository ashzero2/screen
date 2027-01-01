package io.github.ashzero2.doorkeep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.AppTime
import io.github.ashzero2.doorkeep.DayUse
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.appLabel
import io.github.ashzero2.doorkeep.averageDay
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.durationText
import java.time.format.TextStyle

/** [times] is null while loading. An empty list also covers a phone that could not answer. */
@Composable
fun UsageScreen(
    state: State,
    now: Now,
    times: List<AppTime>?,
    week: List<DayUse>?,
    access: Boolean,
    fix: () -> Unit,
    nav: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val limits = state.limitsOn(now.local.toLocalDate())
    val left = state.leftToday(now)
    val asked = left + state.visitsToday(now)
    // [week] is read once a day, so today's bar comes from the newer list.
    val days =
        week
            ?.takeIf { times != null && averageDay(it).isNotEmpty() }
            ?.let { w ->
                w.dropLast(1) +
                    w.last().copy(apps = times.orEmpty().associate { it.pkg to it.millis })
            }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    val day = days?.let { picked?.coerceAtMost(it.lastIndex) ?: it.lastIndex }
    val today = day == null || day == days.lastIndex
    // A few seconds in an app is noise, unless it is one the user watches.
    val shown =
        if (today) times.orEmpty().filter { it.millis >= 60_000 || it.pkg in limits }
        else
            remember(days, day) {
                days[day]
                    .apps
                    .filterValues { it >= 60_000 }
                    .map { (pkg, ms) -> AppTime(pkg, appLabel(context, pkg), ms) }
                    .sortedByDescending { it.millis }
            }
    val empty = times != null && days == null && shown.isEmpty() && asked == 0
    Page(
        nav = nav,
        bottom = {
            if (!access) MainButton(stringResource(R.string.open_settings), onClick = fix)
            Soft(
                stringResource(R.string.usage_private),
                Modifier.fillMaxWidth(),
                MaterialTheme.typography.bodySmall,
            )
        },
    ) {
        Title(
            when {
                !access -> stringResource(R.string.usage_off)
                empty -> stringResource(R.string.usage_empty)
                else -> stringResource(R.string.usage)
            }
        )
        when {
            !access -> Soft(stringResource(R.string.usage_off_body), Modifier.padding(top = 12.dp))
            empty -> {
                Soft(stringResource(R.string.usage_empty_body), Modifier.padding(top = 12.dp))
                KeeperArt(Keeper.ASKING, roomForKeeper(), Modifier.padding(top = 32.dp))
            }
            else -> {
                if (days != null) Week(days, day!!) { picked = it }
                if (shown.isNotEmpty())
                    Title(
                        if (today) stringResource(R.string.usage_time)
                        else stringResource(R.string.usage_time_day, dayName(days[day])),
                        Modifier.padding(top = 24.dp, bottom = 4.dp),
                        MaterialTheme.typography.headlineSmall,
                    )
                val most = shown.maxOfOrNull { it.millis }?.coerceAtLeast(1) ?: 1
                shown.forEach { app ->
                    val minutes = (app.millis / 60_000).toInt()
                    AppRow(
                        app.pkg,
                        app.name,
                        if (minutes == 0) stringResource(R.string.usage_under_minute)
                        else duration(minutes),
                        limits[app.pkg]
                            ?.takeIf { today }
                            ?.let {
                                if (it.daily)
                                    stringResource(R.string.usage_daily, duration(it.minutes))
                                else
                                    pluralStringResource(
                                        R.plurals.usage_opens,
                                        it.opens,
                                        state.opensUsed(app.pkg, now),
                                        it.opens,
                                    )
                            }
                            .orEmpty(),
                    ) {
                        TimeBar(app.millis / most.toFloat())
                    }
                }
                if (asked > 0 && today) {
                    Title(
                        stringResource(R.string.usage_door),
                        Modifier.padding(top = 24.dp),
                        MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        if (left > 0) pluralStringResource(R.plurals.usage_left, left, left)
                        else stringResource(R.string.usage_not_left),
                        Modifier.padding(top = 8.dp, bottom = 6.dp),
                        MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    PieceBar(left, asked)
                    Soft(
                        if (left > 0)
                            pluralStringResource(R.plurals.usage_of_asked, asked, left, asked)
                        else pluralStringResource(R.plurals.usage_asked, asked, asked),
                        Modifier.padding(top = 6.dp),
                        MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun dayName(day: DayUse) =
    day.date.dayOfWeek.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0])

/** Round heights for the chart, in minutes, so its lines land on easy numbers. */
private val TOPS = listOf(30, 60, 120, 240, 360, 480, 720, 960, 1440)

/** The past week as bars, today last. Tapping a day picks it. */
@Composable
private fun Week(week: List<DayUse>, day: Int, pick: (Int) -> Unit) {
    val top = TOPS.first { it * 60_000L >= week.maxOf { d -> d.total } || it == TOPS.last() }
    val locale = LocalConfiguration.current.locales[0]
    val line = MaterialTheme.colorScheme.outlineVariant
    val tall = 120.dp
    val small = MaterialTheme.typography.bodySmall
    val now = day == week.lastIndex
    Text(
        if (now)
            stringResource(
                R.string.usage_average,
                duration((averageDay(week).values.sum() / 60_000).toInt()),
            )
        else dayName(week[day]) + ": " + duration((week[day].total / 60_000).toInt()),
        Modifier.padding(top = 8.dp, bottom = 20.dp).semantics {
            liveRegion = LiveRegionMode.Polite
        },
        MaterialTheme.colorScheme.onBackground,
        style = MaterialTheme.typography.titleMedium,
    )
    Row(Modifier.fillMaxWidth()) {
        Row(
            Modifier.weight(1f).selectableGroup().drawBehind {
                listOf(0.dp, tall / 2, tall).forEach { y ->
                    drawLine(line, Offset(0f, y.toPx()), Offset(size.width, y.toPx()), 1.dp.toPx())
                }
            }
        ) {
            week.forEachIndexed { i, d ->
                val spoken = dayName(d) + ", " + duration((d.total / 60_000).toInt())
                Column(
                    Modifier.weight(1f)
                        .selectable(i == day, role = Role.Tab) { pick(i) }
                        .semantics { contentDescription = spoken },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(tall).padding(horizontal = 6.dp),
                        Alignment.BottomCenter,
                    ) {
                        Box(
                            Modifier.fillMaxWidth()
                                .fillMaxHeight((d.total / (top * 60_000f)).coerceIn(0.02f, 1f))
                                .background(
                                    tint(R.color.time).copy(alpha = if (i == day) 1f else 0.45f),
                                    RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                )
                        )
                    }
                    Text(
                        d.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                        Modifier.padding(top = 6.dp).clearAndSetSemantics {},
                        if (i == day) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (i == day) FontWeight.Bold else FontWeight.Normal,
                        style = small,
                    )
                }
            }
        }
        // The labels sit on their lines, so they move up by half their height.
        Box(Modifier.padding(start = 8.dp).height(tall).clearAndSetSemantics {}) {
            Soft(duration(top), Modifier.align(Alignment.TopStart).offset(y = (-11).dp), small)
            Soft(duration(top / 2), Modifier.align(Alignment.CenterStart), small)
        }
    }
}

@Composable fun duration(minutes: Int) = durationText(LocalContext.current, minutes)
