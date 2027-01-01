package io.github.ashzero2.doorkeep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.ashzero2.doorkeep.core.Deadline
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.Timed
import io.github.ashzero2.doorkeep.ui.Checklist
import io.github.ashzero2.doorkeep.ui.Guess
import io.github.ashzero2.doorkeep.ui.Home
import io.github.ashzero2.doorkeep.ui.LimitScreen
import io.github.ashzero2.doorkeep.ui.ModesScreen
import io.github.ashzero2.doorkeep.ui.Need
import io.github.ashzero2.doorkeep.ui.Reveal
import io.github.ashzero2.doorkeep.ui.ScreenTheme
import io.github.ashzero2.doorkeep.ui.SettingsScreen
import io.github.ashzero2.doorkeep.ui.Tabs
import io.github.ashzero2.doorkeep.ui.UsageScreen
import io.github.ashzero2.doorkeep.ui.suggestedModes
import java.time.LocalDate

/** Shows screens that need a week of use, filled with sample numbers. Debug builds only. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val minutes =
            listOf(
                "com.google.android.youtube" to 128L,
                "com.android.chrome" to 74L,
                "com.google.android.apps.messaging" to 41L,
                "com.google.android.apps.photos" to 22L,
                "com.google.android.gm" to 9L,
            )
        val average = minutes.associate { (pkg, m) -> pkg to m * 60_000 }
        val week =
            listOf(60, 110, 85, 100, 140, 95, 110, 45).mapIndexed { i, part ->
                DayUse(
                    LocalDate.now().minusDays(7L - i),
                    average.mapValues { it.value * part / 100 },
                )
            }
        val state =
            State(
                limits =
                    mapOf(
                        "com.google.android.youtube" to Limit(0, 30),
                        "com.android.chrome" to Limit(10, 5),
                    ),
                opensDay = LocalDate.now(),
                opens = mapOf("com.android.chrome" to 3),
                left = 4,
            )
        setContent {
            ScreenTheme(intent.getBooleanExtra("wallpaper", false)) {
                when (intent.getStringExtra("screen")) {
                    "usage" ->
                        UsageScreen(
                            state,
                            now(this),
                            week.last().apps.map {
                                AppTime(it.key, appLabel(this, it.key), it.value)
                            },
                            week,
                            true,
                            {},
                        ) {
                            Tabs("usage") {}
                        }
                    "home" ->
                        Home(
                            state.copy(
                                name = "Sam",
                                limits =
                                    state.limits +
                                        ("com.google.android.apps.photos" to Limit(5, 10)),
                                spent = mapOf("com.google.android.youtube" to 9 * 60_000L),
                            ),
                            now(this),
                            (state.limits.keys + "com.google.android.apps.photos").associateWith {
                                appLabel(this, it)
                            },
                            listOf(
                                    2,
                                    0,
                                    0,
                                    0,
                                    0,
                                    0,
                                    3,
                                    9,
                                    14,
                                    4,
                                    2,
                                    5,
                                    16,
                                    8,
                                    3,
                                    2,
                                    4,
                                    11,
                                    19,
                                    0,
                                    0,
                                    0,
                                    0,
                                    0,
                                )
                                .map { it * 60_000L },
                            274,
                            true,
                            true,
                            {},
                            {},
                            {},
                            {},
                            null,
                            {},
                            {},
                        ) {
                            Tabs("home") {}
                        }
                    "guess" -> {
                        var half by remember {
                            mutableIntStateOf(intent.getIntExtra("guess", 630) / 30)
                        }
                        Guess(half, { half = it }, {}, {})
                    }
                    "needs" -> Checklist(needs(intent.getIntExtra("on", 2)), true, {}, {}, null, {})
                    "settings" ->
                        SettingsScreen(
                            state.copy(name = "Sam", message = "Call Mum first."),
                            now(this),
                            needs(5),
                            null,
                            "0.1.3",
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                        ) {
                            Tabs("settings") {}
                        }
                    "modes" ->
                        ModesScreen(
                            State(
                                modes =
                                    suggestedModes()
                                        .associate {
                                            it.id to
                                                it.copy(
                                                    apps = setOf("a", "b"),
                                                    days = if (it.id == 2) emptySet() else it.days,
                                                )
                                        }
                                        .filterKeys { it != 3 },
                                timed =
                                    listOf(
                                        Timed(
                                            1,
                                            "Work",
                                            setOf("a", "b"),
                                            Deadline.after(now(this), 90 * 60_000L),
                                        )
                                    ),
                            ),
                            now(this),
                            {},
                        ) {
                            Tabs("modes") {}
                        }
                    "limit" ->
                        LimitScreen(
                            null,
                            null,
                            average.filterKeys { it in state.limits },
                            { false },
                            {},
                            {},
                            {},
                        )
                    else -> Reveal(intent.getIntExtra("guess", 180), average, {}, {})
                }
            }
        }
    }

    private fun needs(on: Int) =
        listOf(
                Triple(R.drawable.ic_usage, getString(R.string.need_usage), ""),
                Triple(
                    R.drawable.ic_layers,
                    getString(R.string.need_overlay),
                    getString(R.string.need_overlay_find),
                ),
                Triple(R.drawable.ic_battery, getString(R.string.need_background), ""),
                Triple(R.drawable.ic_notifications, getString(R.string.need_notifications), ""),
                Triple(R.drawable.ic_maker_battery, getString(R.string.need_maker, "OPPO"), ""),
            )
            .mapIndexed { i, (icon, title, hint) ->
                Need(
                    icon,
                    title,
                    getString(R.string.need_maker_body),
                    i < on,
                    hint,
                    manual = i == 4,
                ) {}
            }
}
