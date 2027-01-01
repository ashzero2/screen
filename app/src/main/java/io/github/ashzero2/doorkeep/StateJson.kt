package io.github.ashzero2.doorkeep

import io.github.ashzero2.doorkeep.core.Deadline
import io.github.ashzero2.doorkeep.core.Grant
import io.github.ashzero2.doorkeep.core.Later
import io.github.ashzero2.doorkeep.core.LaterMode
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.MESSAGE_LENGTH
import io.github.ashzero2.doorkeep.core.Mode
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.REQUEST_STEPS
import io.github.ashzero2.doorkeep.core.Request
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.Timed
import io.github.ashzero2.doorkeep.core.WAIT_GROWS
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.json.JSONArray
import org.json.JSONObject

/** Raise this when the format changes, and teach [toState] to read the older one. */
private const val FORMAT = 1

/**
 * Up to 0.1.2 the door said "You wanted this time for" above one of these words. Now the message
 * stands alone, so they become whole sentences. The user's own words stay as they were.
 */
private val OLD_REASONS =
    mapOf(
        "Sleep" to "I want this time for sleep.",
        "Studies" to "I want this time for my studies.",
        "Family" to "I want this time for my family.",
        "Prayer" to "I want this time for prayer.",
        "Exercise" to "I want this time for exercise.",
    )

fun State.toJson(): JSONObject =
    JSONObject().apply {
        put("format", FORMAT)
        put(
            "limits",
            JSONObject().also { o ->
                limits.forEach { (pkg, l) -> o.put(pkg, JSONObject().putLimit(l)) }
            },
        )
        put(
            "later",
            JSONObject().also { o ->
                later.forEach { (pkg, l) ->
                    o.put(
                        pkg,
                        JSONObject().put("from", l.from.toString()).apply {
                            l.limit?.let(::putLimit)
                        },
                    )
                }
            },
        )
        put("modes", JSONArray(modes.values.map { it.toJson() }))
        put(
            "laterModes",
            JSONObject().also { o ->
                laterModes.forEach { (id, l) ->
                    o.put(
                        "$id",
                        JSONObject().put("from", l.from.toString()).apply {
                            l.mode?.let { put("mode", it.toJson()) }
                        },
                    )
                }
            },
        )
        put(
            "timed",
            JSONArray(
                timed.map {
                    JSONObject()
                        .put("mode", it.mode)
                        .put("name", it.name)
                        .put("apps", JSONArray(it.apps))
                        .put("until", it.until.toJson())
                }
            ),
        )
        opensDay?.let { put("day", it.toString()) }
        put("opens", JSONObject(opens))
        put(
            "grants",
            JSONObject().also { o ->
                grants.forEach { (pkg, g) ->
                    o.put(pkg, g.until.toJson().put("daily", g.daily).put("minutes", g.minutes))
                }
            },
        )
        put("keptMs", JSONObject(kept))
        put("returns", returns)
        put("passesUsed", passesUsed)
        request?.let {
            put(
                "request",
                JSONObject()
                    .put("pkg", it.pkg)
                    .put("ready", it.ready.toJson())
                    .put("expires", it.expires.toJson()),
            )
        }
        put("requestsUsed", requestsUsed)
        put("requestWait", requestWait)
        put("undo", JSONObject().also { o -> undo.forEach { (pkg, d) -> o.put(pkg, d.toJson()) } })
        put("left", left)
        put("spent", JSONObject(spent))
        put("wait", wait)
        put("warn", warn)
        put("name", name)
        put("message", message)
        put(
            "lastOpened",
            JSONObject().also { o -> lastOpened.forEach { (pkg, t) -> o.put(pkg, t.toString()) } },
        )
        put("showLast", showLast)
        put("wallpaper", wallpaper)
        put("makerBattery", makerBattery)
        put(
            "passes",
            JSONObject().also { o -> passes.forEach { (pkg, d) -> o.put(pkg, d.toJson()) } },
        )
    }

fun JSONObject.toState(): State {
    require(getInt("format") <= FORMAT) { "saved by a newer version of the app" }
    return State(
        limits =
            getJSONObject("limits").let { o ->
                o.toMap { k -> o.getJSONObject(k).toLimit() }
            },
        later =
            optJSONObject("later")
                ?.let { o ->
                    o.toMap { k ->
                        o.getJSONObject(k).let {
                            Later(
                                LocalDate.parse(it.getString("from")),
                                if (it.has("opens")) it.toLimit() else null,
                            )
                        }
                    }
                }
                .orEmpty(),
        modes =
            optJSONArray("modes")?.objects()?.map { it.toMode() }.orEmpty().associateBy { it.id },
        laterModes =
            optJSONObject("laterModes")
                ?.let { o ->
                    o.toMap { k ->
                        o.getJSONObject(k).let {
                            LaterMode(
                                LocalDateTime.parse(it.getString("from")),
                                it.optJSONObject("mode")?.toMode(),
                            )
                        }
                    }
                }
                .orEmpty()
                .mapKeys { it.key.toInt() },
        timed =
            optJSONArray("timed")
                ?.objects()
                ?.map {
                    Timed(
                        it.getInt("mode"),
                        it.getString("name"),
                        it.getJSONArray("apps").strings().toSet(),
                        it.getJSONObject("until").toDeadline(),
                    )
                }
                .orEmpty(),
        opensDay = if (has("day")) LocalDate.parse(getString("day")) else null,
        opens = getJSONObject("opens").let { o -> o.toMap(o::getInt) },
        grants =
            getJSONObject("grants").let { o ->
                o.toMap { k ->
                    val saved = o.getJSONObject(k)
                    // Older versions didn't save the kind of session, so go by the app's limit.
                    val byLimit = getJSONObject("limits").optJSONObject(k)?.toLimit()?.daily == true
                    Grant(
                        saved.toDeadline(),
                        saved.optBoolean("daily", byLimit),
                        saved.optInt("minutes"),
                    )
                }
            },
        kept = optJSONObject("keptMs")?.let { o -> o.toMap(o::getLong) }.orEmpty(),
        returns = optInt("returns"),
        passesUsed = optInt("passesUsed"),
        request =
            optJSONObject("request")?.let {
                Request(
                    it.getString("pkg"),
                    it.getJSONObject("ready").toDeadline(),
                    it.getJSONObject("expires").toDeadline(),
                )
            },
        requestsUsed = optInt("requestsUsed"),
        requestWait = optInt("requestWait", REQUEST_STEPS.first()),
        undo = optJSONObject("undo")?.deadlines().orEmpty(),
        left = optInt("left"),
        passes = optJSONObject("passes")?.deadlines().orEmpty(),
        spent = optJSONObject("spent")?.let { o -> o.toMap(o::getLong) }.orEmpty(),
        wait = optInt("wait", 5),
        warn = optInt("warn", 2),
        name = optString("name"),
        message =
            if (has("message")) getString("message")
            else optString("reason").let { OLD_REASONS[it] ?: it },
        lastOpened =
            optJSONObject("lastOpened")
                ?.let { o -> o.toMap { LocalTime.parse(o.getString(it)) } }
                .orEmpty(),
        showLast = optBoolean("showLast", true),
        wallpaper = optBoolean("wallpaper"),
        makerBattery = optBoolean("makerBattery"),
    )
}

/** Only the limits and modes in force. Today's counts and the user's name stay on the phone. */
fun State.toBackup(now: Now): String =
    State(
            limits = weekLimitsOn(now.local.toLocalDate()),
            modes = modesAt(now.local),
            wait = wait,
            warn = warn,
            requestWait = requestWait,
            message = message,
            showLast = showLast,
        )
        .toJson()
        .put("backup", "doorkeep")
        .toString(2)

// Far more than the app itself offers, but small enough that sums can't overflow.
private const val MOST_OPENS = 1_000
private const val DAY_MINUTES = 24 * 60
private const val MOST_MODE_ID = 1_000_000
private const val MOST_NAME = 100

/**
 * Throws if [text] is not a usable backup. Apps in [never] are dropped, because blocking them could
 * make the phone unusable.
 */
fun readBackup(text: String, never: Set<String>): State {
    val json = JSONObject(text)
    require(json.optString("backup") == "doorkeep") { "not a backup" }
    val s = json.toState()
    require(
        s.wait in WAIT_GROWS..60 &&
            s.warn in 0..60 &&
            s.message.length <= MESSAGE_LENGTH &&
            (s.requestWait == 0 || s.requestWait in REQUEST_STEPS) &&
            s.limits.values
                .flatMap { listOfNotNull(it, it.weekend) }
                .all { it.opens in 0..MOST_OPENS && it.minutes in 1..DAY_MINUTES } &&
            s.modes.all { (id, m) ->
                id in 1..MOST_MODE_ID && m.name.isNotBlank() && m.name.length <= MOST_NAME
            }
    ) {
        "bad numbers"
    }
    return State(
        limits = s.limits - never,
        modes =
            s.modes
                .mapValues { (_, m) -> m.copy(apps = m.apps - never) }
                .filterValues { it.apps.isNotEmpty() },
        wait = s.wait,
        warn = s.warn,
        requestWait = s.requestWait,
        message = s.message,
        showLast = s.showLast,
    )
}

fun Mode.toJson(): JSONObject =
    JSONObject()
        .put("id", id)
        .put("name", name)
        .put("apps", JSONArray(apps))
        .put("days", JSONArray(days.map { it.value }))
        .put("start", start.toString())
        .put("end", end.toString())

fun JSONObject.toMode() =
    Mode(
        getInt("id"),
        getString("name"),
        getJSONArray("apps").strings().toSet(),
        getJSONArray("days").let { a -> List(a.length()) { DayOfWeek.of(a.getInt(it)) } }.toSet(),
        LocalTime.parse(getString("start")),
        LocalTime.parse(getString("end")),
    )

private fun JSONArray.objects() = List(length(), ::getJSONObject)

private fun JSONArray.strings() = List(length(), ::getString)

private fun JSONObject.deadlines() = toMap { getJSONObject(it).toDeadline() }

private fun JSONObject.putLimit(l: Limit): JSONObject =
    put("opens", l.opens).put("minutes", l.minutes).apply {
        l.weekend?.let { put("weekend", JSONObject().putLimit(it)) }
    }

private fun JSONObject.toLimit(): Limit =
    Limit(
        getInt("opens"),
        getInt("minutes"),
        // A weekend has no weekend of its own, whatever a file says.
        optJSONObject("weekend")?.let { Limit(it.getInt("opens"), it.getInt("minutes")) },
    )

private fun Deadline.toJson() =
    JSONObject().put("wall", wall).put("elapsed", elapsed).put("boot", boot).put("length", length)

private fun JSONObject.toDeadline() =
    Deadline(
        getLong("wall"),
        getLong("elapsed"),
        getInt("boot"),
        optLong("length", Long.MAX_VALUE),
    )

private fun <T> JSONObject.toMap(value: (String) -> T): Map<String, T> =
    keys().asSequence().associateWith(value)
