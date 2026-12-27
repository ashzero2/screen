package io.github.ashzero2.doorkeep

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import io.github.ashzero2.doorkeep.core.*
import java.time.LocalDate
import java.time.ZoneId

fun hasUsageAccess(context: Context): Boolean {
    val mode = context.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    return if (mode == AppOpsManager.MODE_DEFAULT)
        context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
    else mode == AppOpsManager.MODE_ALLOWED
}

fun canBlock(context: Context) = hasUsageAccess(context) && Settings.canDrawOverlays(context)

fun launchers(context: Context): Set<String> = context.packageManager
    .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
    .map { it.activityInfo.packageName }
    // Settings ships a stub home screen; treating Settings as a launcher would hide it from tracking.
    .filter { it != "com.android.settings" }.toSet()

/** Apps that may never be blocked, so the phone always stays usable. */
fun essentialApps(context: Context): Set<String> = launchers(context) + setOfNotNull(
    context.packageName, "com.android.settings", "com.android.systemui",
    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
)

/** Null means Android could not answer, which is not the same as "nothing was used". */
fun readEvents(context: Context, from: Long, to: Long): List<AppEvent>? {
    val events: UsageEvents = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, to) ?: return null
    val out = ArrayList<AppEvent>()
    val e = Event()
    while (events.getNextEvent(e)) {
        val type = when (e.eventType) {
            Event.ACTIVITY_RESUMED -> EventType.RESUMED
            Event.ACTIVITY_PAUSED -> EventType.PAUSED
            Event.ACTIVITY_STOPPED -> EventType.STOPPED
            Event.SCREEN_NON_INTERACTIVE -> EventType.SCREEN_OFF
            Event.DEVICE_SHUTDOWN -> EventType.SHUTDOWN
            Event.DEVICE_STARTUP -> EventType.STARTUP
            else -> continue
        }
        out += AppEvent(e.timeStamp, type, e.packageName.orEmpty(), e.className.orEmpty())
    }
    return out
}

const val LOOKBACK = 6 * 3_600_000L

fun usageToday(context: Context): Map<String, Long>? {
    val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val now = System.currentTimeMillis()
    // Start before midnight so an app that was already open then is counted.
    return readEvents(context, midnight - LOOKBACK, now)?.let { usageTotals(it, midnight, now, launchers(context)) }
}

data class AppTime(val pkg: String, val name: String, val millis: Long)

/** Time in each app the user can open, longest first. Null means Android could not answer. Slow: not for the main thread. */
fun appTimesToday(context: Context): List<AppTime>? {
    val hidden = launchers(context) + context.packageName
    return usageToday(context)?.filterKeys { it !in hidden && context.packageManager.getLaunchIntentForPackage(it) != null }
        ?.map { (pkg, ms) -> AppTime(pkg, appLabel(context, pkg), ms) }?.sortedByDescending { it.millis }
}

fun appLabel(context: Context, pkg: String): String = try {
    context.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
} catch (_: PackageManager.NameNotFoundException) { pkg }
