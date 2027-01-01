package io.github.ashzero2.doorkeep.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ashzero2.doorkeep.BlockView
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.WAIT_GROWS
import io.github.ashzero2.doorkeep.now
import java.time.LocalTime

/** What the door says and asks, with a small copy of it that follows every change. */
@Composable
fun DoorScreen(
    state: State,
    back: () -> Unit,
    message: () -> Unit,
    set: ((State) -> State) -> Unit,
) =
    Page(back) {
        var choosing by rememberSaveable { mutableStateOf(false) }
        // Switching off and on again gives back the same time.
        val lastWait = lastOn("lastWait", state.wait, State().wait)
        Title(stringResource(R.string.door))
        DoorPreview(state)
        Group(Modifier.padding(top = 20.dp)) {
            GroupRow(
                R.drawable.ic_message,
                stringResource(R.string.message_title),
                state.message.ifEmpty { stringResource(R.string.message_none) },
                message,
            )
            GroupRow(
                R.drawable.ic_timer,
                stringResource(R.string.wait_title),
                waitLabel(state.wait),
                { choosing = true },
            ) {
                Toggle(state.wait != 0, R.string.wait_title) { on ->
                    set { it.copy(wait = if (on) lastWait else 0) }
                }
            }
            GroupRow(
                R.drawable.ic_clock,
                stringResource(R.string.show_last),
            ) {
                Toggle(state.showLast, R.string.show_last) { on -> set { it.copy(showLast = on) } }
            }
        }
        if (choosing)
            Options(
                R.string.wait_title,
                listOf(0, 3, 5, 10, 20, WAIT_GROWS),
                state.wait,
                { waitLabel(it) },
                { choosing = false },
            ) { v ->
                set { it.copy(wait = v) }
            }
    }

private const val PREVIEW_WIDTH = 400
private const val PREVIEW_HEIGHT = 780
private const val PREVIEW_SCALE = 0.5f

/** The real door, made small, for an app opened twice today. */
@Composable
private fun ColumnScope.DoorPreview(state: State) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val pkg = state.limits.keys.firstOrNull() ?: context.packageName
    val sample =
        remember(pkg, state.name, state.message, state.wait, state.showLast, state.wallpaper) {
            val local = now(context).local
            State(
                limits = mapOf(pkg to Limit(5, 10)),
                opensDay = local.toLocalDate(),
                opens = mapOf(pkg to 2),
                lastOpened =
                    mapOf(
                        pkg to
                            (if (local.hour == 0) LocalTime.MIDNIGHT
                            else local.toLocalTime().minusMinutes(40))
                    ),
                name = state.name,
                message = state.message,
                wait = state.wait,
                showLast = state.showLast,
                wallpaper = state.wallpaper,
            )
        }
    val about = stringResource(R.string.door_preview)
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.padding(top = 14.dp)
            .align(Alignment.CenterHorizontally)
            .size((PREVIEW_WIDTH * PREVIEW_SCALE).dp, (PREVIEW_HEIGHT * PREVIEW_SCALE).dp)
            .clip(shape)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clearAndSetSemantics { contentDescription = about },
        Alignment.Center,
    ) {
        key(sample, config) {
            AndroidView(
                { BlockView(previewContext(it, config), pkg, false, {}, {}, sample = sample) },
                Modifier.requiredSize(PREVIEW_WIDTH.dp, PREVIEW_HEIGHT.dp).graphicsLayer {
                    scaleX = PREVIEW_SCALE
                    scaleY = PREVIEW_SCALE
                },
            )
        }
    }
}

/** The door sizes itself by the screen, so the preview gets a screen of its own. */
private fun previewContext(context: Context, config: Configuration) =
    context.createConfigurationContext(
        Configuration(config).apply {
            screenWidthDp = PREVIEW_WIDTH
            screenHeightDp = PREVIEW_HEIGHT
            fontScale = 1f
        }
    )
