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
            } catch (e: IOException) {
                file.failWrite(out)
                EventLog.add(context, "SAVE FAILED ${e.message}")
            }
            cached = next
        }

    /** The user chose to open [pkg]: spend one open and start its session. */
    fun open(context: Context, pkg: String) {
        update(context) { openApp(pkg, it, now(context)) }
        EventLog.add(context, "OPENED $pkg")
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
            EventLog.add(context, "STATE UNREADABLE ${e.message}")
            State()
        }
    }
}

/** What the blocker did, kept on the phone. */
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

    @Synchronized
    fun tail(context: Context, count: Int): List<String> =
        file(context).takeIf { it.exists() }?.readLines()?.takeLast(count).orEmpty()
}
