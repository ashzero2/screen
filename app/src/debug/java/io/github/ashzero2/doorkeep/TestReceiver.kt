package io.github.ashzero2.doorkeep

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.ashzero2.doorkeep.core.Deadline
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.Mode
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.Timed
import java.time.DayOfWeek
import java.time.LocalTime

/** Lets the measuring script set rules over adb. Debug builds only. */
class TestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("stop", false)) {
            context.stopService(Intent(context, BlockerService::class.java))
            return
        }
        val opens = intent.getIntExtra("opens", 10)
        val minutes = intent.getIntExtra("minutes", 1)
        val block = intent.getIntExtra("blockSeconds", 0)
        val schedule = intent.getStringExtra("schedule")?.split("-")?.map(LocalTime::parse)
        Store.update(context) {
            val limits =
                intent
                    .getStringExtra("apps")
                    .orEmpty()
                    .split(",")
                    .filter { it.isNotEmpty() }
                    .associate { app ->
                        // "package" uses the shared numbers; "package:opens:minutes" sets its own.
                        val part = app.split(":")
                        part[0] to
                            if (part.size == 3) Limit(part[1].toInt(), part[2].toInt())
                            else Limit(opens, minutes)
                    }
            State(
                limits = limits,
                modes =
                    schedule
                        ?.let { (a, b) ->
                            mapOf(
                                9 to Mode(9, "Test", limits.keys, DayOfWeek.entries.toSet(), a, b)
                            )
                        }
                        .orEmpty(),
                // No wait unless a test asks for one, so the other scripts stay quick.
                wait = intent.getIntExtra("wait", 0),
                warn = intent.getIntExtra("warn", 2),
                opensDay = now(context).local.toLocalDate(),
                passesUsed = intent.getIntExtra("passesUsed", 0),
                requestWait = intent.getIntExtra("requestWait", 1),
                name = intent.getStringExtra("name").orEmpty(),
                message = intent.getStringExtra("message").orEmpty(),
                timed =
                    if (block > 0)
                        listOf(
                            Timed(0, "", limits.keys, Deadline.after(now(context), block * 1000L))
                        )
                    else emptyList(),
            )
        }
        EventLog.add(context, "RULES SET")
    }
}
