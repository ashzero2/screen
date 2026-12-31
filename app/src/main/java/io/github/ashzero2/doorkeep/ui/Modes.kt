package io.github.ashzero2.doorkeep.ui

import android.icu.text.ListFormatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.clock
import io.github.ashzero2.doorkeep.core.LaterMode
import io.github.ashzero2.doorkeep.core.Mode
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.modeWaitsUntil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle as DayStyle

private val WEEKDAYS = DayOfWeek.entries.take(5).toSet()
private val EVERY_DAY = DayOfWeek.entries.toSet()

/** Modes made by the user start after the four suggested ones. */
const val FIRST_OWN_MODE = 5

/** Good starting points. They close nothing until the user chooses apps and saves. */
@Composable
fun suggestedModes() =
    listOf(
        Mode(
            1,
            stringResource(R.string.mode_work),
            emptySet(),
            WEEKDAYS,
            LocalTime.of(9, 0),
            LocalTime.of(17, 30),
        ),
        Mode(
            2,
            stringResource(R.string.mode_study),
            emptySet(),
            emptySet(),
            LocalTime.of(16, 0),
            LocalTime.of(18, 0),
        ),
        Mode(
            3,
            stringResource(R.string.mode_prayer),
            emptySet(),
            EVERY_DAY,
            LocalTime.of(6, 0),
            LocalTime.of(6, 30),
        ),
        Mode(
            4,
            stringResource(R.string.mode_sleep),
            emptySet(),
            EVERY_DAY,
            LocalTime.of(22, 30),
            LocalTime.of(6, 0),
        ),
    )

/** With a hard space, so "10:30 PM" stays on one line. */
@Composable
private fun time(t: LocalTime) =
    clock(LocalContext.current, LocalDate.now().atTime(t)).replace(Regex("\\s|\u202F"), "\u00A0")

@Composable private fun locale() = LocalConfiguration.current.locales[0]

@Composable
private fun daysLabel(days: Set<DayOfWeek>) =
    when (days) {
        EVERY_DAY -> stringResource(R.string.days_all)
        WEEKDAYS -> stringResource(R.string.days_weekdays)
        EVERY_DAY - WEEKDAYS -> stringResource(R.string.days_weekends)
        else ->
            locale().let { l ->
                days.sorted().joinToString(", ") { it.getDisplayName(DayStyle.SHORT, l) }
            }
    }

@Composable
fun ModesScreen(state: State, now: Now, edit: (Int) -> Unit, nav: @Composable () -> Unit) {
    val saved = state.modesAt(now.local)
    val waiting = state.waitingModesAt(now.local)
    val on = state.closures(now).groupBy { it.mode }.mapValues { (_, c) -> c.maxOf { it.until } }
    val tiles =
        suggestedModes().map { saved[it.id] ?: it } +
            saved.values.filter { it.id >= FIRST_OWN_MODE }.sortedBy { it.id }
    val across =
        LocalConfiguration.current.run { if (fontScale > 1.3f || screenWidthDp < 340) 1 else 2 }
    Page(nav = nav) {
        Title(stringResource(R.string.modes), Modifier.padding(bottom = 14.dp))
        tiles.chunked(across).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).height(IntrinsicSize.Max),
                Arrangement.spacedBy(10.dp),
            ) {
                row.forEach {
                    ModeTile(
                        it,
                        it.id in saved,
                        on[it.id],
                        waiting[it.id],
                        Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        edit(it.id)
                    }
                }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Group {
            GroupRow(R.drawable.ic_plus, stringResource(R.string.mode_add), onClick = { edit(0) })
        }
    }
}

/** One mode. It turns solid while the mode is on, and says so in words. */
@Composable
private fun ModeTile(
    mode: Mode,
    saved: Boolean,
    until: LocalDateTime?,
    later: LaterMode?,
    modifier: Modifier,
    edit: () -> Unit,
) {
    val on = until != null
    val ink = if (on) tint(R.color.white) else MaterialTheme.colorScheme.onBackground
    val soft = if (on) tint(R.color.header_soft) else MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.3.em)
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(tint(if (on) R.color.header else R.color.surface))
            .clickable(role = Role.Button, onClick = edit)
            .padding(14.dp)
    ) {
        ModeArt(mode.id, on, 72.dp)
        Text(
            mode.name,
            Modifier.padding(top = 8.dp),
            ink,
            style = MaterialTheme.typography.headlineSmall,
        )
        when {
            until != null ->
                Text(
                    stringResource(
                        R.string.mode_on_until,
                        clock(LocalContext.current, until).replace(Regex("\\s|\u202F"), "\u00A0"),
                    ),
                    color = ink,
                    style = small,
                )
            !saved -> Text(stringResource(R.string.mode_not_set), color = soft, style = small)
            mode.days.isEmpty() ->
                Text(stringResource(R.string.mode_by_hand), color = soft, style = small)
            else -> {
                Text(
                    daysLabel(mode.days).replaceFirstChar(Char::uppercase),
                    color = soft,
                    style = small,
                )
                Text(
                    stringResource(R.string.mode_times, time(mode.start), time(mode.end)),
                    color = soft,
                    style = small,
                )
            }
        }
        if (later != null)
            Text(
                stringResource(
                    if (later.mode == null) R.string.mode_ends_at else R.string.mode_changes_at,
                    clock(LocalContext.current, later.from),
                ),
                color = soft,
                style = small,
            )
        if (saved && mode.days.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            DayStrip(mode, Modifier.padding(top = 8.dp), on = on)
        }
    }
}

/** Midnight to midnight, filled where the mode is on. The times beside it say the same. */
@Composable
private fun DayStrip(
    mode: Mode,
    modifier: Modifier = Modifier,
    labels: Boolean = false,
    on: Boolean = false,
) =
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val time = tint(if (on) R.color.accent else R.color.time)
        val start = mode.start.toSecondOfDay() / 86_400f
        val end = mode.end.toSecondOfDay() / 86_400f
        Box(
            Modifier.fillMaxWidth()
                .height(9.dp)
                .clip(RoundedCornerShape(4.5.dp))
                .background(tint(if (on) R.color.header_line else R.color.track))
                .drawBehind {
                    fun part(from: Float, to: Float) =
                        drawRect(
                            time,
                            Offset(size.width * from, 0f),
                            Size(size.width * (to - from), size.height),
                        )
                    if (end > start) part(start, end)
                    else {
                        part(0f, end)
                        part(start, 1f)
                    }
                }
        )
        if (labels)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                listOf(0, 12, 0).forEach {
                    Soft(hour(it), style = MaterialTheme.typography.bodySmall)
                }
            }
    }

/**
 * The owl doing what the mode is for, with a lock while the mode is on. The text beside it says so
 * too.
 */
@Composable
private fun ModeArt(id: Int, on: Boolean, height: Dp) =
    Box(Modifier.height(height)) {
        val owl =
            painterResource(
                when (id) {
                    1 -> R.drawable.owl_work
                    2 -> R.drawable.owl_look
                    3 -> R.drawable.owl_calm
                    4 -> R.drawable.owl_sleep
                    else -> R.drawable.owl_stand
                }
            )
        Image(
            owl,
            null,
            Modifier.fillMaxHeight().aspectRatio(owl.intrinsicSize.let { it.width / it.height }),
        )
        if (on)
            Image(
                painterResource(R.drawable.owl_lock),
                null,
                Modifier.align(Alignment.BottomEnd).height(height * 0.42f),
            )
    }

/**
 * A mode as one sentence whose underlined words can be changed. [saved] is null while the mode is
 * new. The main button saves a change, or starts the mode when there is nothing to save.
 */
@Composable
fun ModeScreen(
    draft: Mode,
    saved: Mode?,
    state: State,
    now: Now,
    back: () -> Unit,
    change: (Mode) -> Unit,
    chooseApps: () -> Unit,
    save: () -> Unit,
    start: () -> Unit,
    remove: () -> Unit,
    keep: () -> Unit,
) {
    val later = state.waitingModesAt(now.local)[draft.id]
    var asking by rememberSaveable { mutableStateOf("") }
    val waits =
        if (saved != null && draft != saved) modeWaitsUntil(draft.id, draft, state, now) else null
    val removalWaits = modeWaitsUntil(draft.id, null, state, now)
    Page(
        back,
        bottom = {
            if (waits != null)
                Soft(
                    stringResource(
                        R.string.mode_waits,
                        saved!!.name,
                        clock(LocalContext.current, waits),
                    ),
                    Modifier.fillMaxWidth(),
                )
            when {
                draft.apps.isEmpty() ->
                    MainButton(stringResource(R.string.mode_choose_apps), onClick = chooseApps)
                draft.name.isBlank() ->
                    Soft(stringResource(R.string.mode_needs_name), Modifier.fillMaxWidth())
                draft != saved -> MainButton(stringResource(R.string.save), onClick = save)
                state.closures(now).none { it.mode == draft.id } ->
                    MainButton(stringResource(R.string.mode_start), onClick = start)
            }
            // Already going when it ends: the card at the top says so.
            if (saved != null && (later == null || later.mode != null))
                QuietButton(stringResource(R.string.mode_remove)) { asking = "remove" }
        },
    ) {
        if (later != null)
            Waiting(
                stringResource(
                    if (later.mode == null) R.string.mode_ends_at else R.string.mode_changes_at,
                    clock(LocalContext.current, later.from),
                ),
                keep,
            )
        if (!isCompact()) ModeArt(draft.id, state.closures(now).any { it.mode == draft.id }, 150.dp)
        if (draft.id < FIRST_OWN_MODE) Title(draft.name)
        else {
            Title(stringResource(if (saved == null) R.string.mode_new else R.string.mode_edit))
            OutlinedTextField(
                draft.name,
                { change(draft.copy(name = it.take(20))) },
                Modifier.fillMaxWidth().padding(top = 16.dp),
                singleLine = true,
                label = { Text(stringResource(R.string.mode_name)) },
                shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = tint(R.color.surface),
                        unfocusedContainerColor = tint(R.color.surface),
                    ),
            )
        }
        val apps =
            (if (draft.apps.isEmpty()) stringResource(R.string.mode_which_apps)
            else pluralStringResource(R.plurals.mode_apps, draft.apps.size, draft.apps.size)) to
                chooseApps
        if (draft.days.isEmpty())
            Sentence(
                stringResource(R.string.mode_sentence_by_hand),
                stringResource(R.string.mode_when_started) to { asking = "days" },
                apps,
            )
        else
            Sentence(
                stringResource(R.string.mode_sentence),
                daysLabel(draft.days).replaceFirstChar(Char::uppercase) to { asking = "days" },
                time(draft.start) to { asking = "start" },
                time(draft.end) to { asking = "end" },
                apps,
            )
        if (draft.days.isNotEmpty()) DayStrip(draft, Modifier.padding(top = 24.dp), labels = true)
        if (draft.days.isNotEmpty() && draft.end <= draft.start)
            Soft(stringResource(R.string.mode_next_day), Modifier.padding(top = 12.dp))
    }
    when (asking) {
        "remove" ->
            Ask(
                stringResource(R.string.mode_remove_ask, saved?.name.orEmpty()),
                { asking = "" },
                {
                    asking = ""
                    remove()
                },
                R.string.mode_remove,
            ) {
                Text(
                    if (removalWaits == null) stringResource(R.string.mode_remove_body)
                    else
                        stringResource(
                            R.string.mode_remove_waits,
                            clock(LocalContext.current, removalWaits),
                        ),
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        "days" ->
            DaysDialog(draft.days, { asking = "" }) {
                change(draft.copy(days = it))
                asking = ""
            }
        "start" ->
            TimeDialog(stringResource(R.string.mode_from), draft.start, { asking = "" }) {
                change(draft.copy(start = it))
                asking = ""
            }
        "end" ->
            TimeDialog(stringResource(R.string.mode_to), draft.end, { asking = "" }) {
                change(draft.copy(end = it))
                asking = ""
            }
    }
}

/** Fills %1$s, %2$s… in [template] with tappable words, underlined in purple. */
@Composable
private fun Sentence(template: String, vararg words: Pair<String, () -> Unit>) {
    val text = buildAnnotatedString {
        var from = 0
        for (m in Regex("%(\\d)\\\$s").findAll(template)) {
            append(template.substring(from, m.range.first))
            val (word, tap) = words[m.groupValues[1].toInt() - 1]
            withLink(
                LinkAnnotation.Clickable(
                    m.value,
                    TextLinkStyles(SpanStyle(fontWeight = FontWeight(600))),
                ) {
                    tap()
                }
            ) {
                append(word)
            }
            from = m.range.last + 1
        }
        append(template.substring(from))
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val purple = tint(R.color.time)
    Text(
        text,
        Modifier.padding(top = 20.dp).drawBehind {
            val l = layout ?: return@drawBehind
            for (link in text.getLinkAnnotations(0, text.length)) if (
                link.end <= l.layoutInput.text.length
            )
                for (i in l.getLineForOffset(link.start)..l.getLineForOffset(link.end - 1)) {
                    val a = l.getHorizontalPosition(maxOf(link.start, l.getLineStart(i)), true)
                    val last = minOf(link.end, l.getLineEnd(i, visibleEnd = true)) - 1
                    drawRect(
                        purple,
                        Offset(a, l.getLineBaseline(i) + 6.dp.toPx()),
                        Size(l.getBoundingBox(last).right - a, 3.dp.toPx()),
                    )
                }
        },
        MaterialTheme.colorScheme.onBackground,
        onTextLayout = { layout = it },
        style =
            MaterialTheme.typography.headlineSmall.copy(
                fontSize = 28.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight(500),
            ),
    )
}

@Composable
private fun DaysDialog(days: Set<DayOfWeek>, close: () -> Unit, done: (Set<DayOfWeek>) -> Unit) {
    var picked by remember { mutableStateOf(days) }
    Ask(stringResource(R.string.days_title), close, { done(picked) }) {
        DayOfWeek.entries.forEach { day ->
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(day in picked, role = Role.Checkbox) {
                        picked = if (it) picked + day else picked - day
                    }
                    .heightIn(min = 48.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically,
            ) {
                Checkbox(day in picked, null)
                Text(
                    day.getDisplayName(DayStyle.FULL, locale()),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Text(
            stringResource(R.string.days_none),
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    title: String,
    time: LocalTime,
    close: () -> Unit,
    done: (LocalTime) -> Unit,
) {
    val picker =
        rememberTimePickerState(
            time.hour,
            time.minute,
            android.text.format.DateFormat.is24HourFormat(LocalContext.current),
        )
    // The clock face needs room; on short screens typing the time fits better.
    Ask(title, close, { done(LocalTime.of(picker.hour, picker.minute)) }) {
        if (LocalConfiguration.current.screenHeightDp >= 600) TimePicker(picker)
        else TimeInput(picker)
    }
}

@Composable
fun Ask(
    title: String,
    close: () -> Unit,
    done: () -> Unit,
    confirm: Int = R.string.done,
    content: @Composable ColumnScope.() -> Unit,
) =
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                Modifier.fillMaxWidth().scrollable(),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        },
        confirmButton = { QuietButton(stringResource(confirm), onClick = done) },
        dismissButton = { QuietButton(stringResource(R.string.cancel), onClick = close) },
        containerColor = MaterialTheme.colorScheme.background,
    )

/** Asks for how long to close apps. [mode] is null for Block now. */
@Composable
fun CloseFor(
    mode: Mode?,
    names: List<String>,
    passes: Int,
    canAsk: Boolean,
    back: () -> Unit,
    start: (Int) -> Unit,
) {
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    Page(
        back,
        bottom = {
            Soft(
                if (passes > 0) pluralStringResource(R.plurals.close_no_way_back, passes, passes)
                else
                    stringResource(
                        if (canAsk) R.string.close_can_ask else R.string.close_no_passes
                    ),
                Modifier.fillMaxWidth(),
            )
            MainButton(stringResource(R.string.close_start)) { start(minutes) }
        },
    ) {
        Title(
            if (mode == null) stringResource(R.string.close_title)
            else stringResource(R.string.close_title_mode, mode.name),
            style =
                if (isCompact()) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.headlineMedium,
        )
        val more = names.size - 3
        Soft(
            when {
                more > 0 ->
                    pluralStringResource(
                        R.plurals.close_apps_more,
                        more,
                        names.take(3).joinToString(", "),
                        more,
                    )
                else ->
                    stringResource(R.string.close_apps, ListFormatter.getInstance().format(names))
            },
            Modifier.padding(top = 12.dp, bottom = 12.dp),
        )
        Column(Modifier.selectableGroup()) {
            listOf(15, 30, 60, 120).forEach { m ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(m == minutes, role = Role.RadioButton) { minutes = m }
                        .heightIn(min = 60.dp),
                    Arrangement.spacedBy(16.dp),
                    Alignment.CenterVertically,
                ) {
                    RadioButton(m == minutes, null)
                    Text(
                        if (m < 60) pluralStringResource(R.plurals.minutes, m, m)
                        else pluralStringResource(R.plurals.hours, m / 60, m / 60),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}
