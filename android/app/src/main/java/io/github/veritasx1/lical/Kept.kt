package io.github.veritasx1.lical

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import org.json.JSONObject
import java.time.LocalDate

/* Card f4c7f6cf: when Android ends LiCal in the background, the open sheet comes back with everything that was typed. Android keeps this
 * in its memory and ends an app that hands over about 1 MB – what is larger than [MOST] is not kept. */

private const val MOST = 100_000
private fun kept(json: JSONObject): String? = json.toString().takeIf { it.length <= MOST }

/** The open sheet. An event deleted meanwhile becomes a new one, a single event: nothing typed is lost, and no series comes back. */
internal fun requestSaver(store: Store) = Saver<MutableState<EditRequest?>, String>(
    save = { state -> state.value?.let { request ->
        kept(JSONObject().put("event", Store.eventJson(request.event)).put("new", request.isNew).put("focus", request.focusTitle).put("start", request.occurrenceStart).put("hint", request.hint)) } },
    restore = { text -> mutableStateOf(JSONObject(text).run {
        val event = Store.eventFrom(getJSONObject("event"))
        val request = EditRequest(event, optString("start").ifEmpty { null }, getBoolean("new"), getBoolean("focus"), optString("hint").ifEmpty { null })
        if (request.isNew || store.isReadOnly(event.calendar) || store.event(event.id) != null) request
        else EditRequest(event.copy(id = java.util.UUID.randomUUID().toString().replace("-", ""), rrule = null, exdates = emptyList()), null, true, focusTitle = false, gone = true)
    }) },
)

/** What was typed into it. */
internal fun draftSaver(request: EditRequest) = Saver<MutableState<Event>, String>(
    save = { kept(Store.eventJson(it.value)) },
    restore = { text -> mutableStateOf(Store.eventFrom(JSONObject(text)).let { if (request.gone) it.copy(id = request.event.id, rrule = null, exdates = emptyList()) else it }) },
)

/** The event shown: found again by its id and start, nothing once it is gone. */
internal fun shownSaver(store: Store) = Saver<MutableState<Occurrence?>, String>(
    save = { state -> state.value?.let { kept(JSONObject().put("id", it.event.id).put("start", it.start)) } },
    restore = { text -> mutableStateOf(JSONObject(text).let { json ->
        val day: LocalDate = Rules.parse(json.getString("start")).date
        store.occurrences(day, day.plusDays(1)).firstOrNull { it.event.id == json.getString("id") && it.start == json.getString("start") }
    }) },
)
