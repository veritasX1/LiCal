package io.github.veritasx1.lical

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** LiCal as the phone's calendar app: other apps' "Termin hinzufügen", a day, an .ics file – into the editor, unsaved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE")
class IncomingTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store = Store(null)

    @Test
    fun insertFromAnotherApp() {
        val begin = LocalDateTime.of(2026, 10, 20, 18, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 2 * 3_600_000L)
            .putExtra(CalendarContract.Events.TITLE, "Konzert").putExtra(CalendarContract.Events.EVENT_LOCATION, "Kiel")
        val incoming = IncomingIntents.read(context, store, intent)!!
        val event = incoming.request!!.event
        assertTrue(incoming.request!!.isNew)
        assertEquals(listOf("Konzert", "Kiel", "2026-10-20T18:30", "2026-10-20T20:30", store.defaultCalendar()),
            listOf(event.title, event.location, event.start, event.end, event.calendar))
        assertEquals(LocalDate.of(2026, 10, 20), incoming.day)
        assertTrue(store.events.isEmpty())  // nothing saved without ✓
    }

    /** Nonsense in the repetition or the time (card f4d478a9): once, and said; nothing that could not be shown later. */
    @Test
    fun nonsenseFromOutside() {
        val file = File.createTempFile("einladung", ".ics").apply {
            writeText("BEGIN:VEVENT\r\nSUMMARY:Sommerfest\r\nDTSTART:20261231T100000\r\nRRULE:FREQ=WEEKLY;UNTIL=morgenfrueh\r\nEND:VEVENT")
        }
        val request = IncomingIntents.read(context, store, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(file), "text/calendar"))!!.request!!
        assertNull(request.event.rrule); assertTrue("nur einmal" in request.hint!!)
        val sent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, Long.MAX_VALUE / 2)
            .putExtra(CalendarContract.Events.RRULE, "FREQ=DAILY;COUNT=99999999999")
        val other = IncomingIntents.read(context, store, sent)!!.request!!
        assertNull(other.event.rrule); assertTrue("nur einmal" in other.hint!!)
        // A calendar that has such an event already shows the others, and it once.
        val day = LocalDate.of(2026, 12, 31)
        val bad = request.event.copy(rrule = "FREQ=WEEKLY;UNTIL=morgenfrueh"); val good = bad.copy(id = "gut", title = "Zahnarzt", rrule = "FREQ=WEEKLY")
        assertEquals(listOf("Sommerfest", "Zahnarzt"), Rules.occurrences(listOf(bad, good), day, day.plusDays(1)).map { it.title })
        assertEquals(listOf("Zahnarzt"), Rules.occurrences(listOf(bad, good), day.plusDays(7), day.plusDays(8)).map { it.title })
    }

    /** A file without an event LiCal can read only opened the calendar, without a word (card 1185f397). */
    @Test
    fun unreadableFileIsNamed() {
        fun open(text: String?): Incoming {
            val file = File.createTempFile("einladung", ".ics")
            if (text == null) file.delete() else file.writeText(text)
            val incoming = IncomingIntents.read(context, store, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(file), "text/calendar"))!!
            if (incoming.unreadable != null) assertEquals(file.name, incoming.unreadable)
            return incoming
        }
        for (text in listOf("kein Kalender", "", null, "BEGIN:VEVENT\r\nSUMMARY:Silvester\r\nDTSTART:99991231T230000\r\nEND:VEVENT"))
            open(text).let { assertTrue("$text", it.unreadable != null); assertNull(it.request) }
        open("BEGIN:VEVENT\r\nSUMMARY:Silvester\r\nDTSTART:20261231T230000\r\nEND:VEVENT").let { assertNull(it.unreadable); assertEquals("Silvester", it.request!!.event.title) }
    }

    /** Only the first event of a file is taken over – that is said now (card 68e7702b). */
    @Test
    fun moreThanOneEventIsSaid() {
        fun hint(vararg extra: String): String? {
            val file = File.createTempFile("einladung", ".ics").apply { writeText(extra.joinToString("") { "BEGIN:VEVENT\r\nSUMMARY:Probe\r\nDTSTART:20261022T190000\r\n${it}END:VEVENT\r\n" }) }
            return IncomingIntents.read(context, store, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(file), "text/calendar"))!!.request!!.hint
        }
        assertNull(hint("")); assertNull(hint("RRULE:FREQ=DAILY\r\n", "RECURRENCE-ID:20261023T190000\r\n"))
        assertEquals("In dieser Datei stehen 3 Termine. LiCal kann bisher nur den ersten hinzufügen.", hint("", "", ""))
        assertEquals("In dieser Datei stehen 2 Termine. LiCal kann bisher nur den ersten hinzufügen. Die Wiederholung ist nicht lesbar. LiCal trägt den Termin nur einmal ein.", hint("RRULE:Unsinn\r\n", ""))
    }

    /** These words stayed German in every language (card 68e7702b). */
    @Test
    fun wordsFollowTheLanguage() {
        val before = io.github.veritasx1.lical.i18n.I18n.pinned
        io.github.veritasx1.lical.i18n.I18n.init(context)
        try {
            for ((language, words) in mapOf("de" to listOf("Benutzerdefiniert", "Berlin (Europa)"), "en" to listOf("Custom", "Berlin (Europe)"), "fr" to listOf("Personnalisé", "New York (Amérique)"))) {
                io.github.veritasx1.lical.i18n.I18n.pinned = language
                assertEquals(words, listOf(Editing.repeatLabel("FREQ=DAILY;INTERVAL=3"), Settings.zoneLabel(if (language == "fr") "America/New_York" else "Europe/Berlin")))
            }
        } finally { io.github.veritasx1.lical.i18n.I18n.pinned = before }
    }

    @Test
    fun icsFileAndDay() {
        val file = File.createTempFile("einladung", ".ics").apply {
            writeText("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Elternabend\r\nDTSTART:20261022T190000\r\nDTEND:20261022T203000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n")
        }
        val incoming = IncomingIntents.read(context, store, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(file), "text/calendar"))!!
        assertEquals("Elternabend" to "2026-10-22T19:00", incoming.request!!.event.title to incoming.request!!.event.start)
        val millis = LocalDate.of(2026, 12, 24).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 3_600_000
        val day = IncomingIntents.read(context, store, Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/$millis")))!!
        assertEquals(Screen.Day to LocalDate.of(2026, 12, 24), day.screen to day.day)
        assertNull(IncomingIntents.read(context, store, Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org"))))
    }
}
