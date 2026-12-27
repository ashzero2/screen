package io.github.ashzero2.screen

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import io.github.ashzero2.screen.core.*

fun goHome(context: Context) = context.startActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** Shared by the block activity and the overlay that backs it up. */
fun pauseView(context: Context, pkg: String, decision: Decision, onLeave: () -> Unit, onOpen: () -> Unit): View {
    val dp = context.resources.displayMetrics.density
    val name = appLabel(context, pkg)
    val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val pad = (32 * dp).toInt()
        setPadding(pad, pad, pad, pad)
    }
    fun text(value: String, size: Float) = column.addView(TextView(context).apply {
        text = value; textSize = size; gravity = Gravity.CENTER; setTextColor(context.getColor(R.color.ink))
        setPadding(0, 0, 0, (16 * dp).toInt())
    })
    fun button(value: String, action: () -> Unit) = column.addView(Button(context).apply {
        text = value; textSize = 18f; isAllCaps = false; minHeight = (56 * dp).toInt(); setOnClickListener { action() }
    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

    when (decision) {
        is Decision.Pause -> {
            text(name, 28f)
            text("${decision.used} of ${decision.limit.opens} opens used today.", 18f)
            button("Leave it", onLeave)
            button("Open for ${decision.limit.minutes} min", onOpen)
        }
        is Decision.Block -> {
            val state = Store.state(context)
            text("$name is closed", 28f)
            text(when (decision.reason) {
                Reason.BLOCK_NOW -> {
                    val minutes = ((state.blockNow?.remaining(now(context)) ?: 0) + 59_999) / 60_000
                    "Block Now is on for $minutes more min."
                }
                Reason.SCHEDULE -> "Your schedule opens it at ${state.schedule?.end}."
                Reason.NO_OPENS_LEFT -> "All of today's opens are used. It opens again at midnight."
            }, 18f)
            button("Leave it", onLeave)
        }
        Decision.Allow -> Unit
    }
    return ScrollView(context).apply {
        isFillViewport = true
        fitsSystemWindows = true
        setBackgroundColor(context.getColor(R.color.ground))
        addView(column)
    }
}

class BlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        // Back must leave the app, not reveal it. Android 13+ reports the gesture here instead of onBackPressed.
        if (Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::leave)
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render()
    }

    private fun render() {
        val pkg = intent.getStringExtra("pkg") ?: return finish()
        val decision = decide(pkg, Store.state(this), now(this))
        if (decision == Decision.Allow) return finish()
        setContentView(pauseView(this, pkg, decision, ::leave) {
            Store.update(this) { openApp(pkg, it, now(this)) }
            EventLog.add(this, "OPENED $pkg")
            finish()
        })
        window.decorView.viewTreeObserver.registerFrameCommitCallback {
            BlockerService.running?.onBlockDrawn(pkg, "activity")
        }
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    private fun leave() { goHome(this); finish() }

    @Deprecated("Used below Android 13")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = leave()

    companion object {
        /** Main thread only. */
        @SuppressLint("StaticFieldLeak") var current: BlockActivity? = null

        fun intent(context: Context, pkg: String) = Intent(context, BlockActivity::class.java)
            .putExtra("pkg", pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
