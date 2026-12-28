package io.github.ashzero2.doorkeep.ui

import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.ashzero2.doorkeep.R

/** The doorkeeper in each of its moods. */
enum class Keeper(@DrawableRes val art: Int) {
    ASKING(R.drawable.owl_peek),
    CLOSED(R.drawable.owl_blocked),
    HAPPY(R.drawable.owl_happy),
    WATCHING(R.drawable.owl_stand),
    CURIOUS(R.drawable.owl_look),
    SAD(R.drawable.owl_sad),
}

/**
 * The height in dp the owl may take without pushing the words off the screen. [more] is the height
 * of anything besides the title, text and buttons. Zero means leave it out.
 */
fun keeperHeight(config: Configuration, more: Int = 0): Int {
    val words = (450 + more) * (1 + (config.fontScale - 1).coerceAtLeast(0f) * 0.6f)
    return (config.screenHeightDp - words).toInt().coerceAtMost(220).takeIf { it >= 90 } ?: 0
}

/** Decorative: the text beside it always says the same thing. */
@Composable
fun KeeperArt(mood: Keeper, height: Int, modifier: Modifier = Modifier) {
    if (height <= 0) return
    val art = painterResource(mood.art)
    Image(
        art,
        contentDescription = null,
        modifier.height(height.dp).aspectRatio(art.intrinsicSize.let { it.width / it.height }),
    )
}

/** Screen height measured in lines of text, so a small screen and large text count the same. */
@Composable
private fun room() = LocalConfiguration.current.run { screenHeightDp / fontScale.coerceAtLeast(1f) }

/** Too short for large titles and wide gaps. */
@Composable fun isCompact() = room() < 700

/**
 * A screen whose main action stays at the bottom while the rest scrolls. On very short screens the
 * action scrolls too. A [header] is a purple block across the top, behind the status bar.
 */
@Composable
fun Page(
    back: (() -> Unit)? = null,
    bottom: @Composable ColumnScope.() -> Unit = {},
    scrolls: Boolean = true,
    nav: (@Composable () -> Unit)? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val pinned = !scrolls || room() >= 480
    val actions =
        @Composable {
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterHorizontally,
                content = bottom,
            )
        }
    val sides =
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 24.dp)
    val purple = tint(R.color.header)
    val lightBar = header == null && !isSystemInDarkTheme()
    val activity = LocalActivity.current
    SideEffect {
        activity?.window?.let {
            WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars =
                lightBar
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Spacer(
            Modifier.fillMaxWidth()
                .background(if (header == null) Color.Transparent else purple)
                .windowInsetsTopHeight(WindowInsets.safeDrawing)
        )
        Column(
            Modifier.weight(1f)
                .fillMaxWidth()
                .then(
                    if (nav == null)
                        Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                        )
                    else Modifier
                )
                .padding(
                    top = if (header != null) 0.dp else if (back == null) 24.dp else 4.dp,
                    bottom = 16.dp,
                )
        ) {
            if (back != null)
                TextButton(
                    back,
                    sides.offset(x = (-12).dp).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_back),
                        null,
                        Modifier.size(24.dp),
                        MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        stringResource(R.string.back),
                        Modifier.padding(start = 4.dp),
                        MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            Column(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .then(if (scrolls) Modifier.scrollable() else Modifier)
            ) {
                if (header != null)
                    Column(
                        Modifier.fillMaxWidth()
                            .background(purple)
                            .then(sides)
                            .padding(top = 12.dp, bottom = 16.dp),
                        content = header,
                    )
                Column(sides.fillMaxWidth()) {
                    content()
                    if (!pinned) actions()
                }
            }
            if (pinned) Column(sides.fillMaxWidth()) { actions() }
        }
        nav?.invoke()
    }
}

@Composable fun Modifier.scrollable() = verticalScroll(rememberScrollState())

/** The four main places, at the bottom of each. */
@Composable
fun Tabs(at: String, open: (String) -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                )
            )
            .selectableGroup()
    ) {
        @Composable
        fun tab(icon: Int, filled: Int, label: Int, to: String) {
            val on = at == to
            val color =
                if (on) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f)
                    .selectable(on, role = Role.Tab) { open(to) }
                    .heightIn(min = 60.dp)
                    .padding(vertical = 6.dp),
                Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.background(
                            if (on) tint(R.color.track) else Color.Transparent,
                            RoundedCornerShape(16.dp),
                        )
                        .padding(horizontal = 18.dp, vertical = 3.dp)
                ) {
                    Icon(painterResource(if (on) filled else icon), null, tint = color)
                }
                // Four labels have to share the width, so they stop growing before one breaks in
                // two.
                val small = MaterialTheme.typography.bodySmall
                Text(
                    stringResource(label),
                    color = color,
                    style =
                        small.copy(
                            fontSize =
                                small.fontSize *
                                    (1.35f / LocalConfiguration.current.fontScale).coerceAtMost(1f)
                        ),
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        tab(R.drawable.ic_home, R.drawable.ic_home_on, R.string.home, "home")
        tab(R.drawable.ic_modes, R.drawable.ic_modes_on, R.string.modes, "modes")
        tab(R.drawable.ic_usage, R.drawable.ic_usage, R.string.usage, "usage")
        tab(R.drawable.ic_settings, R.drawable.ic_settings_on, R.string.settings, "settings")
    }
}

@Composable
fun Title(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineMedium,
) =
    Text(
        text,
        modifier.semantics { heading() },
        MaterialTheme.colorScheme.onBackground,
        style = style,
    )

@Composable
fun Soft(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) = Text(text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = style)

@Composable
fun Section(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier.semantics { heading() },
        MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.titleSmall,
    )

private val shape = RoundedCornerShape(16.dp)
private val size = Modifier.fillMaxWidth().heightIn(min = 56.dp)

@Composable
fun MainButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick,
        size,
        enabled,
        shape,
        ButtonDefaults.buttonColors(
            MaterialTheme.colorScheme.inverseSurface,
            MaterialTheme.colorScheme.inverseOnSurface,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }

@Composable
fun LineButton(text: String, onClick: () -> Unit) =
    OutlinedButton(
        onClick,
        size,
        shape = shape,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.onBackground),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
    }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), shape = shape) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelMedium,
            textDecoration = TextDecoration.Underline,
            textAlign = TextAlign.Center,
        )
    }

/**
 * An app with its icon, a line of text, and a [bar] that says the same in a picture. Without
 * [onClick] it is only information.
 */
@Composable
fun AppRow(
    pkg: String,
    name: String,
    value: String = "",
    detail: String = "",
    @StringRes action: Int = R.string.change_limit,
    onClick: (() -> Unit)? = null,
    bar: (@Composable () -> Unit)? = null,
) =
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
                else
                    Modifier.clickable(
                        onClickLabel = stringResource(action),
                        role = Role.Button,
                        onClick = onClick,
                    )
            )
            .heightIn(min = 60.dp)
            .padding(vertical = 9.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        AppIcon(pkg)
        Column(Modifier.weight(1f)) {
            // The value drops to its own line rather than squeezing a long name.
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(
                    name,
                    Modifier.padding(end = 12.dp).alignByBaseline(),
                    MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (value.isNotEmpty())
                    Text(
                        value,
                        Modifier.alignByBaseline(),
                        MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
            }
            if (bar != null) Box(Modifier.padding(vertical = 5.dp)) { bar() }
            if (detail.isNotEmpty()) Soft(detail, style = MaterialTheme.typography.bodySmall)
        }
    }

/** Rows that belong together, as one rounded block with a thin gap between them. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)),
        Arrangement.spacedBy(2.dp),
        content = content,
    )

/** One row of a [Group]: an icon, words, and whatever belongs at the [end]. */
@Composable
fun GroupRow(
    @DrawableRes icon: Int,
    title: String,
    body: String = "",
    onClick: (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {},
) =
    Row(
        Modifier.fillMaxWidth()
            .background(tint(R.color.surface))
            .then(
                if (onClick == null) Modifier
                else Modifier.clickable(role = Role.Button, onClick = onClick)
            )
            .heightIn(min = 62.dp)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        // Large text on a narrow screen needs the space more than the icon does.
        val room = LocalConfiguration.current.run { screenWidthDp / fontScale }
        if (room >= 260)
            Box(
                if (room < 340) Modifier
                else
                    Modifier.size(38.dp)
                        .background(
                            MaterialTheme.colorScheme.background,
                            RoundedCornerShape(12.dp),
                        ),
                Alignment.Center,
            ) {
                Icon(painterResource(icon), null, Modifier.size(24.dp), tint(R.color.time))
            }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 1.25.em),
            )
            if (body.isNotEmpty())
                Soft(body, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 1.3.em))
        }
        end()
    }

/**
 * A word on a filled shape at the end of a row. The whole row or the shape itself takes the tap.
 */
@Composable
fun Tag(text: String, color: Color, on: Color, modifier: Modifier = Modifier) =
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        Alignment.Center,
    ) {
        // Stops growing before it squeezes the words beside it.
        val style = MaterialTheme.typography.labelMedium
        Text(
            text,
            color = on,
            style =
                style.copy(
                    fontSize =
                        style.fontSize *
                            (1.35f / LocalConfiguration.current.fontScale).coerceAtMost(1f),
                    lineHeight = 1.25.em,
                ),
        )
    }

/** How much of something is used. The text beside it always says the same thing. */
@Composable
fun TimeBar(part: Float, modifier: Modifier = Modifier, height: Dp = 9.dp) =
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(tint(R.color.track))
    ) {
        if (part > 0)
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(part.coerceIn(0.02f, 1f))
                    .background(
                        tint(R.color.time),
                        RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp),
                    )
            )
    }

/** More pieces than this are too thin to count, so they become one bar. */
const val MOST_PIECES = 12

/** One piece for each open of the day. */
@Composable
fun PieceBar(used: Int, total: Int) =
    if (total !in 1..MOST_PIECES) TimeBar(used / total.coerceAtLeast(1).toFloat())
    else
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
            repeat(total) {
                Box(
                    Modifier.weight(1f)
                        .height(9.dp)
                        .background(
                            tint(if (it < used) R.color.time else R.color.track),
                            RoundedCornerShape(3.dp),
                        )
                )
            }
        }

/**
 * "10 h 30 min" with large numbers and small units, shrunk if needed so it always stays on one
 * line.
 */
@Composable
fun BigTime(
    minutes: Int,
    modifier: Modifier = Modifier,
    style: TextStyle,
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    val text = duration(minutes)
    BasicText(
        buildAnnotatedString {
            append(text)
            Regex("[^\\p{Nd}]+").findAll(text).forEach {
                addStyle(SpanStyle(fontSize = 0.5.em), it.range.first, it.range.last + 1)
            }
        },
        modifier,
        style.copy(color = color),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(20.sp, style.fontSize),
    )
}

@Composable fun roomForKeeper() = keeperHeight(LocalConfiguration.current)
