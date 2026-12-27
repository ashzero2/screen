package io.github.ashzero2.doorkeep.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.savedAWeek

private val OPENS = (1..10) + listOf(15, 20, 25, 30, 40, 50)
private val MINUTES = (1..5) + listOf(10, 15, 20, 25, 30, 45, 60)
private val DAILY = listOf(5, 10, 15, 20, 30, 45, 60, 75, 90, 105, 120, 150, 180, 240)
private val SUGGESTED = Limit(10, 5)
private const val SUGGESTED_DAILY = 30

/**
 * Sets one app's limit, during setup and later. [current] is null when the app has none yet.
 * During setup [name] is null when several apps share the choice, and [average] is their usual daily milliseconds.
 * [waits] says whether a choice would only start tomorrow; null stands for removing the limit.
 */
@Composable
fun LimitScreen(name: String?, current: Limit?, average: Map<String, Long>, waits: (Limit?) -> Boolean, back: () -> Unit, save: (Limit) -> Unit, remove: () -> Unit) {
    var daily by rememberSaveable { mutableStateOf(current?.daily == true) }
    var opens by rememberSaveable { mutableIntStateOf((current?.takeIf { !it.daily } ?: SUGGESTED).opens) }
    var minutes by rememberSaveable { mutableIntStateOf((current?.takeIf { !it.daily } ?: SUGGESTED).minutes) }
    var total by rememberSaveable { mutableIntStateOf(current?.takeIf { it.daily }?.minutes ?: SUGGESTED_DAILY) }
    val choice = if (daily) Limit(0, total) else Limit(opens, minutes)
    Page(back, bottom = {
        val saved = (savedAWeek(average, choice) / 60_000).toInt()
        val line = when {
            saved >= 30 -> stringResource(R.string.limit_saves, duration(saved / 30 * 30))
            daily -> null
            else -> stringResource(R.string.limit_total, duration(choice.mostMinutes))
        }
        if (line != null) Text(line, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
        if (current != null && choice != current && waits(choice)) Soft(stringResource(R.string.limit_waits, name.orEmpty()), Modifier.fillMaxWidth())
        Spacer(Modifier.height(2.dp))
        MainButton(stringResource(if (current == null) R.string.limit_use else R.string.save)) { save(choice) }
        if (current != null) QuietButton(stringResource(if (waits(null)) R.string.limit_remove_later else R.string.limit_remove), onClick = remove)
    }) {
        val compact = isCompact()
        val gap = if (compact) 16.dp else 40.dp
        Title(if (name == null) stringResource(R.string.limit_title_many) else stringResource(R.string.limit_title, name), style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
        if (current == null) Soft(stringResource(R.string.limit_body), Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 20.dp).background(colorResource(R.color.surface), RoundedCornerShape(18.dp)).padding(4.dp).selectableGroup()) {
            Choice(!daily, stringResource(R.string.limit_by_opens)) { daily = false }
            Choice(daily, stringResource(R.string.limit_by_day)) { daily = true }
        }
        Spacer(Modifier.height(gap))
        if (daily) Stepper(total, stringResource(R.string.minutes_a_day), R.string.fewer_minutes, R.string.more_minutes, DAILY) { total = it(total) }
        else Stepper(opens, pluralStringResource(R.plurals.opens_a_day, opens), R.string.fewer_opens, R.string.more_opens, OPENS) { opens = it(opens) }
        if (!daily) Spacer(Modifier.height(gap))
        if (!daily) Stepper(minutes, pluralStringResource(R.plurals.minutes_each, minutes), R.string.fewer_minutes, R.string.more_minutes, MINUTES) { minutes = it(minutes) }
    }
}

@Composable
private fun RowScope.Choice(on: Boolean, text: String, pick: () -> Unit) =
    Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) MaterialTheme.colorScheme.background else Color.Transparent)
        .selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 48.dp).padding(8.dp), Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }

@Composable
private fun Stepper(value: Int, unit: String, fewer: Int, more: Int, steps: List<Int>, change: ((Int) -> Int) -> Unit) {
    @Composable
    fun step(icon: Int, label: Int, next: (Int) -> Int?) {
        val enabled = next(value) != null
        // Steps from the latest value, not the drawn one, so quick taps all count.
        OutlinedIconButton({ change { next(it) ?: it } }, Modifier.size(60.dp), enabled = enabled,
            shape = RoundedCornerShape(18.dp), border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 1f else 0.3f))) {
            Icon(painterResource(icon), stringResource(label), tint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.3f))
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        step(R.drawable.ic_minus, fewer) { v -> steps.lastOrNull { it < v } }
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.displayLarge)
            Soft(unit)
        }
        step(R.drawable.ic_plus, more) { v -> steps.firstOrNull { it > v } }
    }
}

/** One of the two permissions. [first] is usage access; the other is display over other apps. */
@Composable
fun Access(first: Boolean, openSettings: () -> Unit, openAppInfo: () -> Unit, notNow: () -> Unit) {
    var stuck by rememberSaveable { mutableStateOf(false) }
    Page(bottom = {
        MainButton(stringResource(R.string.open_settings), openSettings)
        QuietButton(stringResource(R.string.not_now), onClick = notNow)
    }) {
        Soft(stringResource(if (first) R.string.access_first else R.string.access_second), Modifier.padding(top = 24.dp, bottom = 10.dp))
        Title(stringResource(if (first) R.string.usage_title else R.string.overlay_title))
        Soft(stringResource(if (first) R.string.usage_body else R.string.overlay_body), Modifier.padding(top = 14.dp), MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.find_row, stringResource(R.string.app_name)),
            Modifier.padding(top = 36.dp, bottom = 12.dp), MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
        // A picture of the switch to look for. People will tap it, so it goes to the same place as the button.
        Surface(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = openSettings), color = colorResource(R.color.field)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), Modifier.weight(1f), MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
                Switch(true, null, colors = SwitchDefaults.colors(checkedTrackColor = colorResource(R.color.closed), checkedThumbColor = colorResource(R.color.white)))
            }
        }
        // Android 13 and later can lock these switches for apps installed from a file.
        if (Build.VERSION.SDK_INT >= 33) {
            if (stuck) {
                Soft(stringResource(R.string.stuck_steps), Modifier.padding(top = 20.dp))
                QuietButton(stringResource(R.string.stuck_open), Modifier.offset(x = (-12).dp), openAppInfo)
            } else QuietButton(stringResource(R.string.stuck), Modifier.padding(top = 8.dp).offset(x = (-12).dp)) { stuck = true }
        }
    }
}

@Composable
fun Ready(name: String, open: () -> Unit, home: () -> Unit) = Page(bottom = {
    MainButton(stringResource(R.string.ready_open, name), open)
    QuietButton(stringResource(R.string.ready_home), onClick = home)
}) {
    KeeperArt(Keeper.HAPPY, roomForKeeper(), Modifier.align(Alignment.CenterHorizontally))
    Title(stringResource(R.string.ready_title), Modifier.padding(top = 32.dp), MaterialTheme.typography.headlineLarge)
    Soft(stringResource(R.string.ready_body, name), Modifier.padding(top = 14.dp), MaterialTheme.typography.bodyLarge)
}
