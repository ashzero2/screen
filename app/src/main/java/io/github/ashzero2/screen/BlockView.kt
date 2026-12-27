package io.github.ashzero2.screen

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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.ashzero2.screen.core.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date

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
    private val onOpen: () -> Unit,
    private val onAllowed: () -> Unit,
) : FrameLayout(context) {
    private data class Words(val art: Int, val title: String, val body: String, val open: String?)

    private val name = appLabel(context, pkg)
    private var shown: Words? = null
    private var shownAt = 0L

    private val refresh = object : Runnable {
        override fun run() {
            show()
            postDelayed(this, 1_000)
        }
    }

    init {
        setBackgroundColor(context.getColor(R.color.ground))
        show()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        shownAt = SystemClock.elapsedRealtime()
        postDelayed(refresh, 1_000)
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
            is Decision.Pause -> if (ended) timeUp(d) else pause(d)
            is Decision.Block -> closed(d.reason, state, now)
        }
        if (words == shown) return
        shown = words
        removeAllViews()
        addView(layout(words))
    }

    private fun plural(id: Int, count: Int, vararg args: Any) = resources.getQuantityString(id, count, *args)

    private fun pause(d: Decision.Pause): Words {
        val left = d.limit.opens - d.used
        val used = if (d.used == 0) context.getString(R.string.pause_unused) else plural(R.plurals.pause_used, d.used, d.used)
        return Words(R.drawable.keeper_ajar, context.getString(R.string.pause_title, name),
            used + " " + plural(R.plurals.pause_left, left, left),
            plural(R.plurals.open_for, d.limit.minutes, d.limit.minutes))
    }

    private fun timeUp(d: Decision.Pause): Words {
        val left = d.limit.opens - d.used
        return Words(R.drawable.keeper_ajar, plural(R.plurals.time_up_title, d.limit.minutes, d.limit.minutes),
            plural(R.plurals.time_up_body, left, left, name), plural(R.plurals.stay_for, d.limit.minutes, d.limit.minutes))
    }

    private fun closed(reason: Reason, state: State, now: Now): Words {
        val (title, body) = when (reason) {
            Reason.NO_OPENS_LEFT -> {
                val opens = state.limits.getValue(pkg).opens
                context.getString(R.string.no_opens_title) to plural(R.plurals.no_opens_body, opens, opens, name)
            }
            Reason.SCHEDULE -> context.getString(R.string.closed_until, name, clock(state.schedule!!.end)) to
                context.getString(R.string.closed_schedule)
            Reason.BLOCK_NOW -> {
                val minutes = ((state.blockNow!!.remaining(now) + 59_999) / 60_000).toInt()
                context.getString(R.string.closed_now, name) to plural(R.plurals.closed_now_body, minutes, minutes)
            }
        }
        return Words(R.drawable.keeper_closed, title, body, null)
    }

    /** Follows the phone's 12 or 24 hour setting. */
    private fun clock(t: LocalTime): String = DateFormat.getTimeFormat(context)
        .format(Date.from(LocalDate.now().atTime(t).atZone(ZoneId.systemDefault()).toInstant()))

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** The words matter most, so the owl only gets the height they leave over. The buttons stay at the bottom. */
    private fun layout(w: Words): View {
        val config = resources.configuration
        val wordsHeight = 450 * (1 + (config.fontScale - 1).coerceAtLeast(0f) * 0.6f)
        val artHeight = (config.screenHeightDp - wordsHeight).toInt().coerceAtMost(ART_HEIGHT)
        val roomy = artHeight > 200
        val sideways = config.screenHeightDp < 480
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (artHeight >= 90) content.addView(ImageView(context).apply {
            setImageResource(w.art)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO // the text says the same thing
        }, LinearLayout.LayoutParams(dp(artHeight * 248 / 272), dp(artHeight)).apply {
            gravity = if (roomy) Gravity.CENTER_HORIZONTAL else Gravity.START
        })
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
            val leave = button(context.getString(R.string.leave), filled = true, onLeave)
            val open = w.open?.let {
                button(it, filled = false) {
                    // The door can appear under a finger that was busy in the app. Don't let that tap spend an open.
                    if (SystemClock.elapsedRealtime() - shownAt > STRAY_TAP_MS) onOpen()
                }
            }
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
        const val ART_HEIGHT = 329 // 300 wide
    }
}
