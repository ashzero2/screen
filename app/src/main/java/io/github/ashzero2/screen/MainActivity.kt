package io.github.ashzero2.screen

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.ashzero2.screen.core.*
import io.github.ashzero2.screen.core.State
import io.github.ashzero2.screen.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the screens show, read together so they never disagree. */
private data class Snapshot(val state: State, val now: Now, val usage: Boolean, val overlay: Boolean) {
    val blocking get() = usage && overlay
}

class MainActivity : ComponentActivity() {
    private lateinit var snapshot: MutableState<Snapshot>

    private fun read() = Snapshot(Store.state(this), now(this), hasUsageAccess(this), Settings.canDrawOverlays(this))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        snapshot = mutableStateOf(read())
        // Permissions change in Settings and counts change with time, so look again every second while visible.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    snapshot.value = read()
                    if (snapshot.value.blocking && BlockerService.running == null) BlockerService.start(this@MainActivity)
                    delay(1_000)
                }
            }
        }
        setContent { ScreenTheme { Screens(snapshot.value) } }
    }

    private fun change(edit: (State) -> State) {
        Store.update(this, edit)
        snapshot.value = read()
    }

    /** The open screens, newest last: "welcome", "apps", "limit:<package>", "access", "ready:<package>", "home". */
    @Composable
    private fun Screens(s: Snapshot) {
        val context = LocalContext.current
        val prefs = Store.prefs(context)
        val today = s.now.local.toLocalDate()
        val limits = s.state.limitsOn(today)
        var setUp by rememberSaveable { mutableStateOf(prefs.getBoolean("setUp", false)) }
        var stack by rememberSaveable { mutableStateOf(listOf(if (setUp) "home" else if (limits.isEmpty()) "welcome" else "access")) }
        var picked by rememberSaveable { mutableStateOf<String?>(null) }
        val apps by produceState<List<AppInfo>?>(null) { value = withContext(Dispatchers.IO) { limitableApps(context) } }
        val names = remember(limits.keys) { limits.keys.filter(::isInstalled).associateWith { appLabel(context, it) } }

        fun go(to: String) { stack = stack + to }
        fun back() { stack = stack.dropLast(1) }
        fun home() {
            if (!setUp) { setUp = true; prefs.edit().putBoolean("setUp", true).apply() }
            stack = listOf("home")
        }
        BackHandler(stack.size > 1) { back() }

        val at = stack.last()
        val pkg = at.substringAfter(':', "")
        when (at.substringBefore(':')) {
            "welcome" -> Welcome(apps, picked, { picked = it }, { go("apps") }, { go("limit:$it") })
            "apps" -> AppPicker(apps, limits.keys, ::back) { if (setUp) go("limit:$it") else { picked = it; back() } }
            "limit" -> LimitScreen(appLabel(context, pkg), limits[pkg], { mustWait(pkg, it, s.state, s.now) }, ::back,
                save = { limit ->
                    change { changeLimit(pkg, limit, it, now(context)) }
                    if (setUp) home() else go("access")
                },
                remove = { change { changeLimit(pkg, null, it, now(context)) }; home() })
            "access" -> if (s.blocking) LaunchedEffect(Unit) {
                val first = limits.keys.firstOrNull()
                if (setUp || first == null) home() else stack = listOf("ready:$first")
            } else Access(!s.usage, { openPermission(!s.usage) }, ::openAppInfo, ::home)
            "ready" -> Ready(appLabel(context, pkg), { home(); openApp(pkg) }, ::home)
            "home" -> Home(s.state, s.now, names, s.blocking, { go("limit:$it") }, { go("apps") }, { go("access") })
        }
    }

    private fun isInstalled(pkg: String) = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun openApp(pkg: String) = packageManager.getLaunchIntentForPackage(pkg)?.let(::startActivity)

    private fun openPermission(usage: Boolean) {
        val action = if (usage) Settings.ACTION_USAGE_ACCESS_SETTINGS else Settings.ACTION_MANAGE_OVERLAY_PERMISSION
        // Some phones open our own row when given the package; others only accept the plain list.
        try {
            startActivity(Intent(action, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(action))
        }
    }

    private fun openAppInfo() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
}
