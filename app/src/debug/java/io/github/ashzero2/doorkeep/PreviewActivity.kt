package io.github.ashzero2.doorkeep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.ui.*
import java.time.LocalDate

/** Shows screens that need a week of use, filled with sample numbers. Debug builds only. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val minutes = listOf("com.google.android.youtube" to 128L, "com.android.chrome" to 74L, "com.google.android.apps.messaging" to 41L,
            "com.google.android.apps.photos" to 22L, "com.google.android.gm" to 9L)
        val average = minutes.associate { (pkg, m) -> pkg to m * 60_000 }
        val week = listOf(60, 110, 85, 100, 140, 95, 110, 45).mapIndexed { i, part ->
            DayUse(LocalDate.now().minusDays(7L - i), average.mapValues { it.value * part / 100 })
        }
        val state = State(limits = mapOf("com.google.android.youtube" to Limit(0, 30), "com.android.chrome" to Limit(10, 5)),
            opensDay = LocalDate.now(), opens = mapOf("com.android.chrome" to 3), left = 4)
        setContent {
            ScreenTheme {
                when (intent.getStringExtra("screen")) {
                    "usage" -> UsageScreen(state, now(this), week.last().apps.map { AppTime(it.key, appLabel(this, it.key), it.value) }, week, true, {}) { Tabs("usage") {} }
                    "home" -> Home(state.copy(name = "Sam", limits = state.limits + ("com.google.android.apps.photos" to Limit(5, 10)),
                        spent = mapOf("com.google.android.youtube" to 9 * 60_000L)), now(this), (state.limits.keys + "com.google.android.apps.photos").associateWith { appLabel(this, it) },
                        listOf(2, 0, 0, 0, 0, 0, 3, 9, 14, 4, 2, 5, 16, 8, 3, 2, 4, 11, 19, 0, 0, 0, 0, 0).map { it * 60_000L }, 274, true, {}, {}, {}, {}, null, {}, {}) { Tabs("home") {} }
                    "guess" -> { var half by remember { mutableIntStateOf(intent.getIntExtra("guess", 630) / 30) }; Guess(half, { half = it }, {}, {}) }
                    "needs" -> Checklist(listOf(Need(R.string.need_usage, R.string.need_usage_body, true) {}, Need(R.string.need_overlay, R.string.need_overlay_body, true) {},
                        Need(R.string.need_background, R.string.need_background_body, false) {}, Need(R.string.need_notifications, R.string.need_notifications_body, false) {}), true, {}, {}, "OPPO")
                    "limit" -> LimitScreen(null, null, average.filterKeys { it in state.limits }, { false }, {}, {}, {})
                    else -> Reveal(intent.getIntExtra("guess", 180), average, {}, {})
                }
            }
        }
    }
}
