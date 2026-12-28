package io.github.ashzero2.doorkeep

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.ashzero2.doorkeep.core.State

/** The log and a few shortcuts for testing on a phone. Debug builds only. */
class ControlsActivity : Activity() {
    private lateinit var column: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        column =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(40, 40, 40, 40)
            }
        setContentView(
            ScrollView(this).apply {
                fitsSystemWindows = true
                addView(column)
            }
        )
    }

    override fun onResume() {
        super.onResume()
        if (canBlock(this) && BlockerService.running == null) BlockerService.start(this)
        render()
    }

    private fun text(value: String, size: Float = 15f) =
        column.addView(
            TextView(this).apply {
                text = value
                textSize = size
                setPadding(0, 16, 0, 16)
            }
        )

    private fun button(value: String, action: () -> Unit) =
        column.addView(
            Button(this).apply {
                text = value
                isAllCaps = false
                setOnClickListener { action() }
            }
        )

    private fun change(edit: (State) -> State) {
        Store.update(this, edit)
        render()
    }

    private fun render() {
        column.removeAllViews()
        val state = Store.state(this)
        val now = now(this)
        text(
            if (canBlock(this)) "Blocking is on" else "Blocking is off: finish the steps below",
            22f,
        )
        if (!hasUsageAccess(this))
            button("1. Allow usage access") {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        if (!Settings.canDrawOverlays(this))
            button("2. Allow display over other apps") {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName"),
                    )
                )
            }
        if (
            Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
        )
            button("Optional: show status notification") {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        button("Optional: battery settings") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        text("Limited apps", 18f)
        state.limits.forEach { (pkg, l) ->
            text(
                "${appLabel(this, pkg)}: ${state.opensUsed(pkg, now)} of ${l.opens} opens used, ${l.minutes} min each"
            )
        }
        button("Reset today's opens and passes") {
            change {
                it.copy(
                    opens = emptyMap(),
                    grants = emptyMap(),
                    passes = emptyMap(),
                    passesUsed = 0,
                )
            }
        }
        button("End Block now and started modes") { change { it.copy(timed = emptyList()) } }

        text("Time used today", 18f)
        val usage = usageToday(this)
        if (usage == null) text("Android could not provide usage right now")
        else
            usage.entries
                .sortedByDescending { it.value }
                .take(8)
                .forEach { (pkg, ms) ->
                    text("${appLabel(this, pkg)}: ${ms / 60_000} min ${ms / 1000 % 60} s")
                }

        text("Log", 18f)
        button("Share log") {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, EventLog.tail(this, 500).joinToString("\n")),
                    "Share log",
                )
            )
        }
        text(EventLog.tail(this, 25).asReversed().joinToString("\n"), 12f)
    }

    override fun onRequestPermissionsResult(
        code: Int,
        permissions: Array<out String>,
        results: IntArray,
    ) = render()
}
