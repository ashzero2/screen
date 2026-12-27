package io.github.ashzero2.screen

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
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
import org.json.JSONObject

/** Everything the screens show, read together so they never disagree. */
private data class Snapshot(val state: State, val now: Now, val usage: Boolean, val overlay: Boolean, val note: Note?) {
    val blocking get() = usage && overlay
}

/** Keeps an unsaved mode through rotation. */
private val modeSaver = Saver<Mode?, String>({ it?.toJson()?.toString().orEmpty() }, { if (it.isEmpty()) null else JSONObject(it).toMode() })

class MainActivity : ComponentActivity() {
    private lateinit var snapshot: MutableState<Snapshot>

    private fun read() = Snapshot(Store.state(this), now(this), hasUsageAccess(this), Settings.canDrawOverlays(this), note())

    /** The one thing worth telling the user about keeping the blocker alive, most important first. */
    private fun note(): Note? {
        val prefs = Store.prefs(this)
        val stopped = prefs.getLong("stoppedMs", 0)
        val background = mayRunInBackground(this)
        return when {
            stopped > 0 -> Note.Stopped(prefs.getLong("stoppedAt", 0), stopped, background)
            !background && !prefs.getBoolean("skipBackground", false) -> Note.Background
            Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("skipNotifications", false) &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> Note.Notifications
            else -> null
        }
    }

    private fun closeNote(note: Note) {
        Store.prefs(this).edit().apply {
            when (note) {
                is Note.Stopped -> remove("stoppedAt").remove("stoppedMs")
                Note.Background -> putBoolean("skipBackground", true)
                Note.Notifications -> putBoolean("skipNotifications", true)
            }
        }.apply()
        snapshot.value = read()
    }

    @SuppressLint("InlinedApi") // the notifications note only exists on Android 13 and later
    private fun act(note: Note) {
        val intent = when {
            note == Note.Notifications -> return askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            note is Note.Stopped && note.background -> Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com"))
            else -> askToRunInBackground(this)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openAppInfo()
        }
        if (note is Note.Stopped) closeNote(note)
    }

    // Android stops showing the question after a "no", so don't keep offering it.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { closeNote(Note.Notifications) }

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

    /**
     * The open screens, newest last: "welcome", "apps", "limit:<package>", "access", "ready:<package>",
     * "home", "modes", "mode", "modeApps", "closeFor:<mode id, or 0 for Block now>". */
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
        val closed = s.state.closures(s.now).flatMap { it.apps }.toSet()
        val names = remember(limits.keys, closed) { (limits.keys + closed).filter(::isInstalled).associateWith { appLabel(context, it) } }
        var draft by rememberSaveable(stateSaver = modeSaver) { mutableStateOf<Mode?>(null) }
        val saved = s.state.modesAt(s.now.local)
        val suggested = suggestedModes()

        fun go(to: String) { stack = stack + to }
        fun back() { stack = stack.dropLast(1) }
        fun home() {
            if (!setUp) { setUp = true; prefs.edit().putBoolean("setUp", true).apply() }
            stack = listOf("home")
        }
        fun tab(to: String) { stack = if (to == "home") listOf("home") else listOf("home", to) }
        BackHandler(stack.size > 1) { back() }

        val at = stack.last()
        val pkg = at.substringAfter(':', "")
        when (at.substringBefore(':')) {
            "welcome" -> Welcome(apps, picked, { picked = it }, { go("apps") }, { go("limit:$it") })
            "apps" -> AppPicker(apps, limits.keys, ::back, { if (setUp) go("limit:$it") else { picked = it; back() } })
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
            "home" -> Home(s.state, s.now, names, s.blocking, { go("limit:$it") }, { go("apps") }, { go("access") },
                { go("closeFor:0") }, s.note, ::act, ::closeNote) { Tabs(false, ::tab) }
            "modes" -> ModesScreen(s.state, s.now, { id ->
                draft = saved[id] ?: suggested.find { it.id == id }
                    ?: suggested[1].copy(id = maxOf(FIRST_OWN_MODE, (saved.keys.maxOrNull() ?: 0) + 1), name = "")
                go("mode")
            }) { Tabs(true, ::tab) }
            "mode" -> draft?.let { d ->
                ModeScreen(d, saved[d.id], s.state, s.now, ::back, { draft = it }, { go("modeApps") },
                    save = { change { changeMode(d.id, d.copy(name = d.name.trim()), it, now(context)) }; back() },
                    start = { go("closeFor:${d.id}") },
                    remove = { change { changeMode(d.id, null, it, now(context)) }; back() })
            }
            "modeApps" -> draft?.let { d ->
                AppPicker(apps, emptySet(), ::back, { draft = d.copy(apps = if (it in d.apps) d.apps - it else d.apps + it) },
                    d.apps, { draft = d.copy(apps = it) }, ::back)
            }
            "closeFor" -> {
                val mode = saved[pkg.toInt()]
                val labels = remember(mode, limits.keys) {
                    (mode?.apps ?: limits.keys).filter(::isInstalled).map { appLabel(context, it) }.sortedBy { it.lowercase() }
                }
                CloseFor(mode, labels, s.state.passesLeft(s.now), ::back) { minutes ->
                    change { closeFor(minutes, mode, it, now(context)) }
                    home()
                }
            }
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
