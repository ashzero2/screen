package io.github.ashzero2.screen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.ashzero2.screen.core.*
import java.time.LocalTime

/** Lets the measuring script set rules over adb. Debug builds only. */
class TestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val opens = intent.getIntExtra("opens", 10)
        val minutes = intent.getIntExtra("minutes", 1)
        val block = intent.getIntExtra("blockSeconds", 0)
        val schedule = intent.getStringExtra("schedule")?.split("-")?.map(LocalTime::parse)
        Store.update(context) {
            State(
                limits = intent.getStringExtra("apps").orEmpty().split(",").filter { it.isNotEmpty() }.associate { app ->
                    // "package" uses the shared numbers; "package:opens:minutes" sets its own.
                    val part = app.split(":")
                    part[0] to if (part.size == 3) Limit(part[1].toInt(), part[2].toInt()) else Limit(opens, minutes)
                },
                schedule = schedule?.let { (a, b) -> Schedule(a, b) },
                blockNow = if (block > 0) Deadline.after(now(context), block * 1000L) else null,
            )
        }
        EventLog.add(context, "RULES SET")
    }
}
