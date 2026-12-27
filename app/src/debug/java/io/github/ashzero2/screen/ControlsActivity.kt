package io.github.ashzero2.screen

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.ashzero2.screen.core.*
import java.time.LocalTime

/** Plain controls for trying the blocker before its real screens exist. Debug builds only. */
class ControlsActivity : Activity() {
    private lateinit var column: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(column) })
    }

    override fun onResume() {
        super.onResume()
        if (canBlock(this) && BlockerService.running == null) BlockerService.start(this)
        render()
    }

    private fun text(value: String, size: Float = 15f) =
        column.addView(TextView(this).apply { text = value; textSize = size; setPadding(0, 16, 0, 16) })

    private fun button(value: String, action: () -> Unit) =
        column.addView(Button(this).apply { text = value; isAllCaps = false; setOnClickListener { action() } })

    private fun change(edit: (State) -> State) { Store.update(this, edit); render() }

    private fun render() {
        column.removeAllViews()
        val state = Store.state(this)
        val now = now(this)
        text(if (canBlock(this)) "Blocking is on" else "Blocking is off: finish the steps below", 22f)
        if (!hasUsageAccess(this)) button("1. Allow usage access") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        if (!Settings.canDrawOverlays(this)) button("2. Allow display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            button("Optional: show status notification") { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) }
        button("Optional: battery settings") { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }

        text("Limited apps", 18f)
        state.limits.forEach { (pkg, l) ->
            text("${appLabel(this, pkg)}: ${state.opensUsed(pkg, now)} of ${l.opens} opens used, ${l.minutes} min each")
        }
        button("Choose apps", ::chooseApps)
        button("Change limit", ::chooseLimit)
        button("Reset today's opens") { change { it.copy(opens = emptyMap(), grants = emptyMap()) } }

        text("Block Now", 18f)
        val left = state.blockNow?.remaining(now) ?: 0
        if (left > 0) text("On for ${left / 1000} more seconds")
        button("Block for 2 min") { change { it.copy(blockNow = Deadline.after(now(this), 120_000)) } }

        text("Schedule", 18f)
        val s = state.schedule
        if (s != null) {
            text("Closed from ${s.start} to ${s.end}")
            button("Remove schedule") { change { it.copy(schedule = null) } }
        } else button("Set schedule") { pickTime { start -> pickTime { end -> change { it.copy(schedule = Schedule(start, end)) } } } }

        text("Time used today", 18f)
        val usage = usageToday(this)
        if (usage == null) text("Android could not provide usage right now")
        else usage.entries.sortedByDescending { it.value }.take(8).forEach { (pkg, ms) ->
            text("${appLabel(this, pkg)}: ${ms / 60_000} min ${ms / 1000 % 60} s")
        }

        text("Log", 18f)
        button("Share log") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, EventLog.tail(this, 500).joinToString("\n")), "Share log"))
        }
        text(EventLog.tail(this, 25).asReversed().joinToString("\n"), 12f)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) = render()

    private fun pickTime(done: (LocalTime) -> Unit) =
        TimePickerDialog(this, { _, h, m -> done(LocalTime.of(h, m)) }, 9, 0, true).show()

    private fun chooseApps() {
        val essential = essentialApps(this)
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }.distinct().filter { it !in essential }
            .map { it to appLabel(this, it) }.sortedBy { it.second.lowercase() }
        val limits = Store.state(this).limits
        val picked = BooleanArray(apps.size) { apps[it].first in limits }
        AlertDialog.Builder(this).setTitle("Limit these apps")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), picked) { _, i, on -> picked[i] = on }
            .setPositiveButton("Save") { _, _ ->
                val limit = limits.values.firstOrNull() ?: Limit(10, 5)
                change { it.copy(limits = apps.filterIndexed { i, _ -> picked[i] }.associate { (pkg, _) -> pkg to limit }) }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun chooseLimit() {
        val current = Store.state(this).limits.values.firstOrNull() ?: return text("Choose an app first.")
        fun field(hint: String, value: Int) = EditText(this).apply {
            this.hint = hint; inputType = InputType.TYPE_CLASS_NUMBER; setText(value.toString()); contentDescription = hint
        }
        val opens = field("Opens a day", current.opens)
        val minutes = field("Minutes each", current.minutes)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 0); addView(opens); addView(minutes) }
        AlertDialog.Builder(this).setTitle("Opens a day, then minutes each").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val limit = Limit((opens.text.toString().toIntOrNull() ?: current.opens).coerceAtLeast(1),
                    (minutes.text.toString().toIntOrNull() ?: current.minutes).coerceAtLeast(1))
                change { s -> s.copy(limits = s.limits.mapValues { limit }) }
            }.setNegativeButton("Cancel", null).show()
    }
}
