package io.github.ashzero2.doorkeep

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.text.LineBreaker
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.ashzero2.doorkeep.core.*
import io.github.ashzero2.doorkeep.ui.keeperHeight
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date

/** Follows the phone's 12 or 24 hour setting. Rounds up, so "until 9:30" is never too early. */
fun clock(context: Context, t: LocalDateTime): String {
    val minute = if (t.second > 0 || t.nano > 0) t.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1) else t
    return DateFormat.getTimeFormat(context).format(Date.from(minute.atZone(ZoneId.systemDefault()).toInstant()))
}

/** "45 min", "2 h" or "1 h 30 min". */
fun durationText(context: Context, minutes: Int): String = when {
    minutes < 60 -> context.getString(R.string.time_min, minutes)
    minutes % 60 == 0 -> context.getString(R.string.time_h, minutes / 60)
    else -> context.getString(R.string.time_h_min, minutes / 60, minutes % 60)
}

/**
 * The door shown in front of a limited app. The overlay and [BlockActivity] both use it.
 *
 * It uses plain views rather than Compose because it must appear at once from a background service.
 * While on screen it checks the rules every second, so it never shows yesterday's count after midnight.
 *
 * [ended] means the app was open and its session has just run out.
 */
@SuppressLint("ViewConstructor")
class BlockView(
    context: Context,
    private val pkg: String,
    private val ended: Boolean,
    private val onLeave: () -> Unit,
    private val onAllowed: () -> Unit,
) : FrameLayout(context) {
    private data class Words(val art: Int, val title: String, val body: String, val open: String?,
        val leave: Int = R.string.leave, val pass: String? = null, val wait: Int = 0)

    private val name = appLabel(context, pkg)
    private var shown: Words? = null
    private var shownAt = 0L
    private var askingForPass = false
    private var openButton: Button? = null

    private val refresh = object : Runnable {
        override fun run() {
            show()
            postDelayed(this, if (secondsToWait() > 0) 200 else 1_000)
        }
    }

    init {
        setBackgroundColor(context.getColor(R.color.ground))
        show()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        shownAt = SystemClock.elapsedRealtime()
        post(refresh)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }

    private fun show() {
        val now = now(context)
        val state = Store.state(context)
        val words = when (val d = decide(pkg, state, now)) {
            Decision.Allow -> return onAllowed()
            is Decision.Pause -> (if (d.limit.daily) daily(d, state, now) else if (ended) timeUp(d) else pause(d)).copy(wait = state.waitFor(pkg, now))
            is Decision.Block -> if (askingForPass && state.passesLeft(now) > 0) pass(state, now) else closed(d.by, state, now)
        }
        if (words != shown) {
            shown = words
            openButton = null
            removeAllViews()
            addView(layout(words))
        }
        // Only the button changes while it counts down, so the rest of the screen stays still.
        openButton?.let { b ->
            val wait = secondsToWait()
            val label = if (wait > 0) plural(R.plurals.open_wait, wait, wait) else words.open
            if (b.text != label) b.text = label
            b.isEnabled = wait == 0
            b.alpha = if (wait > 0) 0.6f else 1f
        }
    }

    /** Whole seconds until the door can be opened. Leaving never has to wait. */
    private fun secondsToWait(): Int {
        val wait = (shown?.wait ?: 0) * 1_000L
        val passed = if (shownAt == 0L) 0 else SystemClock.elapsedRealtime() - shownAt
        return ((wait - passed + 999) / 1_000).coerceAtLeast(0).toInt()
    }

    private fun plural(id: Int, count: Int, vararg args: Any) = resources.getQuantityString(id, count, *args)

    private fun pause(d: Decision.Pause): Words {
        val left = d.limit.opens - d.used
        val used = if (d.used == 0) context.getString(R.string.pause_unused) else plural(R.plurals.pause_used, d.used, d.used)
        return Words(R.drawable.owl_peek, context.getString(R.string.pause_title, name),
            used + " " + plural(R.plurals.pause_left, left, left),
            plural(R.plurals.open_for, d.limit.minutes, d.limit.minutes))
    }

    private fun daily(d: Decision.Pause, state: State, now: Now): Words {
        val left = ((d.limit.minutes * 60_000L - state.spentOn(pkg, now) + 59_999) / 60_000).toInt()
        return Words(R.drawable.owl_peek, context.getString(R.string.pause_title, name),
            context.getString(R.string.daily_left, durationText(context, left), durationText(context, d.limit.minutes)), context.getString(R.string.open_app, name))
    }

    private fun timeUp(d: Decision.Pause): Words {
        val left = d.limit.opens - d.used
        return Words(R.drawable.owl_stand, plural(R.plurals.time_up_title, d.limit.minutes, d.limit.minutes),
            plural(R.plurals.time_up_body, left, left, name), plural(R.plurals.stay_for, d.limit.minutes, d.limit.minutes))
    }

    private fun closed(by: Closure?, state: State, now: Now): Words {
        val (title, body) = when {
            by == null -> {
                val limit = state.limitsOn(now.local.toLocalDate()).getValue(pkg)
                val opens = limit.opens
                if (limit.daily) context.getString(R.string.daily_over_title) to plural(R.plurals.daily_over_body, limit.minutes, limit.minutes, name)
                else context.getString(R.string.no_opens_title) to plural(R.plurals.no_opens_body, opens, opens, name)
            }
            else -> context.getString(R.string.closed_until, name, clock(context, by.until)) to
                if (by.mode == 0) context.getString(R.string.closed_block_now)
                else context.getString(R.string.closed_mode, by.name)
        }
        val left = state.passesLeft(now)
        return Words(if (by == null) R.drawable.owl_sleep else R.drawable.owl_blocked, title, body, null,
            pass = if (left > 0) plural(R.plurals.pass_offer, left, left) else null)
    }

    private fun pass(state: State, now: Now): Words {
        val after = state.passesLeft(now) - 1
        return Words(R.drawable.owl_peek, context.getString(R.string.pass_title, name),
            plural(R.plurals.pass_body, PASS_MINUTES, PASS_MINUTES) + " " +
                if (after == 0) context.getString(R.string.pass_last) else plural(R.plurals.pass_after, after, after),
            context.getString(R.string.pass_use), leave = R.string.pass_keep)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** The words matter most, so the owl only gets the height they leave over. The buttons stay at the bottom. */
    private fun layout(w: Words): View {
        val config = resources.configuration
        val artHeight = keeperHeight(config)
        val roomy = artHeight > 180
        val sideways = config.screenHeightDp < 480
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (artHeight > 0) content.addView(ImageView(context).apply {
            setImageResource(w.art)
            scaleType = if (roomy) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.FIT_START
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO // the text says the same thing
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(artHeight)))
        content.addView(text(w.title, 42f, R.color.ink, R.font.familjen_grotesk, 600).apply {
            // Older Android versions scale large headings until single words no longer fit.
            setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize.coerceAtMost(dp(60).toFloat()))
            letterSpacing = -0.02f
            setLineSpacing(0f, 0.92f)
            breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
            isAccessibilityHeading = true
            setPadding(0, dp(if (roomy) 32 else 16), 0, 0)
        })
        content.addView(text(w.body, 19f, R.color.soft, R.font.atkinson_hyperlegible_next, 400).apply {
            setLineSpacing(0f, 1.15f)
            breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
            setPadding(0, dp(14), 0, dp(24))
        })
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(ScrollView(context).apply { addView(content) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            val leave = button(context.getString(w.leave), filled = true) {
                if (askingForPass) { askingForPass = false; show() } else onLeave()
            }
            val open = w.open?.let {
                button(it, filled = false) {
                    // The door can appear under a finger that was busy in the app. Don't let that tap spend anything.
                    if (SystemClock.elapsedRealtime() - shownAt > STRAY_TAP_MS) {
                        if (askingForPass) Store.pass(context, pkg) else Store.open(context, pkg)
                        onAllowed()
                    }
                }
            }?.also { openButton = it } ?: w.pass?.let { button(it, filled = false) { askingForPass = true; shownAt = SystemClock.elapsedRealtime(); show() } }
            addView(LinearLayout(context).apply {
                orientation = if (sideways) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                listOfNotNull(leave, open).forEachIndexed { i, b ->
                    addView(b, (if (sideways) LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
                    else LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)).apply {
                        topMargin = dp(12)
                        if (sideways && i > 0) marginStart = dp(12)
                    })
                }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun text(value: String, size: Float, color: Int, font: Int, weight: Int) =
        TextView(context).apply { text = value; textSize = size; style(color, font, weight) }

    private fun TextView.style(color: Int, font: Int, weight: Int) {
        setTextColor(context.getColor(color))
        typeface = resources.getFont(font)
        fontVariationSettings = "'wght' $weight"
    }

    private fun button(value: String, filled: Boolean, action: () -> Unit) = Button(context).apply {
        val ink = context.getColor(R.color.ink)
        text = value
        textSize = 19f
        isAllCaps = false
        letterSpacing = 0f
        minHeight = dp(60)
        stateListAnimator = null
        style(if (filled) R.color.ground else R.color.ink, R.font.atkinson_hyperlegible_next, 600)
        val shape = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            if (filled) setColor(ink) else setStroke(dp(2), ink)
        }
        val mask = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.WHITE) }
        val press = context.getColor(if (filled) R.color.ground else R.color.ink)
        background = RippleDrawable(ColorStateList.valueOf(press and 0x33FFFFFF), shape, mask)
        setOnClickListener { action() }
    }

    private companion object {
        const val STRAY_TAP_MS = 600L
    }
}
