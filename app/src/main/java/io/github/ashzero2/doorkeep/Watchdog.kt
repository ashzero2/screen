package io.github.ashzero2.doorkeep

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.provider.Settings
import io.github.ashzero2.doorkeep.core.Now

/** Starts the blocker again if the phone shut it down and did not bring it back. */
class WatchdogJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (BlockerService.running == null && wanted(this)) startOrAlert(this, "WATCHDOG")
        return false
    }

    override fun onStopJob(params: JobParameters) = false

    companion object {
        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(1) == null)
                jobs.schedule(
                    JobInfo.Builder(1, ComponentName(context, WatchdogJob::class.java))
                        .setPeriodic(JobInfo.getMinPeriodMillis())
                        .setPersisted(true)
                        .build()
                )
        }

        /** False until the user has finished or skipped setup, or turned both switches on. */
        fun wanted(context: Context) =
            Store.prefs(context).getBoolean("setUp", false) || canBlock(context)
    }
}

/**
 * Starts the blocker from the background. Android may refuse without the battery exemption, even
 * after an update or restart. Only a tap can fix that, so tell the user.
 */
fun startOrAlert(context: Context, why: String) {
    // Before the first unlock nothing saved can be read or written.
    val unlocked = context.getSystemService(UserManager::class.java).isUserUnlocked
    try {
        BlockerService.start(context)
        if (unlocked) EventLog.add(context, "$why started the blocker")
    } catch (e: IllegalStateException) {
        if (!unlocked || !WatchdogJob.wanted(context)) return
        EventLog.add(context, "$why refused ${e.javaClass.simpleName}")
        WatchdogJob.schedule(context)
        alert(
            context,
            context.getString(R.string.alert_stopped),
            context.getString(R.string.alert_stopped_body),
        )
    }
}

private const val ALERT = 2

/** A notification that makes a sound, for when blocking is off and the user should know. */
fun alert(context: Context, title: String, body: String) =
    context.getSystemService(NotificationManager::class.java).run {
        createNotificationChannel(
            NotificationChannel(
                "alerts",
                context.getString(R.string.alerts),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        notify(
            ALERT,
            Notification.Builder(context, "alerts")
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                )
                .setAutoCancel(true)
                .build(),
        )
    }

fun clearAlert(context: Context) =
    context.getSystemService(NotificationManager::class.java).cancel(ALERT)

fun mayRunInBackground(context: Context) =
    context
        .getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName)

/**
 * Without this, phones may stop the blocker to save battery and refuse to let the watchdog restart
 * it.
 */
@SuppressLint("BatteryLife")
fun askToRunInBackground(context: Context) =
    Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )

private const val WORTH_TELLING_MS = 60_000L

/**
 * Remembers a stretch in which the phone was on but the blocker was dead, so Home can explain it.
 */
fun noteStop(context: Context, now: Now) {
    val prefs = Store.prefs(context)
    if (Build.VERSION.SDK_INT < 30 || prefs.getInt("beatBoot", -1) != now.boot) return
    val died =
        context
            .getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(context.packageName, 0, 1)
            .firstOrNull()
            ?.timestamp ?: return
    if (died >= prefs.getLong("beatWall", 0) && now.wall - died > WORTH_TELLING_MS)
        prefs.edit().putLong("stoppedAt", died).putLong("stoppedMs", now.wall - died).apply()
}
