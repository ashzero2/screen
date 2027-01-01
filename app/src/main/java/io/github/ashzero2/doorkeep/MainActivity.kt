package io.github.ashzero2.doorkeep

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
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
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.ashzero2.doorkeep.core.Mode
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.changeLimit
import io.github.ashzero2.doorkeep.core.changeMode
import io.github.ashzero2.doorkeep.core.closeFor
import io.github.ashzero2.doorkeep.core.modeWaitsUntil
import io.github.ashzero2.doorkeep.core.mustWait
import io.github.ashzero2.doorkeep.core.restore
import io.github.ashzero2.doorkeep.ui.Access
import io.github.ashzero2.doorkeep.ui.AppPicker
import io.github.ashzero2.doorkeep.ui.Checklist
import io.github.ashzero2.doorkeep.ui.CloseFor
import io.github.ashzero2.doorkeep.ui.DoorScreen
import io.github.ashzero2.doorkeep.ui.FIRST_OWN_MODE
import io.github.ashzero2.doorkeep.ui.FirstApps
import io.github.ashzero2.doorkeep.ui.Guess
import io.github.ashzero2.doorkeep.ui.Home
import io.github.ashzero2.doorkeep.ui.Intro
import io.github.ashzero2.doorkeep.ui.Licences
import io.github.ashzero2.doorkeep.ui.LimitScreen
import io.github.ashzero2.doorkeep.ui.MessageScreen
import io.github.ashzero2.doorkeep.ui.ModeScreen
import io.github.ashzero2.doorkeep.ui.ModesScreen
import io.github.ashzero2.doorkeep.ui.Need
import io.github.ashzero2.doorkeep.ui.Note
import io.github.ashzero2.doorkeep.ui.Ready
import io.github.ashzero2.doorkeep.ui.RestoreDialog
import io.github.ashzero2.doorkeep.ui.Reveal
import io.github.ashzero2.doorkeep.ui.ScreenTheme
import io.github.ashzero2.doorkeep.ui.SettingsScreen
import io.github.ashzero2.doorkeep.ui.Tabs
import io.github.ashzero2.doorkeep.ui.UsageScreen
import io.github.ashzero2.doorkeep.ui.You
import io.github.ashzero2.doorkeep.ui.makerWithBattery
import io.github.ashzero2.doorkeep.ui.suggestedModes
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Everything the screens show, read together so they never disagree. */
private data class Snapshot(
    val state: State,
    val now: Now,
    val usage: Boolean,
    val overlay: Boolean,
    val note: Note?,
    /** The blocker has looked at the screen in the last moments, and nothing is wrong. */
    val working: Boolean,
) {
    val blocking
        get() = usage && overlay
}

/** Keeps an unsaved mode through rotation. */
private val modeSaver =
    Saver<Mode?, String>(
        { it?.toJson()?.toString().orEmpty() },
        { if (it.isEmpty()) null else JSONObject(it).toMode() },
    )

private val LICENCES =
    listOf(
        R.string.licence_headings to "LICENSE-familjen-grotesk.txt",
        R.string.licence_body to "LICENSE-atkinson-hyperlegible-next.txt",
        R.string.licence_android to "LICENSE-apache-2.0.txt",
        R.string.licence_gpl to "LICENSE-gpl-3.0.txt",
    )

/** Joins lines that were cut to fit 80 columns, so they can wrap to the screen instead. */
private fun unwrap(text: String) =
    text.replace(Regex("(?m)^ +"), "").replace(Regex("(?<=.{50})\\n(?=\\S)"), " ").trim()

/** What Settings has to say or ask, kept while the phone is rotated. */
class SettingsNews : ViewModel() {
    /** The result of saving or restoring. */
    var message by mutableStateOf<String?>(null)
    /** A backup that has been read and is waiting for the user's yes. */
    var backup by mutableStateOf<State?>(null)
}

class MainActivity : ComponentActivity() {
    private val news by viewModels<SettingsNews>()
    /** Counts returns to the app, because apps may have been installed in between. */
    private var visits by mutableIntStateOf(0)
    private lateinit var snapshot: MutableState<Snapshot>

    private fun read(): Snapshot {
        val state = Store.state(this) // first, because reading it can leave a note
        val now = now(this)
        val note = note()
        val looked = BlockerService.running?.lastHealth ?: 0
        return Snapshot(
            state,
            now,
            hasUsageAccess(this),
            Settings.canDrawOverlays(this),
            note,
            looked > 0 &&
                now.elapsed - looked < 2 * BlockerService.HEALTH_MS &&
                note !is Note.Stopped,
        )
    }

    /**
     * The one thing worth telling the user about keeping the blocker alive, most important first.
     */
    private fun note(): Note? {
        val prefs = Store.prefs(this)
        val stopped = prefs.getLong("stoppedMs", 0)
        val background = mayRunInBackground(this)
        return when {
            Store.saveFailed -> Note.NotSaved
            prefs.getBoolean("unreadable", false) -> Note.Unreadable
            stopped > 0 -> Note.Stopped(prefs.getLong("stoppedAt", 0), stopped, background)
            !background && !prefs.getBoolean("skipBackground", false) -> Note.Background
            !prefs.getBoolean("skipNotifications", false) && !canNotify() -> Note.Notifications
            else -> null
        }
    }

    private fun closeNote(note: Note) {
        Store.prefs(this)
            .edit()
            .apply {
                when (note) {
                    is Note.Stopped -> remove("stoppedAt").remove("stoppedMs")
                    Note.NotSaved -> {}
                    Note.Unreadable -> remove("unreadable")
                    Note.Background -> putBoolean("skipBackground", true)
                    Note.Notifications -> putBoolean("skipNotifications", true)
                }
            }
            .apply()
        snapshot.value = read()
    }

    private fun canNotify() =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    @SuppressLint("InlinedApi") // only asked for on Android 13 and later
    private fun askForNotifications() =
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

    private fun act(note: Note) {
        val intent =
            when {
                note == Note.Notifications -> return askForNotifications()
                note == Note.NotSaved -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                note is Note.Stopped && note.background ->
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com"))
                else -> askToRunInBackground(this)
            }
        open(intent)
        if (note is Note.Stopped) closeNote(note)
    }

    // Android stops showing the question after a "no", so don't keep offering it.
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            closeNote(Note.Notifications)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        snapshot = mutableStateOf(read())
        // Permissions change in Settings and counts change with time, so look again every second
        // while visible.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                visits++
                while (true) {
                    if (Store.saveFailed) Store.update(this@MainActivity) { it }
                    snapshot.value = read()
                    if (snapshot.value.blocking && BlockerService.running == null)
                        BlockerService.start(this@MainActivity)
                    delay(1_000)
                }
            }
        }
        setContent { ScreenTheme(snapshot.value.state.wallpaper) { Screens(snapshot.value) } }
    }

    private fun change(edit: (State) -> State) {
        val asked = Store.state(this).request
        Store.update(this, edit)
        if (Store.state(this).request != asked) BlockerService.running?.watchRequest()
        snapshot.value = read()
    }

    /**
     * The open screens, newest last: "intro", "guess", "look", "reveal", "you", "first",
     * "firstApps", "firstLimit", "access", "ready:<package>", "apps", "limit:<package>", "home",
     * "modes", "mode", "modeApps", "usage", "settings", "door", "message", "licences",
     * "closeFor:<mode id, or 0 for Block now>".
     */
    @Composable
    private fun Screens(s: Snapshot) {
        val context = LocalContext.current
        val prefs = Store.prefs(context)
        val today = s.now.local.toLocalDate()
        val limits = s.state.weekLimitsOn(today)
        var setUp by rememberSaveable { mutableStateOf(prefs.getBoolean("setUp", false)) }
        var stack by rememberSaveable {
            mutableStateOf(
                listOf(if (setUp) "home" else if (limits.isEmpty()) "intro" else "access")
            )
        }
        var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
        var guess by rememberSaveable { mutableIntStateOf(6) } // half hours
        val week by
            produceState<List<DayUse>?>(null, s.usage, today) {
                value =
                    if (s.usage) withContext(Dispatchers.IO) { usageByDay(context).orEmpty() }
                    else null
            }
        val average = remember(week) { week?.let(::averageDay) }
        val apps by
            produceState<List<AppInfo>?>(null, visits) {
                value = withContext(Dispatchers.IO) { limitableApps(context) }
            }
        val closed = s.state.closures(s.now).flatMap { it.apps }.toSet()
        val names =
            remember(limits.keys, closed) {
                (limits.keys + closed).filter(::isInstalled).associateWith { appLabel(context, it) }
            }
        var draft by rememberSaveable(stateSaver = modeSaver) { mutableStateOf<Mode?>(null) }
        val saved = s.state.modesAt(s.now.local)
        val suggested = suggestedModes()

        fun go(to: String) {
            stack = stack + to
        }
        fun back() {
            // A second tap can arrive before the screen has changed.
            if (stack.size > 1) stack = stack.dropLast(1)
        }
        fun home() {
            if (!setUp) {
                setUp = true
                prefs.edit().putBoolean("setUp", true).apply()
            }
            stack = listOf("home")
        }
        fun tab(to: String) {
            news.message = null
            stack = if (to == "home") listOf("home") else listOf("home", to)
        }
        BackHandler(stack.size > 1) { back() }

        val at = stack.last()
        val pkg = at.substringAfter(':', "")
        // Once a minute is enough: that is the smallest amount shown. Kept across tabs, so Home
        // never blinks.
        val hours by
            produceState<List<Long>?>(null, s.usage, s.now.local.minute, at == "home") {
                if (s.usage && at == "home")
                    value = withContext(Dispatchers.IO) { usageByHour(context) } ?: value
            }
        when (at.substringBefore(':')) {
            "intro" -> Intro { go("guess") }
            "guess" -> Guess(guess, { guess = it }, ::back) { go("look") }
            // Gives way to the answer as soon as the phone can tell, so Back returns to the guess.
            "look" ->
                if (s.usage) LaunchedEffect(Unit) { stack = stack.dropLast(1) + "reveal" }
                else
                    Access({ openPermission(true) }, ::openAppInfo) {
                        stack = stack.dropLast(1) + "you"
                    }
            "reveal" -> Reveal(guess * 30, average, ::back) { go("you") }
            "you" ->
                You(s.state.name, s.state.message, ::back, { go("first") }) { name, message ->
                    change { it.copy(name = name, message = message) }
                    go("first")
                }
            "door" -> DoorScreen(s.state, ::back, { go("message") }, ::change)
            "message" ->
                MessageScreen(s.state.message, ::back) { message ->
                    change { it.copy(message = message) }
                    back()
                }
            "first" ->
                FirstApps(
                    apps,
                    average.orEmpty(),
                    picked.toSet(),
                    ::back,
                    { picked = if (it in picked) picked - it else picked + it },
                    { go("firstApps") },
                    { go("firstLimit") },
                )
            "firstApps" ->
                AppPicker(
                    apps,
                    emptySet(),
                    ::back,
                    { picked = if (it in picked) picked - it else picked + it },
                    picked.toSet(),
                    done = ::back,
                )
            "firstLimit" ->
                LimitScreen(
                    picked.singleOrNull()?.let { appLabel(context, it) },
                    null,
                    average.orEmpty().filterKeys { it in picked },
                    { false },
                    ::back,
                    save = { limit ->
                        change { state ->
                            picked.fold(state) { a, p -> changeLimit(p, limit, a, now(context)) }
                        }
                        go("access")
                    },
                    remove = {},
                )
            "apps" -> AppPicker(apps, limits.keys, ::back, { go("limit:$it") })
            "limit" ->
                LimitScreen(
                    appLabel(context, pkg),
                    limits[pkg],
                    average.orEmpty().filterKeys { it == pkg },
                    { mustWait(pkg, it, s.state, s.now) },
                    ::back,
                    save = { limit ->
                        // Saving the same limit again must not call off a change that is waiting.
                        if (limit != limits[pkg])
                            change { changeLimit(pkg, limit, it, now(context)) }
                        home()
                    },
                    remove = {
                        // When it has to wait, stay here so the user sees that it ends tonight.
                        val waits = mustWait(pkg, null, s.state, s.now)
                        change { changeLimit(pkg, null, it, now(context)) }
                        if (!waits) home()
                    },
                    later = s.state.waitingOn(today)[pkg],
                    weekends = true,
                    keep = { limits[pkg]?.let { l -> change { changeLimit(pkg, l, it, s.now) } } },
                )
            "access" ->
                Checklist(
                    needs(s),
                    s.blocking,
                    ::openAppInfo,
                    { done -> change { it.copy(makerBattery = done) } },
                    if (setUp) ::back else null,
                    {
                        val first = limits.keys.firstOrNull()
                        if (setUp) back()
                        else if (first == null || !s.blocking) home()
                        else stack = listOf("ready:$first")
                    },
                )
            "ready" ->
                Ready(
                    s.state.name,
                    appLabel(context, pkg),
                    {
                        home()
                        openApp(pkg)
                    },
                    ::home,
                )
            "home" ->
                Home(
                    s.state,
                    s.now,
                    names,
                    hours,
                    average?.let { (it.values.sum() / 60_000).toInt() } ?: 0,
                    s.blocking,
                    s.working,
                    { go("limit:$it") },
                    { go("apps") },
                    { go("access") },
                    { go("closeFor:0") },
                    s.note,
                    ::act,
                    ::closeNote,
                ) {
                    Tabs("home", ::tab)
                }
            "modes" ->
                ModesScreen(
                    s.state,
                    s.now,
                    { id ->
                        draft =
                            saved[id]
                                ?: suggested.find { it.id == id }
                                ?: suggested[1].copy(
                                    id = maxOf(FIRST_OWN_MODE, (saved.keys.maxOrNull() ?: 0) + 1),
                                    name = "",
                                )
                        go("mode")
                    },
                ) {
                    Tabs("modes", ::tab)
                }
            "usage" -> {
                val times by
                    produceState<List<AppTime>?>(null, s.usage, s.now.local.minute) {
                        value = withContext(Dispatchers.IO) { appTimesToday(context).orEmpty() }
                    }
                UsageScreen(s.state, s.now, times, week, s.usage, { openPermission(true) }) {
                    Tabs("usage", ::tab)
                }
            }
            "settings" -> {
                SettingsScreen(
                    s.state,
                    s.now,
                    needs(s),
                    news.message,
                    version,
                    ::change,
                    { go("door") },
                    { go("access") },
                    save = {
                        news.message = null
                        saveBackup.launch("doorkeep-backup-$today.json")
                    },
                    restore = {
                        news.message = null
                        openBackup.launch(
                            arrayOf("application/json", "application/octet-stream", "text/plain")
                        )
                    },
                    source = {
                        open(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/ashzero2/screen"),
                            )
                        )
                    },
                    licences = { go("licences") },
                    saveLog = {
                        news.message = null
                        saveLog.launch("doorkeep-activity-$today.txt")
                    },
                    clearLog = {
                        EventLog.clear(context)
                        news.message = getString(R.string.log_cleared)
                    },
                ) {
                    Tabs("settings", ::tab)
                }
                news.backup?.let { b ->
                    RestoreDialog(b, { news.backup = null }) {
                        change { restore(b, it, now(context)) }
                        news.backup = null
                        val waiting =
                            Store.state(context).run {
                                waitingOn(today).isNotEmpty() ||
                                    waitingModesAt(s.now.local).isNotEmpty()
                            }
                        news.message =
                            getString(
                                if (waiting) R.string.backup_restored_waiting
                                else R.string.backup_restored
                            )
                    }
                }
            }
            "licences" ->
                Licences(
                    remember {
                        LICENCES.map { (title, file) ->
                            title to unwrap(assets.open(file).bufferedReader().readText())
                        }
                    },
                    ::back,
                )
            "mode" ->
                draft?.let { d ->
                    ModeScreen(
                        d,
                        saved[d.id],
                        s.state,
                        s.now,
                        ::back,
                        { draft = it },
                        { go("modeApps") },
                        save = {
                            change {
                                changeMode(d.id, d.copy(name = d.name.trim()), it, now(context))
                            }
                            back()
                        },
                        start = { go("closeFor:${d.id}") },
                        remove = {
                            // When it has to wait, stay here so the user sees when it goes.
                            val waits = modeWaitsUntil(d.id, null, s.state, s.now) != null
                            change { changeMode(d.id, null, it, now(context)) }
                            if (waits) draft = saved[d.id] else back()
                        },
                        keep = {
                            saved[d.id]?.let { m -> change { changeMode(d.id, m, it, s.now) } }
                        },
                    )
                }
            "modeApps" ->
                draft?.let { d ->
                    AppPicker(
                        apps,
                        emptySet(),
                        ::back,
                        { draft = d.copy(apps = if (it in d.apps) d.apps - it else d.apps + it) },
                        d.apps,
                        { draft = d.copy(apps = it) },
                        ::back,
                    )
                }
            "closeFor" -> {
                val mode = saved[pkg.toInt()]
                val labels =
                    remember(mode, limits.keys) {
                        (mode?.apps ?: limits.keys)
                            .filter(::isInstalled)
                            .map { appLabel(context, it) }
                            .sortedBy { it.lowercase() }
                    }
                CloseFor(
                    mode,
                    labels,
                    s.state.passesLeft(s.now),
                    s.state.requestWait > 0,
                    ::back,
                ) { minutes ->
                    change { closeFor(minutes, mode, it, now(context)) }
                    home()
                }
            }
        }
    }

    private val version by lazy {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    }

    private fun needs(s: Snapshot) =
        listOfNotNull(
            Need(
                R.drawable.ic_usage,
                getString(R.string.need_usage),
                getString(R.string.need_usage_body),
                s.usage,
            ) {
                openPermission(true)
            },
            Need(
                R.drawable.ic_layers,
                getString(R.string.need_overlay),
                getString(R.string.need_overlay_body),
                s.overlay,
                getString(R.string.need_overlay_find),
            ) {
                openPermission(false)
            },
            mayRunInBackground(this).let { on ->
                Need(
                    R.drawable.ic_battery,
                    getString(R.string.need_background),
                    getString(R.string.need_background_body),
                    on,
                ) {
                    open(
                        if (on) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        else askToRunInBackground(this)
                    )
                }
            },
            Need(
                R.drawable.ic_notifications,
                getString(R.string.need_notifications),
                getString(R.string.need_notifications_body),
                getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            ) {
                // Android shows its own question only until the first "no".
                if (!canNotify() && !Store.prefs(this).getBoolean("skipNotifications", false))
                    askForNotifications()
                else
                    open(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    )
            },
            makerWithBattery(Build.MANUFACTURER)?.let { maker ->
                Need(
                    R.drawable.ic_maker_battery,
                    getString(R.string.need_maker, maker),
                    getString(R.string.need_maker_body),
                    s.state.makerBattery,
                    manual = true,
                ) {
                    openAppInfo()
                }
            },
        )

    private val saveBackup =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri
            ->
            if (uri != null)
                lifecycleScope.launch {
                    val text = Store.state(this@MainActivity).toBackup(now(this@MainActivity))
                    val saved = write(uri, text)
                    news.message =
                        getString(if (saved) R.string.backup_saved else R.string.backup_not_saved)
                }
        }

    private val saveLog =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null)
                lifecycleScope.launch {
                    val text =
                        withContext(Dispatchers.IO) {
                            EventLog.tail(this@MainActivity, Int.MAX_VALUE).joinToString("\n")
                        }
                    news.message =
                        getString(
                            if (write(uri, text)) R.string.log_saved else R.string.log_not_saved
                        )
                }
        }

    /** Writes a file the user has chosen. False if it couldn't be saved there. */
    private suspend fun write(uri: Uri, text: String) =
        withContext(Dispatchers.IO) {
            try {
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                true
            } catch (_: Exception) {
                false
            }
        }

    private val openBackup =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                lifecycleScope.launch {
                    // Other apps supply this file, so anything can be wrong with it.
                    news.backup =
                        withContext(Dispatchers.IO) {
                            try {
                                val text =
                                    contentResolver
                                        .openInputStream(uri)!!
                                        .use { it.readNBytesCompat(1_000_000) }
                                        .decodeToString()
                                readBackup(text, neverLimited(this@MainActivity))
                            } catch (_: Exception) {
                                null
                            } catch (_: StackOverflowError) {
                                null // brackets nested thousands deep
                            }
                        }
                    if (news.backup == null) news.message = getString(R.string.backup_bad)
                }
        }

    /** Reads at most [max] bytes, so a huge file can't use up the memory. */
    private fun InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        while (out.size() <= max) out.write(
            buffer,
            0,
            read(buffer).also { if (it < 0) return out.toByteArray() },
        )
        throw IOException("too large")
    }

    /** Opens another app's screen, or App info where a phone doesn't have it. */
    private fun open(intent: Intent) =
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openAppInfo()
        }

    private fun isInstalled(pkg: String) = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun openApp(pkg: String) =
        packageManager.getLaunchIntentForPackage(pkg)?.let(::startActivity)

    private fun openPermission(usage: Boolean) {
        val action =
            if (usage) Settings.ACTION_USAGE_ACCESS_SETTINGS
            else Settings.ACTION_MANAGE_OVERLAY_PERMISSION
        // Some phones open our own row when given the package; others only accept the plain list.
        try {
            startActivity(Intent(action, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(action))
        }
    }

    private fun openAppInfo() =
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        )
}
