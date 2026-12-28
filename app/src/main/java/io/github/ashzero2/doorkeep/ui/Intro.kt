package io.github.ashzero2.doorkeep.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.appLabel
import kotlin.math.abs
import kotlin.math.roundToInt

/** The first thing anyone sees: what the app does, before it asks for anything. */
@Composable
fun Intro(next: () -> Unit) =
    Page(
        bottom = {
            Soft(
                stringResource(R.string.welcome_promise),
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                MaterialTheme.typography.bodySmall,
            )
            MainButton(stringResource(R.string.intro_start), onClick = next)
        }
    ) {
        KeeperArt(Keeper.ASKING, roomForKeeper())
        Title(
            stringResource(R.string.intro_title),
            Modifier.padding(top = 20.dp),
            MaterialTheme.typography.headlineLarge,
        )
        Soft(
            stringResource(R.string.intro_body),
            Modifier.padding(top = 12.dp),
            MaterialTheme.typography.bodyLarge,
        )
    }

/** The guess is a part of the whole day, in half hours: as fine as a guess gets. */
private const val DAY = 48

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Guess(half: Int, change: (Int) -> Unit, back: () -> Unit, next: () -> Unit) =
    Page(
        back,
        bottom = {
            MainButton(stringResource(R.string.guess_check), onClick = next)
        },
    ) {
        Title(stringResource(R.string.guess_title))
        Soft(stringResource(R.string.guess_body), Modifier.padding(top = 12.dp))
        BigTime(
            half * 30,
            Modifier.padding(top = if (isCompact()) 24.dp else 64.dp, bottom = 24.dp)
                .align(Alignment.CenterHorizontally),
            MaterialTheme.typography.displayLarge,
        )
        val label = stringResource(R.string.guess_title)
        val spoken = duration(half * 30)
        val state =
            rememberSliderState(half.toFloat(), steps = DAY - 1, trackRange = 0f..DAY.toFloat())
        Slider(
            state,
            {
                state.value = it.coerceAtLeast(1f)
                change(state.value.roundToInt())
            },
            Modifier.semantics {
                contentDescription = label
                stateDescription = spoken
            },
            thumb = {
                Box(
                    Modifier.size(28.dp, 52.dp)
                        .background(MaterialTheme.colorScheme.background, RoundedCornerShape(12.dp))
                        .padding(3.dp)
                        .background(
                            MaterialTheme.colorScheme.onBackground,
                            RoundedCornerShape(9.dp),
                        )
                )
            },
            track = {
                Box(
                    Modifier.fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tint(R.color.track))
                ) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth(half / DAY.toFloat())
                            .background(tint(R.color.time))
                    )
                }
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics {},
            Arrangement.SpaceBetween,
        ) {
            listOf(0, 6, 12, 18, 24).forEach {
                Soft(
                    stringResource(R.string.time_h, it),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Soft(
            stringResource(R.string.guess_part, (half * 100f / DAY).roundToInt()),
            Modifier.padding(top = 20.dp).align(Alignment.CenterHorizontally),
            MaterialTheme.typography.bodyLarge,
        )
    }

/**
 * The guess beside the truth. [average] is null while loading and empty when the phone remembers
 * nothing.
 */
@Composable
fun Reveal(guess: Int, average: Map<String, Long>?, back: () -> Unit, next: () -> Unit) {
    if (average == null) return Page {}
    val real = (average.values.sum() / 60_000).toInt()
    if (real < 1)
        return Page(back, bottom = { MainButton(stringResource(R.string.next), onClick = next) }) {
            Title(stringResource(R.string.reveal_none))
            Soft(stringResource(R.string.reveal_none_body), Modifier.padding(top = 12.dp))
            KeeperArt(Keeper.CURIOUS, roomForKeeper(), Modifier.padding(top = 32.dp))
        }
    val context = LocalContext.current
    Page(back, bottom = { MainButton(stringResource(R.string.reveal_next), onClick = next) }) {
        Title(
            stringResource(R.string.reveal_title, duration(real)),
            style = MaterialTheme.typography.headlineLarge,
        )
        val gap = real - guess
        Soft(
            when {
                abs(gap) < 15 -> stringResource(R.string.reveal_right)
                gap > 0 -> stringResource(R.string.reveal_more, duration(gap))
                else -> stringResource(R.string.reveal_less, duration(-gap))
            },
            Modifier.padding(top = 12.dp),
            MaterialTheme.typography.bodyLarge,
        )

        // The real bar grows past the guess: the one moment here that moves.
        val grown = remember { Animatable(0f) }
        LaunchedEffect(Unit) { grown.animateTo(1f, tween(900, 250)) }
        val most = maxOf(guess, real).toFloat()
        Bar(
            stringResource(R.string.reveal_guess),
            duration(guess),
            guess / most,
            tint(R.color.track),
            Modifier.padding(top = 24.dp),
        )
        Bar(
            stringResource(R.string.reveal_real),
            duration(real),
            real / most * grown.value,
            tint(R.color.time),
            Modifier.padding(top = 14.dp),
        )

        val days = (real * 365L / 1440).toInt()
        if (days > 0)
            Text(
                pluralStringResource(R.plurals.reveal_year, days, days),
                Modifier.padding(top = 20.dp),
                MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
            )
        Title(
            stringResource(R.string.reveal_top),
            Modifier.padding(top = 24.dp, bottom = 4.dp),
            MaterialTheme.typography.headlineSmall,
        )
        val top =
            average.entries.filter { it.value >= 60_000 }.sortedByDescending { it.value }.take(4)
        top.forEach { (pkg, ms) ->
            AppRow(pkg, remember(pkg) { appLabel(context, pkg) }, duration((ms / 60_000).toInt())) {
                TimeBar(ms / top.first().value.toFloat())
            }
        }
        Soft(
            stringResource(R.string.reveal_source),
            Modifier.padding(top = 12.dp),
            MaterialTheme.typography.bodySmall,
        )
    }
}

/** One thick bar with its name and value above. */
@Composable
fun Bar(label: String, value: String, part: Float, color: Color, modifier: Modifier) =
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Soft(label)
            Text(
                value,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Box(
            Modifier.padding(top = 4.dp)
                .fillMaxWidth(part.coerceIn(0.01f, 1f))
                .height(26.dp)
                .background(color, RoundedCornerShape(4.dp, 8.dp, 8.dp, 4.dp))
        )
    }

/** Longest name and reason, so both fit at the door. */
private const val NAME_LENGTH = 20
private const val REASON_LENGTH = 60

/**
 * What to call the user and what they want their time for, shown back to them at the door. [skip]
 * is null outside setup.
 */
@Composable
fun You(
    name: String,
    reason: String,
    back: () -> Unit,
    skip: (() -> Unit)?,
    save: (String, String) -> Unit,
) {
    val ready =
        listOf(
                R.string.reason_sleep,
                R.string.reason_study,
                R.string.reason_family,
                R.string.reason_prayer,
                R.string.reason_exercise,
            )
            .map { stringResource(it) }
    var called by rememberSaveable { mutableStateOf(name) }
    var wants by rememberSaveable { mutableStateOf(reason) }
    var own by rememberSaveable { mutableStateOf(reason.isNotEmpty() && reason !in ready) }
    Page(
        back,
        bottom = {
            // Skipping and leaving both empty mean the same, so setup only offers one of them at a
            // time.
            val empty = called.isBlank() && wants.isBlank()
            if (skip != null && empty) LineButton(stringResource(R.string.skip), skip)
            else
                MainButton(stringResource(if (skip == null) R.string.save else R.string.next)) {
                    save(called.trim(), wants.trim())
                }
        },
    ) {
        if (skip != null && !isCompact())
            KeeperArt(Keeper.CURIOUS, roomForKeeper() / 2, Modifier.padding(bottom = 12.dp))
        Title(stringResource(R.string.you_name))
        Field(called, stringResource(R.string.you_name_label), Modifier.padding(top = 12.dp)) {
            called = it.take(NAME_LENGTH)
        }
        Title(
            stringResource(R.string.you_reason),
            Modifier.padding(top = 28.dp, bottom = 8.dp),
            MaterialTheme.typography.headlineSmall,
        )
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            Arrangement.spacedBy(8.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            ready.forEach { r ->
                Chip(!own && wants == r, r) {
                    wants = if (!own && wants == r) "" else r
                    own = false
                }
            }
            Chip(own, stringResource(R.string.reason_own)) {
                if (!own) {
                    own = true
                    wants = ""
                }
            }
        }
        if (own)
            Field(wants, stringResource(R.string.reason_label), Modifier.padding(top = 12.dp)) {
                wants = it.take(REASON_LENGTH)
            }
        Soft(
            stringResource(R.string.you_private),
            Modifier.padding(top = 16.dp),
            MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Field(value: String, label: String, modifier: Modifier, change: (String) -> Unit) =
    OutlinedTextField(
        value,
        change,
        modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
        shape = RoundedCornerShape(16.dp),
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = tint(R.color.surface),
                unfocusedContainerColor = tint(R.color.surface),
            ),
    )

@Composable
private fun Chip(on: Boolean, text: String, pick: () -> Unit) =
    Box(
        Modifier.clip(RoundedCornerShape(14.dp))
            .background(tint(if (on) R.color.time else R.color.surface))
            .selectable(on, role = Role.RadioButton, onClick = pick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Alignment.Center,
    ) {
        Text(
            text,
            color =
                if (on) MaterialTheme.colorScheme.background
                else MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelMedium,
        )
    }
