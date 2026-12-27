package io.github.ashzero2.screen.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ashzero2.screen.R

/** The doorkeeper in each of its moods. */
enum class Keeper(@DrawableRes val art: Int) {
    ASLEEP(R.drawable.keeper_closed), ASKING(R.drawable.keeper_ajar),
    HAPPY(R.drawable.keeper_open), WATCHING(R.drawable.keeper_watching),
}

/** Decorative: the text beside it always says the same thing. */
@Composable
fun KeeperArt(mood: Keeper, width: Dp, modifier: Modifier = Modifier) = Image(
    painterResource(mood.art), contentDescription = null, modifier.width(width).aspectRatio(248f / 272f))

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
