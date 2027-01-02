package io.github.veritasx1.lical

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Card 55cdb244: an .ics file with a birthday of 1980 closed the app – the day view had pages for ten years only, the
 *  other views for fifty. Every day of the years 1 to 9999 opens, and from there the month and the year. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FarDaysTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shown(text: String) = assertTrue(text, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty())

    /** Day → month (in this look) → year, as with the red back button. */
    private fun through(day: LocalDate, mode: MonthMode) {
        Settings.init(ApplicationProvider.getApplicationContext())
        Settings.monthMode = mode
        val store = Store(null).apply {
            events.add(Event(id = "g1", calendar = "privat", title = "Geburtstag", allDay = true, start = Rules.stamp(day), end = Rules.stamp(day.plusDays(1))))
        }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.waitForIdle()
        shown("Geburtstag"); shown(Dates.text(day))
        compose.onAllNodesWithText(MONTHS[day.monthValue - 1]).onFirst().performClick()
        compose.waitForIdle()
        shown("${day.year}")
        compose.onAllNodesWithText("${day.year}", substring = true).onFirst().performClick()
        compose.waitForIdle()
        shown("${day.year}")
    }

    @Test fun birthday1980() = through(LocalDate.of(1980, 5, 12), MonthMode.Compact)
    @Test fun year1900InDetails() = through(LocalDate.of(1900, 2, 28), MonthMode.Details)
    @Test fun year2100Stacked() = through(LocalDate.of(2100, 6, 15), MonthMode.Stacked)
    @Test fun year1500() = through(LocalDate.of(1500, 6, 15), MonthMode.Compact)
    @Test fun lastYearInDetails() = through(LocalDate.of(9999, 6, 15), MonthMode.Details)

    @Test
    fun aMomentBeyondAllYears() {
        val far = IncomingIntents.read(compose.activity, Store(null), Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/${Long.MAX_VALUE}")))!!
        compose.setContent { LiCalApp(Store(null), dark = false, start = far.screen, startDay = far.day) }
        compose.waitForIdle()
        shown(Dates.text(LAST_DAY))
    }

    @Test
    fun birthdayFromAFile() {
        val file = File.createTempFile("geburtstag", ".ics").apply {
            writeText("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Geburtstag Max\r\nDTSTART;VALUE=DATE:19800512\r\nRRULE:FREQ=YEARLY\r\nEND:VEVENT\r\nEND:VCALENDAR")
        }
        val incoming = IncomingIntents.read(compose.activity, Store(null), Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(file), "text/calendar"))!!
        assertEquals(LocalDate.of(1980, 5, 12), incoming.day)
        compose.setContent { LiCalApp(Store(null), dark = false, start = incoming.screen, startDay = incoming.day, request = incoming.request) }
        compose.waitForIdle()
        shown("Neuer Termin")
    }

    /** The rows made on demand are the ones the list had, and the names of the months stay where they were. */
    @Test
    fun rowsAsBefore() {
        val center = YearMonth.of(2027, 1)
        val before = (-120..120).flatMap { offset ->
            val month = center.plusMonths(offset.toLong())
            Rules.monthWeeks(month.year, month.monthValue).mapIndexed { i, days -> WeekRowData(month, days, i == 0) }
        }
        val rows = MonthRows(center, 120)
        assertEquals(before, rows.toList())
        for ((i, row) in before.withIndex()) if (row.first) assertEquals(i, rows.firstWeek(row.month))
        assertNull(rows.firstWeek(center.plusMonths(121))); assertNull(rows.firstWeek(center.minusMonths(121)))
        for (month in listOf(YearMonth.of(1, 1), YearMonth.of(9999, 12))) assertEquals(month, MonthRows(month).let { it[it.firstWeek(month)!!].month })
    }
}
