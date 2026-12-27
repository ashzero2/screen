package io.github.ashzero2.screen

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.Telephony

data class AppInfo(val pkg: String, val name: String)

/** Every app the user may limit, by name. Slow enough that it must not run on the main thread. */
fun limitableApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    // The door must never cover a ringing alarm, so clock apps are left out too.
    val clocks = pm.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0).map { it.activityInfo.packageName }
    val never = essentialApps(context) + clocks + setOfNotNull(Telephony.Sms.getDefaultSmsPackage(context))
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName !in never }
        .map { AppInfo(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
        .sortedBy { it.name.lowercase() }
}

/** The apps people most often open without meaning to. Only used to put a short list first during setup. */
private val COMMON = listOf(
    "com.instagram.android", "com.google.android.youtube", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
    "com.reddit.frontpage", "com.twitter.android", "com.facebook.katana", "com.snapchat.android",
    "com.netflix.mediaclient", "com.android.chrome",
)

fun List<AppInfo>.common(count: Int = 6): List<AppInfo> =
    COMMON.mapNotNull { pkg -> find { it.pkg == pkg } }.take(count)
