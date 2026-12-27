package io.github.ashzero2.doorkeep.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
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

/** Setup, step 1: one app to start with. */
@Composable
fun Welcome(apps: List<AppInfo>?, picked: String?, pick: (String) -> Unit, showAll: () -> Unit, next: (String) -> Unit) {
    val short = remember(apps) { apps?.let { it.common().ifEmpty { it.take(6) } } }
    // An app chosen from the full list joins the short one.
    val shown = short?.let { s -> s + apps.orEmpty().filter { it.pkg == picked && it !in s } }
    val chosen = picked ?: shown?.firstOrNull()?.pkg
    Page(bottom = {
        Soft(stringResource(R.string.welcome_promise), Modifier.fillMaxWidth().padding(bottom = 8.dp))
        if (chosen != null) MainButton(stringResource(R.string.next)) { next(chosen) }
    }) {
        Title(stringResource(R.string.welcome_title), Modifier.padding(top = 16.dp))
        Soft(stringResource(R.string.welcome_body), Modifier.padding(top = 12.dp, bottom = 16.dp))
        Column(Modifier.selectableGroup()) {
            shown?.forEach { app ->
                Row(Modifier.fillMaxWidth().selectable(app.pkg == chosen, role = Role.RadioButton) { pick(app.pkg) }.heightIn(min = 60.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    RadioButton(app.pkg == chosen, null)
                    AppIcon(app.pkg)
                    Text(app.name, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (shown != null) QuietButton(stringResource(R.string.show_all), Modifier.offset(x = (-12).dp), showAll)
    }
}

/**
 * The full list. [limited] apps are left out because they already have a limit.
 * With [picked] it has checkboxes for choosing several, and [done] confirms them.
 */
@Composable
fun AppPicker(
    apps: List<AppInfo>?, limited: Set<String>, back: () -> Unit, pick: (String) -> Unit,
    picked: Set<String>? = null, pickAll: (Set<String>) -> Unit = {}, done: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = apps?.filter { it.pkg !in limited && it.name.contains(query.trim(), ignoreCase = true) }
    Page(back, scrolls = false, bottom = {
        if (picked != null) MainButton(pluralStringResource(R.plurals.apps_done, picked.size, picked.size), done)
    }) {
        Title(stringResource(if (picked == null) R.string.apps_title else R.string.apps_title_many), style = if (isCompact()) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true,
            label = { Text(stringResource(R.string.apps_search)) }, shape = RoundedCornerShape(18.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colorResource(R.color.field), unfocusedContainerColor = colorResource(R.color.field)))
        LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
            if (shown != null && shown.isEmpty()) item {
                Soft(if (query.isBlank()) stringResource(R.string.apps_none_left) else stringResource(R.string.apps_none, query.trim()),
                    Modifier.padding(vertical = 16.dp))
            }
            if (picked != null && apps != null && query.isBlank()) item {
                val all = apps.map { it.pkg }.toSet()
                val every = picked.containsAll(all)
                QuietButton(stringResource(if (every) R.string.apps_clear else R.string.apps_all), Modifier.offset(x = (-12).dp)) { pickAll(if (every) emptySet() else all) }
            }
            items(shown.orEmpty(), key = { it.pkg }) { app ->
                val tap = if (picked == null) Modifier.clickable(role = Role.Button) { pick(app.pkg) }
                    else Modifier.toggleable(app.pkg in picked, role = Role.Checkbox) { pick(app.pkg) }
                Row(Modifier.fillMaxWidth().then(tap).heightIn(min = 60.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    if (picked != null) Checkbox(app.pkg in picked, null)
                    AppIcon(app.pkg)
                    Text(app.name, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Soft(stringResource(R.string.apps_always_open), Modifier.padding(top = 12.dp), MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AppIcon(pkg: String) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 36.dp.roundToPx() }
    val icon by produceState<Bitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) { runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(px, px) }.getOrNull() }
    }
    Box(Modifier.size(36.dp)) { icon?.let { Image(it.asImageBitmap(), null) } }
}
