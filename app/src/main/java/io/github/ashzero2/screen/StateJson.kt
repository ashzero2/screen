package io.github.ashzero2.screen

import io.github.ashzero2.screen.core.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/** Raise this when the format changes, and teach [toState] to read the older one. */
private const val FORMAT = 1

fun State.toJson(): JSONObject = JSONObject().apply {
    put("format", FORMAT)
    put("limits", JSONObject().also { o ->
        limits.forEach { (pkg, l) -> o.put(pkg, JSONObject().put("opens", l.opens).put("minutes", l.minutes)) }
    })
    put("later", JSONObject().also { o ->
        later.forEach { (pkg, l) ->
            o.put(pkg, JSONObject().put("from", l.from.toString()).apply {
                l.limit?.let { put("opens", it.opens); put("minutes", it.minutes) }
            })
        }
    })
    schedule?.let { put("start", it.start.toString()); put("end", it.end.toString()) }
    blockNow?.let { put("blockNow", it.toJson()) }
    opensDay?.let { put("day", it.toString()) }
    put("opens", JSONObject(opens))
    put("grants", JSONObject().also { o -> grants.forEach { (pkg, d) -> o.put(pkg, d.toJson()) } })
}

fun JSONObject.toState(): State {
    require(getInt("format") <= FORMAT) { "saved by a newer version of the app" }
    return State(
        limits = getJSONObject("limits").let { o ->
            o.toMap { k -> o.getJSONObject(k).toLimit() }
        },
        later = optJSONObject("later")?.let { o ->
            o.toMap { k -> o.getJSONObject(k).let { Later(LocalDate.parse(it.getString("from")), if (it.has("opens")) it.toLimit() else null) } }
        }.orEmpty(),
        schedule = if (has("start")) Schedule(LocalTime.parse(getString("start")), LocalTime.parse(getString("end"))) else null,
        blockNow = optJSONObject("blockNow")?.toDeadline(),
        opensDay = if (has("day")) LocalDate.parse(getString("day")) else null,
        opens = getJSONObject("opens").let { o -> o.toMap(o::getInt) },
        grants = getJSONObject("grants").let { o -> o.toMap { k -> o.getJSONObject(k).toDeadline() } },
    )
}

private fun JSONObject.toLimit() = Limit(getInt("opens"), getInt("minutes"))
private fun Deadline.toJson() = JSONObject().put("wall", wall).put("elapsed", elapsed).put("boot", boot)
private fun JSONObject.toDeadline() = Deadline(getLong("wall"), getLong("elapsed"), getInt("boot"))
private fun <T> JSONObject.toMap(value: (String) -> T): Map<String, T> = keys().asSequence().associateWith(value)
