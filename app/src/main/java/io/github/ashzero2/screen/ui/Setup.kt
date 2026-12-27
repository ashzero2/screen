package io.github.ashzero2.screen.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.screen.R
import io.github.ashzero2.screen.core.Limit

private val OPENS = (1..10) + listOf(15, 20, 25, 30, 40, 50)
private val MINUTES = (1..5) + listOf(10, 15, 20, 25, 30, 45, 60)
private val SUGGESTED = Limit(10, 5)

/**
 * Sets one app's limit, during setup and later. [current] is null when the app has none yet.
 * [waits] says whether a choice would only start tomorrow; null stands for removing the limit.
 */
@Composable
fun LimitScreen(name: String, current: Limit?, waits: (Limit?) -> Boolean, back: () -> Unit, save: (Limit) -> Unit, remove: () -> Unit) {
    var opens by rememberSaveable { mutableIntStateOf((current ?: SUGGESTED).opens) }
    var minutes by rememberSaveable { mutableIntStateOf((current ?: SUGGESTED).minutes) }
    val choice = Limit(opens, minutes)
    Page(back, bottom = {
        val total = opens * minutes
        val time = when {
            total < 60 -> stringResource(R.string.time_min, total)
            total % 60 == 0 -> stringResource(R.string.time_h, total / 60)
            else -> stringResource(R.string.time_h_min, total / 60, total % 60)
        }
        Text(stringResource(R.string.limit_total, time), Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
        if (current != null && choice != current && waits(choice)) Soft(stringResource(R.string.limit_waits, name), Modifier.fillMaxWidth())
        Spacer(Modifier.height(2.dp))
        MainButton(stringResource(if (current == null) R.string.limit_use else R.string.save)) { save(choice) }
        if (current != null) QuietButton(stringResource(if (waits(null)) R.string.limit_remove_later else R.string.limit_remove), onClick = remove)
    }) {
        val compact = isCompact()
        val gap = if (compact) 16.dp else 40.dp
        Title(stringResource(R.string.limit_title, name), style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
        if (current == null) Soft(stringResource(R.string.limit_body), Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(gap))
        Stepper(opens, pluralStringResource(R.plurals.opens_a_day, opens), R.string.fewer_opens, R.string.more_opens, OPENS) { opens = it(opens) }
        Spacer(Modifier.height(gap))
        Stepper(minutes, pluralStringResource(R.plurals.minutes_each, minutes), R.string.fewer_minutes, R.string.more_minutes, MINUTES) { minutes = it(minutes) }
    }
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
