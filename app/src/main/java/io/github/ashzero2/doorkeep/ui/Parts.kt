package io.github.ashzero2.doorkeep.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R

/** The doorkeeper in each of its moods. */
enum class Keeper(@DrawableRes val art: Int) {
    ASKING(R.drawable.owl_peek), CLOSED(R.drawable.owl_blocked), HAPPY(R.drawable.owl_happy),
    WATCHING(R.drawable.owl_stand), CURIOUS(R.drawable.owl_look), SAD(R.drawable.owl_sad),
}

/** The height in dp the owl may take without pushing the words off the screen. Zero means leave it out. */
fun keeperHeight(config: Configuration): Int {
    val words = 450 * (1 + (config.fontScale - 1).coerceAtLeast(0f) * 0.6f)
    return (config.screenHeightDp - words).toInt().coerceAtMost(260).takeIf { it >= 90 } ?: 0
}

/** Decorative: the text beside it always says the same thing. */
@Composable
fun KeeperArt(mood: Keeper, height: Int, modifier: Modifier = Modifier) {
    if (height <= 0) return
    val art = painterResource(mood.art)
    Image(art, contentDescription = null, modifier.height(height.dp).aspectRatio(art.intrinsicSize.let { it.width / it.height }))
}

/** Screen height measured in lines of text, so a small screen and large text count the same. */
@Composable
private fun room() = LocalConfiguration.current.run { screenHeightDp / fontScale.coerceAtLeast(1f) }

/** Too short for large titles and wide gaps. */
@Composable
fun isCompact() = room() < 700

/** A screen whose main action stays at the bottom while the rest scrolls. On very short screens the action scrolls too. */
@Composable
fun Page(back: (() -> Unit)? = null, bottom: @Composable ColumnScope.() -> Unit = {}, scrolls: Boolean = true, nav: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    val pinned = !scrolls || room() >= 480
    val actions = @Composable { Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally, content = bottom) }
    val edges = WindowInsets.safeDrawing.let { if (nav == null) it else it.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(edges).padding(start = 24.dp, end = 24.dp, top = if (back == null) 24.dp else 4.dp, bottom = 16.dp)) {
        if (back != null) TextButton(back, Modifier.offset(x = (-12).dp).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(painterResource(R.drawable.ic_back), null, Modifier.size(24.dp))
            Text(stringResource(R.string.back), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
        Column(Modifier.weight(1f).fillMaxWidth().then(if (scrolls) Modifier.scrollable() else Modifier)) {
            content()
            if (!pinned) actions()
        }
        if (pinned) actions()
    }
    nav?.invoke()
    }
}

@Composable
fun Modifier.scrollable() = verticalScroll(rememberScrollState())

/** The four main places, at the bottom of each. */
@Composable
fun Tabs(at: String, open: (String) -> Unit) = Row(Modifier.fillMaxWidth().background(colorResource(R.color.surface))
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).selectableGroup()) {
    @Composable
    fun tab(icon: Int, label: Int, to: String) {
        val on = at == to
        val color = if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
        Column(Modifier.weight(1f).selectable(on, role = Role.Tab) { open(to) }.heightIn(min = 60.dp).padding(vertical = 6.dp),
            Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(painterResource(icon), null, tint = color)
            // Four labels have to share the width, so they stop growing before one breaks in two.
            val small = MaterialTheme.typography.bodySmall
            Text(stringResource(label), color = color, style = small.copy(fontSize = small.fontSize * (1.35f / LocalConfiguration.current.fontScale).coerceAtMost(1f)),
                maxLines = 1, softWrap = false, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
        }
    }
    tab(R.drawable.ic_home, R.string.home, "home")
    tab(R.drawable.ic_modes, R.string.modes, "modes")
    tab(R.drawable.ic_usage, R.string.usage, "usage")
    tab(R.drawable.ic_settings, R.string.settings, "settings")
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.headlineMedium) =
    Text(text, modifier.semantics { heading() }, MaterialTheme.colorScheme.onBackground, style = style)

@Composable
fun Soft(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) =
    Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = style)

@Composable
fun Section(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)

private val shape = RoundedCornerShape(18.dp)
private val size = Modifier.fillMaxWidth().heightIn(min = 60.dp)

@Composable
fun MainButton(text: String, onClick: () -> Unit) = Button(onClick, size, shape = shape) {
    Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
}

@Composable
fun LineButton(text: String, onClick: () -> Unit) =
    OutlinedButton(onClick, size, shape = shape, border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
    }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), shape = shape) {
        Text(text, style = MaterialTheme.typography.labelMedium, textDecoration = TextDecoration.Underline, textAlign = TextAlign.Center)
    }

/** A row with the app's icon and a door that shows whether the app is open or closed. Without [onClick] it is only information. */
@Composable
fun DoorRow(closed: Boolean, pkg: String, name: String, detail: String, @StringRes action: Int, onClick: (() -> Unit)?) =
    Row(Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(onClickLabel = stringResource(action), role = Role.Button, onClick = onClick))
        .heightIn(min = 60.dp).padding(vertical = 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        AppIcon(pkg)
        Column(Modifier.weight(1f)) {
            Text(name, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
            Soft(detail, style = MaterialTheme.typography.bodySmall)
        }
        Icon(painterResource(if (closed) R.drawable.ic_door_closed else R.drawable.ic_door_open), null, tint = Color.Unspecified)
    }

@Composable
fun roomForKeeper() = keeperHeight(LocalConfiguration.current)
