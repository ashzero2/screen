package io.github.ashzero2.doorkeep

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import io.github.ashzero2.doorkeep.core.AppEvent
import io.github.ashzero2.doorkeep.core.Decision
import io.github.ashzero2.doorkeep.core.ForegroundTracker
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.READY_MINUTES
import io.github.ashzero2.doorkeep.core.SessionClock
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.addSpent
import io.github.ashzero2.doorkeep.core.anchorTimers
import io.github.ashzero2.doorkeep.core.decide
import io.github.ashzero2.doorkeep.core.endSession
import io.github.ashzero2.doorkeep.core.leaveApp

/** Watches which app is open while the screen is on, and covers it when a rule says so. */
class BlockerService : Service() {
    /** One effort to cover one app. [openedAt] is when Android says the app came to the front. */
    private class Attempt(
        val pkg: String,
        val openedAt: Long,
        val detectedAt: Long,
        val midSession: Boolean,
        val asks: Boolean,
        /** When the door went up, in elapsed milliseconds. Its wait counts from here. */
        val since: Long,
    ) {
        /** True once the user has gone in or gone elsewhere. */
        var settled = false
        var lastTry = 0L
        var tries = 0
        @Volatile var shown = false
        @Volatile var activityDrawn = false
    }

    private val thread = HandlerThread("blocker").apply { start() }
    private val worker by lazy { Handler(thread.looper) }
    private val main = Handler(Looper.getMainLooper())
    private var homes = emptySet<String>()
    private lateinit var tracker: ForegroundTracker
    private val seen = LinkedHashSet<AppEvent>()
    private var ready = false // main thread only
    private var lastRead = 0L
    /** When the blocker last looked at the screen, in elapsed milliseconds. */
    @Volatile
    var lastHealth = 0L
        private set

    private var allowed = emptySet<String>()
    private var never = emptySet<String>()
    private val clock = SessionClock()
    private var healthy: Boolean? = null
    @Volatile private var attempt: Attempt? = null
    private var overlay: BlockView? = null // main thread only

    private val phone =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_USER_UNLOCKED) return begin()
                if (!ready) return
                when (intent.action) {
                    // On the worker, or a look that is under way would schedule the next one.
                    Intent.ACTION_SCREEN_OFF -> worker.post { worker.removeCallbacks(poll) }
                    Intent.ACTION_SCREEN_ON -> restartPolling()
                    // Event times shift with the clock, so rebuild from scratch.
                    Intent.ACTION_TIME_CHANGED ->
                        worker.post {
                            anchor()
                            resetTracker()
                        }
                }
            }
        }

    private val poll =
        object : Runnable {
            override fun run() {
                tick()
                val idle = Store.state(this@BlockerService).hasNoRules
                worker.postDelayed(this, if (idle) IDLE_POLL_MS else POLL_MS)
            }
        }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        running = this
        startInForeground()
        registerReceiver(
            phone,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_USER_UNLOCKED)
            },
        )
        // Right after a restart the saved rules can't be read until the phone is unlocked once.
        if (getSystemService(UserManager::class.java).isUserUnlocked) begin()
    }

    private fun begin() {
        if (ready) return
        ready = true
        if (!WatchdogJob.wanted(this)) return stopSelf()
        WatchdogJob.schedule(this)
        noteStop(this, now(this))
        clearAlert(this)
        notifyStatus(canBlock(this))
        // Load the fonts now, so the first block of the day is not the slow one.
        resources.getFont(R.font.familjen_grotesk)
        resources.getFont(R.font.atkinson_hyperlegible_next)
        reportGap()
        anchor()
        watchRequest()
        resetTracker()
        if (getSystemService(PowerManager::class.java).isInteractive) restartPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        running = null
        unregisterReceiver(phone)
        stopWatching()
        thread.quitSafely()
        main.post { hideOverlay() }
        super.onDestroy()
    }

    private fun restartPolling() {
        worker.post {
            worker.removeCallbacks(poll)
            poll.run()
        }
    }

    private fun anchor() = Store.update(this) { anchorTimers(it, now(this)) }

    private fun resetTracker() {
        homes = launchers(this)
        tracker = ForegroundTracker(homes)
        seen.clear()
        lastRead = System.currentTimeMillis() - LOOKBACK
    }

    private fun tick() {
        val now = now(this)
        checkHealth(now)
        // Re-read a short overlap: events can become readable slightly late.
        val events = readEvents(this, lastRead - OVERLAP_MS, now.wall + 1) ?: return
        for (e in events) if (seen.add(e)) tracker.accept(e)
        seen.removeIf { it.time < now.wall - 2 * OVERLAP_MS && it.time < lastRead - OVERLAP_MS }
        lastRead = now.wall

        val state = Store.state(this)
        // An app limited earlier may have become the phone or SMS app since.
        val visible = tracker.visible - never
        val (blocked, open) = visible.keys.partition { decide(it, state, now) != Decision.Allow }
        countLeaving(state, now)
        clock.count(open, state, now)?.let { due ->
            Store.update(this) { s ->
                due.gone.entries.fold(addSpent(due.times, s, now)) { a, (pkg, unused) ->
                    endSession(pkg, unused, a, now)
                }
            }
            due.gone.forEach { (pkg, unused) ->
                EventLog.add(this, "LEFT $pkg ${unused / 1000}s unused")
            }
        }
        clock.notices(open, state, now).forEach { (pkg, left) ->
            notifyTimeLeft(pkg, left, state, now)
        }
        val target = blocked.maxByOrNull { visible.getValue(it) }
        // Keep the last attempt: the covered app often pauses before the block screen reports it
        // was drawn.
        if (target != null) cover(target, visible.getValue(target), now)
        else if (!blockScreenOnItsWay(now)) main.post { hideOverlay() }
        allowed = open.toSet()
    }

    private fun notifyTimeLeft(pkg: String, left: Long, state: State, now: Now) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                "time",
                getString(R.string.time_channel),
                NotificationManager.IMPORTANCE_HIGH,
            )
        )
        val limit = state.limitsOn(now.local.toLocalDate())[pkg]
        val opens = limit?.let { it.opens - state.opensUsed(pkg, now) } ?: 0
        val body =
            when {
                (state.passes[pkg]?.remaining(now) ?: 0) > 0 -> getString(R.string.time_left_pass)
                // A shorter visit leaves something for later.
                limit != null &&
                    (state.keptFor(pkg, limit, now) > 0 ||
                        limit.daily &&
                            limit.minutes * 60_000L - state.spentOn(pkg, now) > left + 1_000) ->
                    getString(R.string.time_left_asks)
                limit?.daily == true || opens <= 0 -> getString(R.string.time_left_last)
                else -> resources.getQuantityString(R.plurals.time_left_opens, opens, opens)
            }
        // Less than the setting when the screen was off at the right moment. Rounded up.
        val minutes = ((left + 59_999) / 60_000).toInt()
        manager.notify(
            3,
            Notification.Builder(this, "time")
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(
                    resources.getQuantityString(
                        R.plurals.time_left,
                        minutes,
                        minutes,
                        appLabel(this, pkg),
                    )
                )
                .setContentText(body)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setTimeoutAfter(left)
                .build(),
        )
        EventLog.add(this, "NOTICE $pkg ${left / 1000}s left")
    }

    private val requestReady = AlarmManager.OnAlarmListener {
        stopWatching()
        notifyReady()
    }
    private val requestReadyAwake = Runnable { requestReady.onAlarm() }

    private fun stopWatching() {
        getSystemService(AlarmManager::class.java).cancel(requestReady)
        main.removeCallbacks(requestReadyAwake)
    }

    /**
     * Sets the alarm for the app the user is waiting for, or clears it. An alarm still rings when
     * the screen is off, and polling doesn't run then.
     */
    fun watchRequest() {
        val alarms = getSystemService(AlarmManager::class.java)
        stopWatching()
        getSystemService(NotificationManager::class.java).cancel(NOTICE_READY)
        val now = now(this)
        val left = Store.state(this).request?.ready?.remaining(now) ?: return
        val at = now.elapsed + left
        val type = AlarmManager.ELAPSED_REALTIME_WAKEUP
        if (left == 0L) notifyReady()
        // Android 12 and 13 refuse exact alarms unless the user has turned off battery limits.
        else if (Build.VERSION.SDK_INT in 31..33 && !alarms.canScheduleExactAlarms()) {
            // This alarm can ring late, so a timer covers the time the phone is awake.
            alarms.setWindow(type, at, ALARM_WINDOW_MS, "request", requestReady, main)
            main.postDelayed(requestReadyAwake, left)
        } else alarms.setExact(type, at, "request", requestReady, main)
    }

    private fun notifyReady() {
        val now = now(this)
        val state = Store.state(this)
        val request = state.request?.takeIf { it.expires.remaining(now) > 0 } ?: return
        if (request.ready.remaining(now) > 0) return watchRequest()
        // It may have opened by itself, at midnight or when a mode ended.
        if (decide(request.pkg, state, now) !is Decision.Block) return
        // Someone looking at the door can already see that it is ready.
        val doorIsUp =
            overlay?.pkg == request.pkg ||
                BlockActivity.current?.let { it.visible && it.pkg == request.pkg } == true
        if (doorIsUp && getSystemService(PowerManager::class.java).isInteractive) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                "ready",
                getString(R.string.ready_channel),
                NotificationManager.IMPORTANCE_HIGH,
            )
        )
        val open =
            packageManager.getLaunchIntentForPackage(request.pkg)?.let {
                PendingIntent.getActivity(this, 1, it, PendingIntent.FLAG_IMMUTABLE or UPDATE)
            }
        manager.notify(
            NOTICE_READY,
            Notification.Builder(this, "ready")
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(getString(R.string.request_ready, appLabel(this, request.pkg)))
                .setContentText(
                    resources.getQuantityString(
                        R.plurals.request_ready_body,
                        READY_MINUTES,
                        READY_MINUTES,
                    )
                )
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(request.expires.remaining(now))
                .build(),
        )
        EventLog.add(this, "READY ${request.pkg}")
    }

    /**
     * Leave it, Back and the home gesture all end on the home screen, so that is what counts.
     * Another app in front may only be a question the covered app is asking.
     */
    private fun countLeaving(state: State, now: Now) {
        val a = attempt?.takeIf { it.asks && it.shown && !it.settled } ?: return
        val front = tracker.focused ?: return
        if (front in homes) {
            a.settled = true
            Store.update(this) { leaveApp(it, now) }
        } else if (front == a.pkg && decide(a.pkg, state, now) == Decision.Allow) a.settled = true
    }

    private fun cover(pkg: String, openedAt: Long, now: Now) {
        var current = attempt
        val reopened =
            current != null &&
                current.openedAt != openedAt &&
                // An app that moves from its splash screen to its main screen is still the same
                // opening.
                (current.shown || openedAt - current.openedAt > SAME_OPENING_MS)
        if (current == null || current.pkg != pkg || pkg in allowed || reopened) {
            // An app that is still loading can come to the front again under the same door.
            val same = current?.takeIf {
                it.pkg == pkg &&
                    pkg !in allowed &&
                    !it.settled &&
                    now.elapsed - it.since < SAME_DOOR_MS
            }
            current =
                Attempt(
                    pkg,
                    openedAt,
                    now.wall,
                    midSession = same?.midSession ?: (pkg in allowed),
                    asks = decide(pkg, Store.state(this), now) is Decision.Pause,
                    since = same?.since ?: now.elapsed,
                )
            attempt = current
        }
        // Retry only while the app is still in front. Split-screen keeps it there, so stop after a
        // few tries;
        // the overlay stays up for as long as the app is visible.
        if (current.tries >= MAX_TRIES || now.elapsed - current.lastTry < RETRY_MS) return
        current.lastTry = now.elapsed
        current.tries++
        // The overlay covers at once. The activity takes over underneath and makes the app pause.
        val ended = current.midSession && pkg in Store.state(this).grants
        val since = current.since
        main.post { showOverlay(pkg, ended, since) }
        startActivity(BlockActivity.intent(this, pkg, ended, since))
    }

    /** True in the short time between the app pausing and the block activity being drawn. */
    private fun blockScreenOnItsWay(now: Now): Boolean {
        val a = attempt ?: return false
        return !a.activityDrawn &&
            now.elapsed - a.lastTry < 2_000 &&
            tracker.focused.let { it == null || it == packageName }
    }

    /** Called once a block screen has actually been drawn. */
    fun onBlockDrawn(pkg: String, via: String) {
        val a = attempt?.takeIf { it.pkg == pkg } ?: return
        if (via == "activity") a.activityDrawn = true
        if (a.shown) return
        a.shown = true
        val drawn = System.currentTimeMillis()
        if (a.midSession)
            EventLog.add(this, "BLOCKED $pkg while open, drawn=${drawn - a.detectedAt} via=$via")
        else
            EventLog.add(
                this,
                "BLOCKED $pkg detected=${a.detectedAt - a.openedAt} drawn=${drawn - a.openedAt} via=$via",
            )
    }

    private fun showOverlay(pkg: String, ended: Boolean, since: Long) {
        if (overlay?.pkg == pkg || attempt?.pkg != pkg) return
        if (decide(pkg, Store.state(this), now(this)) == Decision.Allow) return
        val view =
            BlockView(
                this,
                pkg,
                ended,
                onLeave = {
                    goHome(this)
                    hideOverlay()
                },
                onAllowed = {
                    BlockActivity.current?.finish()
                    hideOverlay()
                },
                since = since,
            )
        // Cover the whole screen, bars included, and keep our own text clear of them.
        view.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i =
                    insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                    )
                v.setPadding(i.left, i.top, i.right, i.bottom)
            } else
                @Suppress("DEPRECATION")
                v.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom,
                )
            insets
        }
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
                    PixelFormat.OPAQUE,
                )
                .apply {
                    title = "BlockOverlay"
                    if (Build.VERSION.SDK_INT >= 30) {
                        fitInsetsTypes = 0
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    }
                }
        try {
            getSystemService(WindowManager::class.java).addView(view, params)
        } catch (e: WindowManager.BadTokenException) {
            EventLog.add(this, "OVERLAY REFUSED $pkg ${e.message}")
            return
        }
        // In split screen the door may still be up for the other app.
        hideOverlay()
        overlay = view
        if (Build.VERSION.SDK_INT >= 30) {
            val dark =
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            view.windowInsetsController?.setSystemBarsAppearance(
                if (resources.getBoolean(R.bool.light)) dark else 0,
                dark,
            )
        }
        view.viewTreeObserver.registerFrameCommitCallback { onBlockDrawn(pkg, "overlay") }
    }

    private fun hideOverlay() {
        overlay?.let { getSystemService(WindowManager::class.java).removeView(it) }
        overlay = null
    }

    /** Saves a heartbeat, and says so in the notification if a permission has gone. */
    private fun checkHealth(now: Now) {
        if (lastHealth != 0L && now.elapsed - lastHealth < HEALTH_MS) return
        lastHealth = now.elapsed
        never = neverLimited(this)
        // A new home app may have been installed since the last look.
        homes = launchers(this)
        tracker.launchers = homes
        EventLog.trim(this, now.local.toLocalDate())
        Store.prefs(this)
            .edit()
            .putLong("beatWall", now.wall)
            .putLong("beatElapsed", now.elapsed)
            .putInt("beatBoot", now.boot)
            .apply()
        val ok = canBlock(this)
        if (ok != healthy) {
            healthy = ok
            EventLog.add(this, if (ok) "HEALTH ok" else "HEALTH permission missing")
            notifyStatus(ok)
            if (ok) clearAlert(this)
            else
                alert(
                    this,
                    getString(R.string.home_off),
                    getString(
                        if (hasUsageAccess(this)) R.string.alert_overlay_body
                        else R.string.alert_usage_body
                    ),
                )
        }
    }

    private fun reportGap() {
        val p = Store.prefs(this)
        val now = now(this)
        val note =
            when {
                !p.contains("beatWall") -> "first start"
                p.getInt("beatBoot", -1) != now.boot ->
                    "after reboot, ${SystemClock.elapsedRealtime() / 1000}s since boot"
                else ->
                    "same boot, ${(now.elapsed - p.getLong("beatElapsed", 0)) / 1000}s since last heartbeat (screen-off time included)"
            }
        EventLog.add(this, "SERVICE START $note")
    }

    private fun startInForeground() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                    "status",
                    getString(R.string.status),
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        val n = notification(true)
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    private fun notifyStatus(ok: Boolean) =
        getSystemService(NotificationManager::class.java).notify(1, notification(ok))

    private fun notification(ok: Boolean) =
        Notification.Builder(this, "status")
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(if (ok) R.string.status_on else R.string.home_off))
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .setOngoing(true)
            .build()

    companion object {
        private const val POLL_MS = 250L
        private const val IDLE_POLL_MS = 1_000L
        private const val OVERLAP_MS = 2_500L
        private const val MAX_TRIES = 3
        private const val RETRY_MS = 800L
        private const val SAME_OPENING_MS = 3_000L
        private const val SAME_DOOR_MS = 10_000L
        const val HEALTH_MS = 15_000L
        private const val ALARM_WINDOW_MS = 60_000L
        private const val NOTICE_READY = 4
        private const val UPDATE = PendingIntent.FLAG_UPDATE_CURRENT

        @Volatile var running: BlockerService? = null

        fun start(context: Context) =
            context.startForegroundService(Intent(context, BlockerService::class.java))
    }
}

class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action in
                setOf(
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                ) && BlockerService.running == null
        )
            startOrAlert(context, intent.action!!.substringAfterLast('.'))
    }
}
