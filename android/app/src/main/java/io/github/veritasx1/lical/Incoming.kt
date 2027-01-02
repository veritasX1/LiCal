package io.github.veritasx1.lical

import io.github.veritasx1.lical.i18n.tr

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.OpenableColumns
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** What another app asks LiCal as the phone's calendar app: open the calendar or a day, show an event,
 *  "Termin hinzufügen" (browser, mail, booking apps), open an .ics file. Nothing is saved without ✓. */
data class Incoming(val screen: Screen = Screen.Month, val day: LocalDate = LocalDate.now(), val request: EditRequest? = null,
                    /** An event's details, over its day (a tap on it in a widget, card c43d6ed1). */
                    val show: Occurrence? = null,
                    /** An .ics file without an event LiCal can read: its name, for the notice (card 1185f397). */
                    val unreadable: String? = null)

object IncomingIntents {
    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    private const val MAX_ICS = 512 * 1024
    private const val LAST_MILLIS = 253_402_128_000_000L          // 30 December 9999 – a year has four digits here

    fun read(context: Context, store: Store, intent: Intent?): Incoming? {
        intent ?: return null
        intent.getStringExtra(MainActivity.DAY)?.let { text ->
            val day = runCatching { LocalDate.parse(text) }.getOrNull() ?: return null
            return Incoming(Screen.Day, day, show = widgetEvent(store, intent, day))
        }
        val data = intent.data
        val type = intent.type ?: data?.let { runCatching { context.contentResolver.getType(it) }.getOrNull() }
        return when (intent.action) {
            Intent.ACTION_INSERT, Intent.ACTION_EDIT -> if (data?.authority == CalendarContract.AUTHORITY && data.pathSegments.firstOrNull() == "events"
                && data.lastPathSegment?.toLongOrNull() != null && intent.action == Intent.ACTION_EDIT) viewEvent(store, data.lastPathSegment!!.toLong())
                else insert(store, intent)
            Intent.ACTION_VIEW -> when {
                data == null -> null
                type == "text/calendar" || data.lastPathSegment?.endsWith(".ics", ignoreCase = true) == true -> file(context, store, intent)
                data.authority == CalendarContract.AUTHORITY && data.pathSegments.firstOrNull() == "time" ->
                    data.lastPathSegment?.toLongOrNull()?.let { Incoming(Screen.Day, Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()) }
                data.authority == CalendarContract.AUTHORITY && data.pathSegments.firstOrNull() == "events" ->
                    data.lastPathSegment?.toLongOrNull()?.let { viewEvent(store, it) }
                else -> null
            }
            else -> null
        }
    }

    /** The occurrence a widget showed – found again by event and start; gone (deleted, moved): just its day. */
    private fun widgetEvent(store: Store, intent: Intent, day: LocalDate): Occurrence? {
        val id = intent.getStringExtra(MainActivity.EVENT) ?: return null
        val start = intent.getStringExtra(MainActivity.START) ?: return null
        val from = runCatching { minOf(Rules.parse(start).date, day) }.getOrNull() ?: return null
        val found = store.occurrences(from, day.plusDays(1)).filter { it.event.id == id }
        return found.firstOrNull { it.start == start } ?: found.singleOrNull()
    }

    /** CalendarContract's "insert" extras – the way apps hand over an event. */
    private fun insert(store: Store, intent: Intent): Incoming {
        val zone = ZoneId.systemDefault()
        val allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
        val beginMillis = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1)
        val endMillis = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1).coerceAtMost(LAST_MILLIS)
        val base = Editing.newEvent(LocalDate.now(), LocalDateTime.now(), store.defaultCalendar(), java.util.UUID.randomUUID().toString().replace("-", ""))
        var event = base
        if (beginMillis in 1..LAST_MILLIS) {
            event = if (allDay) {
                val first = Instant.ofEpochMilli(beginMillis).atZone(ZoneOffset.UTC).toLocalDate()
                val last = if (endMillis > beginMillis) Instant.ofEpochMilli(endMillis).atZone(ZoneOffset.UTC).toLocalDate() else first.plusDays(1)
                base.copy(allDay = true, start = Rules.stamp(first), end = Rules.stamp(maxOf(last, first.plusDays(1))))
            } else {
                val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(beginMillis), zone)
                val end = if (endMillis > beginMillis) LocalDateTime.ofInstant(Instant.ofEpochMilli(endMillis), zone) else start.plusHours(1)
                base.copy(start = start.format(STAMP), end = end.format(STAMP))
            }
        }
        val rule = intent.getStringExtra(CalendarContract.Events.RRULE)
        event = event.copy(
            title = intent.getStringExtra(CalendarContract.Events.TITLE)?.trim().orEmpty().ifEmpty { tr("Neuer Termin") },
            location = intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION)?.trim().orEmpty(),
            notes = intent.getStringExtra(CalendarContract.Events.DESCRIPTION)?.trim().orEmpty(),
            rrule = rule?.ifEmpty { null }?.takeIf(Rules::ruleReadable),
        )
        return Incoming(Screen.Day, Rules.parse(event.start).date, EditRequest(event, null, true, focusTitle = false, hint = lost(!Rules.ruleReadable(rule))))
    }

    private fun viewEvent(store: Store, id: Long): Incoming? {
        val event = store.event(DEVICE + id) ?: return null
        return Incoming(Screen.Day, Rules.parse(event.start).date, EditRequest(event, if (event.rrule != null) event.start else null, false))
    }

    /** An .ics file (mail attachment, download): its first event, ready to be checked and saved. */
    private fun file(context: Context, store: Store, intent: Intent): Incoming? {
        val text = runCatching {
            context.contentResolver.openInputStream(intent.data!!)?.use { input -> input.readNBytesCompat(MAX_ICS).decodeToString() }
        }.getOrNull()
        val found = text?.let { Ics.fromIcs(it) } ?: return Incoming(unreadable = fileName(context, intent.data!!))
        val event = found.copy(id = java.util.UUID.randomUUID().toString().replace("-", ""), calendar = store.defaultCalendar())
        return Incoming(Screen.Day, Rules.parse(event.start).date, EditRequest(event, null, true, focusTitle = false, hint = Ics.hint(text)))
    }

    /** What the file is called where it lies. Another app's words: one line, not too long. */
    private fun fileName(context: Context, uri: Uri): String {
        val told = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return (told ?: uri.lastPathSegment).orEmpty().replace(Regex("\\p{C}+"), " ").trim().substringAfterLast('/').ifEmpty { ".ics" }.take(80)
    }

    private fun lost(rule: Boolean) = if (rule) tr("Die Wiederholung ist nicht lesbar. LiCal trägt den Termin nur einmal ein.") else null

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
