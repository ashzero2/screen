package io.github.ashzero2.doorkeep

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.askFor
import io.github.ashzero2.doorkeep.core.openApp
import io.github.ashzero2.doorkeep.core.openRequested
import io.github.ashzero2.doorkeep.core.stopAsking
import io.github.ashzero2.doorkeep.core.usePass
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONObject

fun now(context: Context) =
    Now(
        wall = System.currentTimeMillis(),
        elapsed = SystemClock.elapsedRealtime(),
        boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
        local = LocalDateTime.now(),
    )

/** The rules and today's progress. One JSON file, written on every change. */
object Store {
    @Volatile private var cached: State? = null

    /** True while the newest rules are only in memory and would be lost in a restart. */
    @Volatile
    var saveFailed = false
        private set

    fun state(context: Context): State =
        cached
            ?: synchronized(this) {
                cached ?: read(context).also { cached = it }
            }

    fun update(context: Context, change: (State) -> State) =
        synchronized(this) {
            val next = change(state(context))
            val file = file(context)
            var out: FileOutputStream? = null
            try {
                out = file.startWrite()
                out.write(next.toJson().toString().toByteArray())
                file.finishWrite(out)
                saveFailed = false
            } catch (e: IOException) {
                file.failWrite(out)
                // Home retries every second, so only the first failure is worth a line.
                if (!saveFailed) EventLog.add(context, "SAVE FAILED ${e.message}")
                saveFailed = true
            }
            cached = next
        }

    /** The user chose to open [pkg] for [minutes], or for all there is when null. */
    fun open(context: Context, pkg: String, minutes: Int? = null) {
        update(context) { openApp(pkg, it, now(context), minutes) }
        EventLog.add(context, "OPENED $pkg" + minutes?.let { " for $it min" }.orEmpty())
    }

    /** The user spent an emergency pass on [pkg]. */
    fun pass(context: Context, pkg: String) {
        update(context) { usePass(pkg, it, now(context)) }
        EventLog.add(context, "PASS $pkg")
    }

    /** The user still needs [pkg] with no passes left: start the wait. */
    fun ask(context: Context, pkg: String) {
        update(context) { askFor(pkg, it, now(context)) }
        EventLog.add(context, "ASKED $pkg")
        BlockerService.running?.watchRequest()
    }

    fun stopAsking(context: Context) {
        update(context) { stopAsking(it) }
        BlockerService.running?.watchRequest()
    }

    /** The user opened [pkg] after waiting for it. */
    fun openRequested(context: Context, pkg: String) {
        update(context) { openRequested(pkg, it, now(context)) }
        EventLog.add(context, "OPENED $pkg after waiting")
        BlockerService.running?.watchRequest()
    }

    /** Small facts about the service, not the user's rules. */
    fun prefs(context: Context) = context.getSharedPreferences("service", Context.MODE_PRIVATE)!!

    // AtomicFile keeps the previous version if the phone dies during a write.
    private fun file(context: Context) = AtomicFile(File(context.filesDir, "state.json"))

    private fun read(context: Context): State {
        val text =
            try {
                file(context).readFully().decodeToString()
            } catch (_: FileNotFoundException) {
                return State()
            }
        return try {
            JSONObject(text).toState()
        } catch (e: Exception) {
            // Crashing here would stop all blocking, so start clean and keep the unreadable file.
            try {
                File(context.filesDir, "state.unreadable.json").writeText(text)
            } catch (_: IOException) {
                // No room for the copy.
            }
            prefs(context).edit().putBoolean("unreadable", true).apply()
            EventLog.add(context, "STATE UNREADABLE ${e.message}")
            State()
        }
    }
}

/** What the blocker did in the past week, kept on the phone. Every line starts with its time. */
object EventLog {
    private fun file(context: Context) = File(context.filesDir, "events.log")

    @Synchronized
    fun add(context: Context, line: String) {
        try {
            file(context)
                .apply { if (length() > 2_000_000) delete() }
                .appendText("${LocalDateTime.now()} $line\n")
        } catch (_: IOException) {
            // A full phone must not stop the blocking.
        }
    }

    private var trimmed: LocalDate? = null

    /** Drops lines older than a week, once a day. */
    @Synchronized
    fun trim(context: Context, today: LocalDate) {
        if (trimmed == today) return
        trimmed = today
        val from = today.minusDays(7).toString()
        try {
            val file = file(context).takeIf { it.exists() } ?: return
            val lines = file.readLines()
            val kept = lines.filter { it >= from }
            if (kept.size < lines.size) file.writeText(kept.joinToString("") { "$it\n" })
        } catch (_: IOException) {
            // It can wait until tomorrow.
        }
    }

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }

    @Synchronized
    fun tail(context: Context, count: Int): List<String> =
        file(context).takeIf { it.exists() }?.readLines()?.takeLast(count).orEmpty()
}
