package io.github.ashzero2.doorkeep

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.text.LineBreaker
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.ashzero2.doorkeep.core.Closure
import io.github.ashzero2.doorkeep.core.Decision
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.PASS_MINUTES
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.decide
import io.github.ashzero2.doorkeep.core.visits
import io.github.ashzero2.doorkeep.ui.MOST_PIECES
import io.github.ashzero2.doorkeep.ui.keeperHeight
import io.github.ashzero2.doorkeep.ui.tint
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date

/** Follows the phone's 12 or 24 hour setting. Rounds up, so "until 9:30" is never too early. */
fun clock(context: Context, t: LocalDateTime): String {
    val minute =
        if (t.second > 0 || t.nano > 0) t.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1) else t
    return DateFormat.getTimeFormat(context)
        .format(Date.from(minute.atZone(ZoneId.systemDefault()).toInstant()))
}

/** "45 min", "2 h" or "1 h 30 min". */
fun durationText(context: Context, minutes: Int): String =
    when {
        minutes < 60 -> context.getString(R.string.time_min, minutes)
        minutes % 60 == 0 -> context.getString(R.string.time_h, minutes / 60)
        else -> context.getString(R.string.time_h_min, minutes / 60, minutes % 60)
    }

/**
 * The door shown in front of a limited app. The overlay and [BlockActivity] both use it.
 *
 * It uses plain views rather than Compose because it must appear at once from a background service.
 * While on screen it checks the rules every second, so it never shows yesterday's count after
 * midnight.
 *
 * [ended] means the app was open and its session has just run out.
 */
@SuppressLint("ViewConstructor")
class BlockView(
    context: Context,
    val pkg: String,
    private val ended: Boolean,
    private val onLeave: () -> Unit,
    private val onAllowed: () -> Unit,
    /** When this door went up, in elapsed milliseconds. The overlay and the activity share it. */
    private val since: Long = 0,
    /** Made-up rules for the preview in Settings, which stands still and does nothing. */
    private val sample: State? = null,
) : FrameLayout(context) {
    private data class Words(
        val art: Int,
        val title: String,
        val body: String,
        /** The second button: what it says and what it does. */
        val other: Pair<String, Action>? = null,
        val leave: Int = R.string.leave,
        /** The title counts down to this app being ready. */
        val counting: Boolean = false,
        val wait: Int = 0,
        val bar: Bar? = null,
        val message: Pair<String, String>? = null,
        /** Minutes to choose from instead of the second button, and the words above them. */
        val visits: List<Int> = emptyList(),
        val visitsTitle: Int = R.string.visit_open,
    )

    private enum class Action {
        OPEN,
        OFFER_PASS,
        USE_PASS,
        ASK,
        STOP_ASKING,
        OPEN_REQUESTED,
    }

    /**
     * [part] of a bar cut into [pieces], with the times at its ends when it stands for a stretch of
     * the day.
     */
    private data class Bar(
        val part: Float,
        val pieces: Int = 1,
        val ends: Pair<String, String>? = null,
    )

    private val name = appLabel(context, pkg)
    private var shown: Words? = null
    /**
     * When the words last changed, so a tap meant for the old button does nothing on the new one.
     */
    private var changedAt = 0L
    private var askingForPass = false
    private var openButton: Button? = null
    private var visitsTitle: TextView? = null
    private var visitButtons = emptyList<Button>()
    private var heading: TextView? = null
    private val notices = context.getSystemService(NotificationManager::class.java)
    private val wallpaper = state().wallpaper
    /** Minutes the visit that just ended was to last, or 0. The session itself is soon cleared. */
    private val visit = if (ended) state().grants[pkg]?.minutes ?: 0 else 0

    private val refresh =
        object : Runnable {
            override fun run() {
                show()
                postDelayed(this, if (secondsToWait() > 0) 200 else 1_000)
            }
        }

    private fun state() = sample ?: Store.state(context)

    private fun tint(id: Int) = context.tint(id, wallpaper)

    init {
        setBackgroundColor(tint(R.color.ground))
        show()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (sample != null) return
        post(refresh)
    }

    // A preview lets every touch through to the page it is on.
    override fun onInterceptTouchEvent(event: MotionEvent) =
        sample != null || super.onInterceptTouchEvent(event)

    override fun onDetachedFromWindow() {
        removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }

    private fun show() {
        val now = now(context)
        val state = state()
        val words =
            when (val d = decide(pkg, state, now)) {
                Decision.Allow -> return onAllowed()
                is Decision.Pause ->
                    (if (d.limit.daily) daily(d, state, now)
                        else if (ended) timeUp(d) else pause(d, state, now))
                        .copy(wait = state.waitFor(pkg, now), message = message(state))
                is Decision.Block ->
                    requested(state, now)
                        ?: if (askingForPass && state.passesLeft(now) > 0) pass(state, now)
                        else closed(d.by, state, now)
            }
        if (words != shown) {
            shown = words
            changedAt = SystemClock.elapsedRealtime()
            openButton = null
            visitsTitle = null
            visitButtons = emptyList()
            removeAllViews()
            addView(layout(words))
        }
        if (words.counting) heading?.text = countdown(state, now)
        // Only the button changes while it counts down, so the rest of the screen stays still.
        openButton?.let { b ->
            val wait = secondsToWait()
            val label =
                if (wait > 0) plural(R.plurals.open_wait, wait, wait) else words.other?.first
            if (b.text != label) b.text = label
            b.isEnabled = wait == 0
            b.alpha = if (wait > 0) 0.6f else 1f
        }
        visitsTitle?.let { t ->
            val wait = secondsToWait()
            val label =
                if (wait > 0) plural(R.plurals.open_wait, wait, wait)
                else context.getString(words.visitsTitle)
            if (t.text != label) t.text = label
            visitButtons.forEach {
                it.isEnabled = wait == 0
                it.alpha = if (wait > 0) 0.6f else 1f
            }
        }
    }

    /** Whole seconds until the door can be opened. Leaving never has to wait. */
    private fun secondsToWait(): Int {
        val wait = (shown?.wait ?: 0) * 1_000L
        val passed = if (sample != null) 0 else SystemClock.elapsedRealtime() - since
        return ((wait - passed + 999) / 1_000).coerceAtLeast(0).toInt()
    }

    /** The user's own words, or null if they gave none. */
    private fun message(state: State) =
        state.message
            .takeIf { it.isNotEmpty() }
            ?.let {
                (if (state.name.isEmpty()) context.getString(R.string.message_from)
                else context.getString(R.string.message_from_name, state.name)) to it
            }

    private fun opensBar(used: Int, limit: Limit) = Bar(used / limit.opens.toFloat(), limit.opens)

    private fun plural(id: Int, count: Int, vararg args: Any) =
        resources.getQuantityString(id, count, *args)

    /** "Last opened at 3:40 PM." on a line of its own, to go after other words, or nothing. */
    private fun last(state: State, now: Now) =
        state
            .lastOpenedToday(pkg, now)
            ?.let {
                val time = clock(context, now.local.with(it.truncatedTo(ChronoUnit.MINUTES)))
                "\n" + context.getString(R.string.last_opened, time)
            }
            .orEmpty()

    private fun pause(d: Decision.Pause, state: State, now: Now): Words {
        val opens = d.limit.opens
        val used =
            if (d.used == 0)
                context.getString(R.string.pause_unused) +
                    " " +
                    plural(R.plurals.pause_left, opens, opens)
            else plural(R.plurals.pause_used, opens, d.used, opens)
        val kept = if (d.kept == 0) "" else " " + plural(R.plurals.pause_kept, d.kept, d.kept)
        val most = if (d.kept > 0) d.kept else d.limit.minutes
        return Words(
            R.drawable.owl_peek,
            context.getString(R.string.pause_title, name),
            used + kept + last(state, now),
            plural(R.plurals.open_for, most, most) to Action.OPEN,
            bar = opensBar(d.used, d.limit),
            visits = visits(most),
        )
    }

    private fun daily(d: Decision.Pause, state: State, now: Now): Words {
        val left = ((d.limit.minutes * 60_000L - state.spentOn(pkg, now) + 59_999) / 60_000).toInt()
        // Only a visit of a chosen length can end with time still left.
        val over = visit > 0
        return Words(
            if (over) R.drawable.owl_stand else R.drawable.owl_peek,
            if (over) plural(R.plurals.time_up_title, visit, visit)
            else context.getString(R.string.pause_title, name),
            context.getString(
                R.string.daily_left,
                durationText(context, left),
                durationText(context, d.limit.minutes),
            ) + if (over) "" else last(state, now),
            context.getString(R.string.open_app, name) to Action.OPEN,
            bar = Bar(state.spentOn(pkg, now) / (d.limit.minutes * 60_000f)),
            visits = visits(left),
            visitsTitle = if (over) R.string.visit_stay else R.string.visit_open,
        )
    }

    private fun timeUp(d: Decision.Pause): Words {
        val left = d.limit.opens - d.used
        val length = if (visit > 0) visit else d.limit.minutes
        val most = if (d.kept > 0) d.kept else d.limit.minutes
        return Words(
            R.drawable.owl_stand,
            plural(R.plurals.time_up_title, length, length),
            if (d.kept > 0) plural(R.plurals.time_up_kept, d.kept, d.kept)
            else plural(R.plurals.time_up_body, left, left, name),
            plural(R.plurals.stay_for, most, most) to Action.OPEN,
            bar = opensBar(d.used, d.limit),
            visits = visits(most),
            visitsTitle = R.string.visit_stay,
        )
    }

    private fun closed(by: Closure?, state: State, now: Now): Words {
        val (title, body) =
            when {
                by == null -> {
                    val limit = state.limitsOn(now.local.toLocalDate()).getValue(pkg)
                    val opens = limit.opens
                    if (limit.daily)
                        context.getString(R.string.daily_over_title) to
                            plural(R.plurals.daily_over_body, limit.minutes, limit.minutes, name)
                    else
                        context.getString(R.string.no_opens_title) to
                            plural(R.plurals.no_opens_body, opens, opens, name)
                }
                else ->
                    context.getString(R.string.closed_until, name, clock(context, by.until)) to
                        if (by.mode == 0) context.getString(R.string.closed_block_now)
                        else context.getString(R.string.closed_mode, by.name)
            }
        val left = state.passesLeft(now)
        val wait = state.requestMinutes(now)
        return Words(
            if (by == null) R.drawable.owl_sleep else R.drawable.owl_blocked,
            title,
            body + last(state, now),
            when {
                left > 0 -> plural(R.plurals.pass_offer, left, left) to Action.OFFER_PASS
                wait > 0 -> plural(R.plurals.request_offer, wait, wait) to Action.ASK
                else -> null
            },
            // Whole minutes, so the screen isn't built again every second.
            bar =
                by?.from?.let { from ->
                    val gone = ChronoUnit.MINUTES.between(from, now.local).toFloat()
                    Bar(
                        gone / ChronoUnit.MINUTES.between(from, by.until).coerceAtLeast(1),
                        ends = clock(context, from) to clock(context, by.until),
                    )
                },
            message = message(state),
        )
    }

    private fun pass(state: State, now: Now): Words {
        val after = state.passesLeft(now) - 1
        return Words(
            R.drawable.owl_peek,
            context.getString(R.string.pass_title, name),
            plural(R.plurals.pass_body, PASS_MINUTES, PASS_MINUTES) +
                " " +
                if (after == 0) context.getString(R.string.pass_last)
                else plural(R.plurals.pass_after, after, after),
            context.getString(R.string.pass_use) to Action.USE_PASS,
            leave = R.string.pass_keep,
            message = message(state),
        )
    }

    /** The door while the user waits for this app, and once it is ready. */
    private fun requested(state: State, now: Now): Words? {
        val request = state.requestFor(pkg, now) ?: return null
        if (request.ready.remaining(now) > 0)
            return Words(
                R.drawable.owl_stand,
                "",
                context.getString(
                    if (notices.areNotificationsEnabled()) R.string.request_waiting
                    else R.string.request_waiting_quiet,
                    name,
                ),
                context.getString(R.string.request_stop) to Action.STOP_ASKING,
                counting = true,
                message = message(state),
            )
        return Words(
            R.drawable.owl_peek,
            context.getString(R.string.request_ready, name),
            plural(R.plurals.pass_body, PASS_MINUTES, PASS_MINUTES),
            plural(R.plurals.open_for, PASS_MINUTES, PASS_MINUTES) to Action.OPEN_REQUESTED,
            message = message(state),
        )
    }

    private fun countdown(state: State, now: Now): String {
        val seconds = ((state.request?.ready?.remaining(now) ?: 0) + 999) / 1_000
        return context.getString(R.string.request_countdown, seconds / 60, seconds % 60)
    }

    private fun act(action: Action, minutes: Int? = null) {
        // The door can appear, or change, under a finger that was busy. Don't let that tap spend
        // anything.
        val since = SystemClock.elapsedRealtime() - changedAt
        if (since <= STRAY_TAP_MS) return
        when (action) {
            Action.OPEN -> Store.open(context, pkg, minutes)
            Action.USE_PASS -> Store.pass(context, pkg)
            Action.OPEN_REQUESTED -> Store.openRequested(context, pkg)
            Action.OFFER_PASS -> askingForPass = true
            Action.ASK -> Store.ask(context, pkg)
            Action.STOP_ASKING -> Store.stopAsking(context)
        }
        // Closes the door if that opened the app.
        show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /**
     * The words matter most, so the owl only gets the height they leave over. The buttons stay at
     * the bottom.
     */
    private fun layout(w: Words): View {
        val config = resources.configuration
        // About 28 letters fit on a line.
        val messageHeight = w.message?.let { (_, words) -> 65 + 25 * (1 + words.length / 28) } ?: 0
        val barHeight = if (w.bar == null) 0 else if (w.bar.ends == null) 30 else 52
        val artHeight =
            keeperHeight(config, barHeight + messageHeight + if (w.visits.size > 1) 32 else 0)
        val roomy = artHeight > 180
        val sideways = config.screenHeightDp < 480
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (artHeight > 0)
            content.addView(
                ImageView(context).apply {
                    setImageResource(w.art)
                    scaleType = ImageView.ScaleType.FIT_START
                    importantForAccessibility =
                        IMPORTANT_FOR_ACCESSIBILITY_NO // the text says the same thing
                },
                LinearLayout.LayoutParams(MATCH_PARENT, dp(artHeight)),
            )
        content.addView(
            text(w.title, 36f, R.color.ink, R.font.familjen_grotesk, 600).apply {
                heading = this
                // Older Android versions scale large headings until single words no longer fit.
                setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize.coerceAtMost(dp(60).toFloat()))
                letterSpacing = -0.02f
                setLineSpacing(0f, 0.92f)
                breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
                isAccessibilityHeading = true
                setPadding(0, dp(if (roomy) 24 else 16), 0, 0)
            }
        )
        content.addView(
            text(w.body, 19f, R.color.soft, R.font.atkinson_hyperlegible_next, 400).apply {
                setLineSpacing(0f, 1.15f)
                breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
                setPadding(0, dp(12), 0, dp(if (w.bar == null) 24 else 14))
            }
        )
        w.bar?.let { b ->
            content.addView(
                BarView(context, b.part, b.pieces, tint(R.color.time), tint(R.color.track)),
                LinearLayout.LayoutParams(MATCH_PARENT, dp(10)),
            )
            b.ends?.let { (from, to) ->
                content.addView(
                    LinearLayout(context).apply {
                        setPadding(0, dp(4), 0, 0)
                        addView(
                            text(from, 15f, R.color.soft, R.font.atkinson_hyperlegible_next, 400),
                            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
                        )
                        addView(text(to, 15f, R.color.soft, R.font.atkinson_hyperlegible_next, 400))
                    }
                )
            }
        }
        w.message?.let { (label, words) ->
            content.addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background =
                        GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(tint(R.color.surface))
                        }
                    setPadding(dp(16), dp(12), dp(16), dp(14))
                    addView(text(label, 15f, R.color.soft, R.font.atkinson_hyperlegible_next, 400))
                    addView(text(words, 22f, R.color.ink, R.font.familjen_grotesk, 600))
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    topMargin = dp(if (w.bar == null) 0 else 22)
                    bottomMargin = dp(16)
                },
            )
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(
                ScrollView(context).apply { addView(content) },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f),
            )
            val leave =
                button(context.getString(w.leave), filled = true) {
                    if (askingForPass) {
                        askingForPass = false
                        show()
                    } else onLeave()
                }
            val other =
                if (w.visits.size > 1) visitChoices(w)
                else
                    w.other?.let { (label, action) ->
                        button(label, filled = false) { act(action) }
                    }
            if (w.wait > 0) openButton = other as? Button
            addView(
                LinearLayout(context).apply {
                    orientation = if (sideways) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                    listOfNotNull(leave, other).forEachIndexed { i, b ->
                        addView(
                            b,
                            (if (sideways) LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
                                else LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                                .apply {
                                    topMargin = dp(12)
                                    if (sideways && i > 0) marginStart = dp(12)
                                },
                        )
                    }
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT),
            )
        }
    }

    /** A button for each length of visit, side by side under their title. */
    private fun visitChoices(w: Words) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val title =
                text(
                    context.getString(w.visitsTitle),
                    17f,
                    R.color.ink,
                    R.font.atkinson_hyperlegible_next,
                    600,
                )
            title.gravity = Gravity.CENTER
            addView(title, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            visitsTitle = title
            visitButtons =
                w.visits.map { minutes ->
                    button(durationText(context, minutes), filled = false) {
                            // All of a daily total has no end to count down to.
                            act(Action.OPEN, minutes.takeIf { it != w.visits.last() })
                        }
                        .apply {
                            setPadding(dp(4), 0, dp(4), 0)
                            contentDescription =
                                context.getString(w.visitsTitle) +
                                    " " +
                                    plural(R.plurals.minutes, minutes, minutes)
                        }
                }
            addView(
                LinearLayout(context).apply {
                    visitButtons.forEachIndexed { i, b ->
                        addView(
                            b,
                            LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                                if (i > 0) marginStart = dp(8)
                            },
                        )
                    }
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) },
            )
        }

    private fun text(value: String, size: Float, color: Int, font: Int, weight: Int) =
        TextView(context).apply {
            text = value
            textSize = size
            style(color, font, weight)
        }

    private fun TextView.style(color: Int, font: Int, weight: Int) {
        setTextColor(tint(color))
        typeface = resources.getFont(font)
        fontVariationSettings = "'wght' $weight"
    }

    private fun button(value: String, filled: Boolean, action: () -> Unit) =
        Button(context).apply {
            val ink = tint(R.color.ink)
            text = value
            textSize = 19f
            isAllCaps = false
            letterSpacing = 0f
            minHeight = dp(56)
            stateListAnimator = null
            style(
                if (filled) R.color.ground else R.color.ink,
                R.font.atkinson_hyperlegible_next,
                600,
            )
            val shape =
                GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    if (filled) setColor(ink) else setStroke(dp(2), ink)
                }
            val mask =
                GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.WHITE)
                }
            val press = tint(if (filled) R.color.ground else R.color.ink)
            background = RippleDrawable(ColorStateList.valueOf(press and 0x33FFFFFF), shape, mask)
            setOnClickListener { action() }
        }

    private companion object {
        const val STRAY_TAP_MS = 600L
    }
}

/** How much is used. Decorative: the words above it say the same. */
@SuppressLint("ViewConstructor")
private class BarView(
    context: Context,
    private val part: Float,
    pieces: Int,
    private val time: Int,
    private val track: Int,
) : View(context) {
    private val pieces = if (pieces > MOST_PIECES) 1 else pieces
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val unit = resources.displayMetrics.density
        val gap = 3 * unit
        val wide = (width - gap * (pieces - 1)) / pieces
        for (i in 0 until pieces) {
            val x = i * (wide + gap)
            val fill =
                if (pieces == 1) part.coerceIn(0f, 1f)
                else if (i < Math.round(part * pieces)) 1f else 0f
            paint.color = track
            canvas.drawRoundRect(x, 0f, x + wide, height.toFloat(), 4 * unit, 4 * unit, paint)
            paint.color = time
            if (fill > 0)
                canvas.drawRoundRect(
                    x,
                    0f,
                    x + (wide * fill).coerceAtLeast(6 * unit),
                    height.toFloat(),
                    4 * unit,
                    4 * unit,
                    paint,
                )
        }
    }
}
