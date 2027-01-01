package io.github.ashzero2.doorkeep.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.core.Later
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.savedAWeek

/** The buttons move by this much. Any other number can be typed. */
private const val STEP = 5
private const val MOST_OPENS = 100
private const val MOST_MINUTES = 180
private const val MOST_DAILY = 720
private val SUGGESTED = Limit(10, 5)
private const val SUGGESTED_DAILY = 30

/**
 * Sets one app's limit, during setup and later. [current] is null when the app has none yet. During
 * setup [name] is null when several apps share the choice, and [average] is their usual daily
 * milliseconds. [waits] says whether a choice would only start tomorrow; null stands for removing
 * the limit. [weekends] offers a second limit for them, which setup leaves for later.
 */
@Composable
fun LimitScreen(
    name: String?,
    current: Limit?,
    average: Map<String, Long>,
    waits: (Limit?) -> Boolean,
    back: () -> Unit,
    save: (Limit) -> Unit,
    remove: () -> Unit,
    later: Later? = null,
    weekends: Boolean = false,
    keep: () -> Unit = {},
) {
    var removing by rememberSaveable { mutableStateOf(false) }
    var week by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(draft(current)) }
    var weekend by
        rememberSaveable(stateSaver = draftSaver) { mutableStateOf(draft(current?.weekend)) }
    var hasWeekend by rememberSaveable { mutableStateOf(current?.weekend != null) }
    var atWeekend by rememberSaveable { mutableStateOf(false) }
    val shown = if (atWeekend) weekend else week
    fun edit(change: (Draft) -> Draft) {
        if (atWeekend) weekend = change(weekend) else week = change(week)
    }
    val daily = shown.daily
    val ready = week.ready && (!hasWeekend || weekend.ready)
    // A weekend like any other day needs no limit of its own.
    val choice =
        week.limit.let { l -> l.copy(weekend = weekend.limit.takeIf { hasWeekend && it != l }) }
    val changed = choice != current
    Page(
        back,
        bottom = {
            if (changed && current != null) {
                val notes =
                    listOfNotNull(
                        stringResource(R.string.limit_waits, name.orEmpty()).takeIf {
                            waits(choice)
                        },
                        stringResource(R.string.limit_replaces).takeIf { later != null },
                    )
                if (notes.isNotEmpty()) Soft(notes.joinToString(" "), Modifier.fillMaxWidth())
            }
            MainButton(
                stringResource(if (current == null) R.string.limit_use else R.string.save),
                ready && changed,
            ) {
                save(choice)
            }
            // Already ending tonight: the card at the top says so.
            if (current != null && (later == null || later.limit != null))
                RemoveButton { removing = true }
        },
    ) {
        val gap = if (isCompact()) 10.dp else 16.dp
        if (removing && name != null)
            RemoveDialog(name, waits(null), { removing = false }) {
                removing = false
                // Back to the limit in force, so a half-made change isn't saved over the removal.
                week = draft(current)
                weekend = draft(current?.weekend)
                hasWeekend = current?.weekend != null
                atWeekend = false
                remove()
            }
        if (later != null) Waiting(laterLabel(later.limit), keep)
        Title(
            if (name == null) stringResource(R.string.limit_title_many)
            else stringResource(R.string.limit_title, name),
            style =
                if (isCompact()) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.headlineMedium,
        )
        if (hasWeekend)
            Choices(Modifier.padding(top = gap)) {
                Choice(!atWeekend, stringResource(R.string.limit_weekdays)) { atWeekend = false }
                Choice(atWeekend, stringResource(R.string.limit_weekends)) { atWeekend = true }
            }
        Choices(Modifier.padding(top = gap)) {
            Choice(!daily, stringResource(R.string.limit_by_opens)) {
                edit { it.copy(daily = false) }
            }
            Choice(daily, stringResource(R.string.limit_by_day)) { edit { it.copy(daily = true) } }
        }
        Spacer(Modifier.height(gap))
        if (daily)
            Stepper(
                shown.total,
                stringResource(R.string.minutes_a_day),
                R.string.fewer_minutes,
                R.string.more_minutes,
                MOST_DAILY,
            ) { next ->
                edit { it.copy(total = next(it.total)) }
            }
        else {
            Stepper(
                shown.opens,
                pluralStringResource(R.plurals.opens_a_day, shown.opens),
                R.string.fewer_opens,
                R.string.more_opens,
                MOST_OPENS,
            ) { next ->
                edit { it.copy(opens = next(it.opens)) }
            }
            Spacer(Modifier.height(10.dp))
            Stepper(
                shown.minutes,
                pluralStringResource(R.plurals.minutes_each, shown.minutes),
                R.string.fewer_minutes,
                R.string.more_minutes,
                MOST_MINUTES,
            ) { next ->
                edit { it.copy(minutes = next(it.minutes)) }
            }
        }
        // What the choice does to an ordinary day: the part that is left, over the day as it is
        // now.
        val usual = (average.values.sum() / 60_000).toInt()
        val saved = (savedAWeek(average, choice) / 60_000).toInt()
        Column(Modifier.padding(top = gap + 4.dp).semantics(mergeDescendants = true) {}) {
            if (usual > 0) {
                val after = usual - saved / 7
                FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(
                        stringResource(R.string.limit_after, duration(after)),
                        Modifier.padding(end = 12.dp),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Soft(stringResource(R.string.limit_usual, duration(usual)))
                }
                TimeBar(after / usual.toFloat(), Modifier.padding(top = 6.dp, bottom = 8.dp), 20.dp)
            }
            when {
                saved >= 30 -> Soft(stringResource(R.string.limit_saves, duration(saved / 30 * 30)))
                !daily ->
                    Soft(stringResource(R.string.limit_total, duration(shown.limit.mostMinutes)))
            }
        }
        if (weekends)
            Group(Modifier.padding(top = gap)) {
                GroupRow(
                    R.drawable.ic_calendar,
                    stringResource(R.string.limit_weekend),
                    stringResource(R.string.limit_weekend_days),
                ) {
                    Toggle(hasWeekend, R.string.limit_weekend) { on ->
                        // Starts from the weekday limit, which is easier than from nothing.
                        if (on && current?.weekend == null) weekend = week
                        hasWeekend = on
                        atWeekend = on
                    }
                }
            }
    }
}

/** What is being typed for one part of the week. Zero is a box emptied to type a new number. */
private data class Draft(val daily: Boolean, val opens: Int, val minutes: Int, val total: Int) {
    val ready
        get() = if (daily) total > 0 else opens > 0 && minutes > 0

    val limit
        get() =
            if (daily) Limit(0, total.coerceAtLeast(1))
            else Limit(opens.coerceAtLeast(1), minutes.coerceAtLeast(1))
}

private fun draft(limit: Limit?): Draft {
    val byOpens = limit?.takeIf { !it.daily } ?: SUGGESTED
    val total = limit?.takeIf { it.daily }?.minutes ?: SUGGESTED_DAILY
    return Draft(limit?.daily == true, byOpens.opens, byOpens.minutes, total)
}

private val draftSaver =
    listSaver<Draft, Int>(
        { listOf(if (it.daily) 1 else 0, it.opens, it.minutes, it.total) },
        { (daily, opens, minutes, total) -> Draft(daily == 1, opens, minutes, total) },
    )

@Composable
private fun RemoveButton(click: () -> Unit) =
    TextButton(click, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(
            painterResource(R.drawable.ic_delete),
            null,
            Modifier.padding(end = 8.dp).size(22.dp),
            MaterialTheme.colorScheme.onBackground,
        )
        Text(
            stringResource(R.string.limit_remove),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelLarge,
        )
    }

/** Says when the limit goes, and why it may have to stay until midnight. */
@Composable
private fun RemoveDialog(name: String, waits: Boolean, close: () -> Unit, remove: () -> Unit) =
    Ask(
        stringResource(if (waits) R.string.remove_tonight_title else R.string.remove_title, name),
        close,
        remove,
        if (waits) R.string.remove_tonight else R.string.limit_remove,
    ) {
        Text(
            stringResource(if (waits) R.string.remove_tonight_body else R.string.remove_body, name),
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }

@Composable
private fun laterLabel(limit: Limit?): String {
    val weekend =
        limit?.weekend?.let {
            " " +
                if (it.daily) stringResource(R.string.later_weekend_daily, duration(it.minutes))
                else
                    pluralStringResource(
                        R.plurals.later_weekend_opens,
                        it.opens,
                        it.opens,
                        it.minutes,
                    )
        }
    return when {
        limit == null -> stringResource(R.string.row_ends)
        limit.daily -> stringResource(R.string.later_daily, duration(limit.minutes))
        else -> pluralStringResource(R.plurals.later_opens, limit.opens, limit.opens, limit.minutes)
    } + weekend.orEmpty()
}

/** A change that hasn't started yet, with a way to call it off. */
@Composable
fun Waiting(text: String, keep: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .padding(bottom = 14.dp)
            .background(tint(R.color.surface), RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleMedium,
        )
        QuietButton(stringResource(R.string.limit_keep), onClick = keep)
    }

/** A few [Choice]s side by side. */
@Composable
private fun Choices(modifier: Modifier, content: @Composable RowScope.() -> Unit) =
    Row(
        modifier
            .fillMaxWidth()
            .background(tint(R.color.surface), RoundedCornerShape(16.dp))
            .padding(4.dp)
            .selectableGroup(),
        content = content,
    )

@Composable
private fun RowScope.Choice(on: Boolean, text: String, pick: () -> Unit) =
    Box(
        Modifier.weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) MaterialTheme.colorScheme.background else Color.Transparent)
            .selectable(on, role = Role.RadioButton, onClick = pick)
            .heightIn(min = 48.dp)
            .padding(8.dp),
        Alignment.Center,
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }

/** A number that can be typed, with buttons for the common ones. */
@Composable
private fun Stepper(
    value: Int,
    unit: String,
    fewer: Int,
    more: Int,
    most: Int,
    change: ((Int) -> Int) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onBackground
    val focus = LocalFocusManager.current
    @Composable
    fun step(icon: Int, label: Int, enabled: Boolean, next: (Int) -> Int) {
        // Steps from the latest value, not the drawn one, so quick taps all count.
        FilledIconButton(
            {
                focus.clearFocus()
                change(next)
            },
            Modifier.size(56.dp),
            enabled,
            RoundedCornerShape(16.dp),
            IconButtonDefaults.filledIconButtonColors(
                MaterialTheme.colorScheme.background,
                ink,
                MaterialTheme.colorScheme.background,
                ink.copy(alpha = 0.3f),
            ),
        ) {
            Icon(painterResource(icon), stringResource(label))
        }
    }
    var typed by remember { mutableStateOf(TextFieldValue("$value")) }
    if ((typed.text.toIntOrNull() ?: 0) != value) typed = TextFieldValue("$value")
    Row(
        Modifier.fillMaxWidth()
            .background(tint(R.color.surface), RoundedCornerShape(20.dp))
            .padding(8.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        // Always to the next multiple, so 7 goes to 5 or 10.
        step(R.drawable.ic_minus, fewer, value > 1) { v ->
            ((v - 1) / STEP * STEP).coerceAtLeast(1)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicTextField(
                typed,
                { new ->
                    val number =
                        new.text.filter(Char::isDigit).take(3).toIntOrNull()?.coerceAtMost(most)
                            ?: 0
                    val text = if (number == 0) "" else "$number"
                    typed =
                        new.copy(
                            text,
                            if (text == new.text) new.selection else TextRange(text.length),
                        )
                    change { number }
                },
                Modifier.width(IntrinsicSize.Min)
                    .widthIn(min = 72.dp)
                    .semantics { contentDescription = unit }
                    // Tapping the number selects it, so typing replaces it.
                    .onFocusChanged {
                        if (it.isFocused)
                            typed = typed.copy(selection = TextRange(0, typed.text.length))
                    },
                textStyle =
                    MaterialTheme.typography.headlineLarge.copy(ink, textAlign = TextAlign.Center),
                singleLine = true,
                cursorBrush = SolidColor(tint(R.color.time)),
                keyboardOptions =
                    KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { focus.clearFocus() },
                decorationBox = { field ->
                    // The line says the number can be typed.
                    val line = tint(R.color.time)
                    Box(
                        Modifier.drawBehind {
                            drawRect(
                                line,
                                Offset(size.width / 2 - 22.dp.toPx(), size.height - 2.dp.toPx()),
                                Size(44.dp.toPx(), 2.dp.toPx()),
                            )
                        },
                        Alignment.Center,
                    ) {
                        field()
                    }
                },
            )
            Soft(unit, Modifier.clearAndSetSemantics {}, MaterialTheme.typography.bodySmall)
        }
        step(R.drawable.ic_plus, more, value < most) { v ->
            ((v / STEP + 1) * STEP).coerceAtMost(most)
        }
    }
}

/** Usage access, asked on its own because the guess can't be checked without it. */
@Composable
fun Access(openSettings: () -> Unit, openAppInfo: () -> Unit, notNow: () -> Unit) =
    Page(
        bottom = {
            MainButton(stringResource(R.string.open_settings), onClick = openSettings)
            QuietButton(stringResource(R.string.not_now), onClick = notNow)
        }
    ) {
        Title(stringResource(R.string.usage_title), Modifier.padding(top = 24.dp))
        Soft(
            stringResource(R.string.usage_body),
            Modifier.padding(top = 12.dp),
            MaterialTheme.typography.bodyLarge,
        )
        Text(
            stringResource(R.string.find_row, stringResource(R.string.app_name)),
            Modifier.padding(top = 32.dp, bottom = 12.dp),
            MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelMedium,
        )
        // A picture of the switch to look for. People will tap it, so it goes to the same place as
        // the button.
        Surface(
            Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = openSettings),
            color = tint(R.color.surface),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.app_name),
                    Modifier.weight(1f),
                    MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                )
                Switch(true, null)
            }
        }
        Stuck(openAppInfo)
    }

/** Android 13 and later can lock these switches for apps installed from a file. */
@Composable
private fun Stuck(openAppInfo: () -> Unit) {
    if (Build.VERSION.SDK_INT < 33) return
    var stuck by rememberSaveable { mutableStateOf(false) }
    if (stuck) {
        Soft(stringResource(R.string.stuck_steps), Modifier.padding(top = 16.dp))
        QuietButton(stringResource(R.string.stuck_open), Modifier.offset(x = (-12).dp), openAppInfo)
    } else
        QuietButton(
            stringResource(R.string.stuck),
            Modifier.padding(top = 8.dp).offset(x = (-12).dp),
        ) {
            stuck = true
        }
}

/**
 * Everything blocking needs from Android, on one page that ticks itself. The reasons are behind an
 * info button so that nothing is pushed off the screen. [works] is true once blocking can start.
 * [back] is null during setup.
 */
@Composable
fun Checklist(
    needs: List<Need>,
    works: Boolean,
    openAppInfo: () -> Unit,
    manualDone: (Boolean) -> Unit,
    back: (() -> Unit)?,
    done: () -> Unit,
) =
    Page(
        back,
        bottom = {
            if (works || back != null)
                MainButton(
                    stringResource(if (back == null) R.string.next else R.string.done),
                    onClick = done,
                )
            else QuietButton(stringResource(R.string.not_now), onClick = done)
        },
    ) {
        var about by rememberSaveable { mutableIntStateOf(-1) }
        Title(
            stringResource(R.string.needs_title),
            style =
                if (isCompact()) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.headlineMedium,
        )
        val on = needs.count { it.on }
        Text(
            stringResource(R.string.needs_done, on, needs.size),
            Modifier.padding(top = 10.dp, bottom = 6.dp).semantics {
                liveRegion = LiveRegionMode.Polite
            },
            MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelMedium,
        )
        PieceBar(on, needs.size)
        Group(Modifier.padding(top = 16.dp)) {
            needs.forEachIndexed { i, need ->
                val act = if (need.manual) ({ about = i }) else need.open
                GroupRow(
                    need.icon,
                    need.title,
                    if (need.on) "" else need.hint,
                    if (need.on) null else act,
                ) {
                    IconButton({ about = i }, Modifier.width(40.dp).offset(x = 6.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_info),
                            stringResource(R.string.why, need.title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (need.on)
                        Icon(
                            painterResource(R.drawable.ic_check),
                            stringResource(R.string.on),
                            Modifier.size(30.dp),
                            tint(R.color.time),
                        )
                    else
                        Tag(
                            stringResource(if (need.manual) R.string.show else R.string.allow),
                            MaterialTheme.colorScheme.inverseSurface,
                            MaterialTheme.colorScheme.inverseOnSurface,
                        )
                }
            }
        }
        if (!works && Build.VERSION.SDK_INT >= 33)
            QuietButton(stringResource(R.string.stuck), Modifier.offset(x = (-12).dp)) {
                about = needs.size
            }
        val close = { about = -1 }
        val need = needs.getOrNull(about)
        when {
            need != null && need.manual && !need.on ->
                Why(
                    need.title,
                    need.info,
                    close,
                    R.string.stuck_open,
                    openAppInfo,
                    R.string.manual_done,
                ) {
                    manualDone(true)
                    close()
                }
            need != null && need.manual ->
                Why(need.title, need.info, close, R.string.done, close, R.string.manual_undo) {
                    manualDone(false)
                    close()
                }
            need != null && !need.on ->
                Why(
                    need.title,
                    need.info,
                    close,
                    R.string.allow,
                    {
                        close()
                        need.open()
                    },
                )
            need != null -> Why(need.title, need.info, close, R.string.done, close)
            about == needs.size ->
                Why(
                    stringResource(R.string.stuck),
                    stringResource(R.string.stuck_steps),
                    close,
                    R.string.stuck_open,
                    openAppInfo,
                )
        }
    }

/** Says why something is needed or how to do it, and offers to do it. */
@Composable
private fun Why(
    title: String,
    text: String,
    close: () -> Unit,
    action: Int,
    act: () -> Unit,
    other: Int = R.string.cancel,
    orElse: () -> Unit = close,
) =
    AlertDialog(
        close,
        confirmButton = { QuietButton(stringResource(action), onClick = act) },
        dismissButton =
            if (action == R.string.done && other == R.string.cancel) null
            else ({ QuietButton(stringResource(other), onClick = orElse) }),
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Text(
                text,
                Modifier.scrollable(),
                MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    )

/** The name to show for phones whose maker added a battery setting that apps can't see or open. */
fun makerWithBattery(maker: String) =
    listOf("OPPO", "OnePlus", "realme").find { it.equals(maker, ignoreCase = true) }

@Composable
fun Ready(called: String, name: String, open: () -> Unit, home: () -> Unit) =
    Page(
        bottom = {
            MainButton(stringResource(R.string.ready_open, name), onClick = open)
            QuietButton(stringResource(R.string.ready_home), onClick = home)
        }
    ) {
        KeeperArt(Keeper.HAPPY, roomForKeeper())
        Title(
            if (called.isEmpty()) stringResource(R.string.ready_title)
            else stringResource(R.string.ready_title_name, called),
            Modifier.padding(top = 32.dp),
            MaterialTheme.typography.headlineLarge,
        )
        Soft(
            stringResource(R.string.ready_body, name),
            Modifier.padding(top = 14.dp),
            MaterialTheme.typography.bodyLarge,
        )
    }
