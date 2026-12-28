package io.github.ashzero2.doorkeep.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.ashzero2.doorkeep.AppInfo
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.common
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Setup: the apps to limit. [average] has the usual daily milliseconds in each app, and is empty
 * when the phone can't tell.
 */
@Composable
fun FirstApps(
    apps: List<AppInfo>?,
    average: Map<String, Long>,
    picked: Set<String>,
    back: () -> Unit,
    pick: (String) -> Unit,
    showAll: () -> Unit,
    next: () -> Unit,
) {
    // The apps the user really spends time in come first, topped up with the usual suspects.
    val short =
        remember(apps, average) {
            apps?.let { all ->
                val used =
                    all.filter { (average[it.pkg] ?: 0) >= 60_000 }
                        .sortedByDescending { average[it.pkg] }
                (used.take(6) + all.common() + all.take(6))
                    .distinct()
                    .take(maxOf(6, used.size.coerceAtMost(6)))
            }
        }
    // Apps chosen from the full list join the short one.
    val shown = short?.let { s -> s + apps.orEmpty().filter { it.pkg in picked && it !in s } }
    Page(
        back,
        bottom = {
            if (picked.isEmpty())
                Soft(stringResource(R.string.first_apps_none), Modifier.fillMaxWidth())
            else MainButton(stringResource(R.string.next), onClick = next)
        },
    ) {
        Title(stringResource(R.string.welcome_title))
        Soft(stringResource(R.string.welcome_body), Modifier.padding(top = 12.dp, bottom = 16.dp))
        shown?.forEach { app ->
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(app.pkg in picked, role = Role.Checkbox) { pick(app.pkg) }
                    .heightIn(min = 60.dp)
                    .padding(vertical = 8.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically,
            ) {
                AppIcon(app.pkg)
                Column(Modifier.weight(1f)) {
                    Text(
                        app.name,
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    average[app.pkg]
                        ?.takeIf { it >= 60_000 }
                        ?.let {
                            TimeBar(
                                it / average.values.max().toFloat(),
                                Modifier.padding(vertical = 5.dp),
                            )
                            Soft(
                                stringResource(R.string.a_day, duration((it / 60_000).toInt())),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                }
                Checkbox(app.pkg in picked, null)
            }
        }
        if (shown != null)
            QuietButton(stringResource(R.string.show_all), Modifier.offset(x = (-12).dp), showAll)
    }
}

/**
 * The full list. [limited] apps are left out because they already have a limit. With [picked] it
 * has checkboxes for choosing several, and [done] confirms them.
 */
@Composable
fun AppPicker(
    apps: List<AppInfo>?,
    limited: Set<String>,
    back: () -> Unit,
    pick: (String) -> Unit,
    picked: Set<String>? = null,
    pickAll: ((Set<String>) -> Unit)? = null,
    done: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = apps?.filter {
        it.pkg !in limited && it.name.contains(query.trim(), ignoreCase = true)
    }
    Page(
        back,
        scrolls = false,
        bottom = {
            if (picked != null)
                MainButton(
                    if (pickAll == null) stringResource(R.string.done)
                    else pluralStringResource(R.plurals.apps_done, picked.size, picked.size),
                    onClick = done,
                )
        },
    ) {
        Title(
            stringResource(
                if (picked == null) R.string.apps_title
                else if (pickAll == null) R.string.apps_title_first else R.string.apps_title_many
            ),
            style =
                if (isCompact()) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.headlineMedium,
        )
        OutlinedTextField(
            query,
            { query = it },
            Modifier.fillMaxWidth().padding(top = 16.dp),
            singleLine = true,
            label = { Text(stringResource(R.string.apps_search)) },
            shape = RoundedCornerShape(16.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = tint(R.color.surface),
                    unfocusedContainerColor = tint(R.color.surface),
                ),
        )
        LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
            if (shown != null && shown.isEmpty())
                item {
                    Soft(
                        if (query.isBlank()) stringResource(R.string.apps_none_left)
                        else stringResource(R.string.apps_none, query.trim()),
                        Modifier.padding(vertical = 16.dp),
                    )
                }
            if (picked != null && pickAll != null && apps != null && query.isBlank())
                item {
                    val all = apps.map { it.pkg }.toSet()
                    val every = picked.containsAll(all)
                    QuietButton(
                        stringResource(if (every) R.string.apps_clear else R.string.apps_all),
                        Modifier.offset(x = (-12).dp),
                    ) {
                        pickAll(if (every) emptySet() else all)
                    }
                }
            items(shown.orEmpty(), key = { it.pkg }) { app ->
                val tap =
                    if (picked == null) Modifier.clickable(role = Role.Button) { pick(app.pkg) }
                    else
                        Modifier.toggleable(app.pkg in picked, role = Role.Checkbox) {
                            pick(app.pkg)
                        }
                Row(
                    Modifier.fillMaxWidth().then(tap).heightIn(min = 60.dp),
                    Arrangement.spacedBy(16.dp),
                    Alignment.CenterVertically,
                ) {
                    if (picked != null) Checkbox(app.pkg in picked, null)
                    AppIcon(app.pkg)
                    Text(
                        app.name,
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
        Soft(
            stringResource(R.string.apps_always_open),
            Modifier.padding(top = 12.dp),
            MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun AppIcon(pkg: String) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 36.dp.roundToPx() }
    val icon by
        produceState<Bitmap?>(null, pkg) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(px, px) }
                        .getOrNull()
                }
        }
    Box(Modifier.size(36.dp)) { icon?.let { Image(it.asImageBitmap(), null) } }
}
