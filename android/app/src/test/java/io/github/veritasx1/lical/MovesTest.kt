package io.github.veritasx1.lical

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Card 51385f76: an event held and dragged to another time in the day view, and taken back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
class MovesTest {
    @get:Rule val compose = createComposeRule()
    private val day = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1)
    private val coffee = Event("k", "privat", "Kaffee", false, "${day}T10:00", "${day}T11:30", notes = "Kuchen", alerts = listOf(15))
    private val choir = Event("c", "privat", "Chor", false, "${day.minusWeeks(1)}T10:00", "${day.minusWeeks(1)}T11:00", rrule = "FREQ=WEEKLY")

    private fun store(vararg events: Event) = Store(null).apply { replaceAll(events.toList()) }
    private fun on(store: Store, date: LocalDate) = store.occurrences(date, date.plusDays(1)).filter { it.event.calendar != Holidays.CALENDAR }
    private fun starts(store: Store, date: LocalDate) = on(store, date).map { it.start.drop(11) }

    private fun open(store: Store) {
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.waitForIdle()
    }

    /** Hold, then down by so many hours. */
    private fun drag(title: String, hours: Float, release: Boolean = true) {
        compose.onNodeWithText(title).performTouchInput {
            down(center); advanceEventTime(900)
            repeat(10) { moveBy(Offset(0f, hours * 52.dp.toPx() / 10)) }
            if (release) up()
        }
        compose.waitForIdle()
    }

    // ---- the rules ----

    @Test
    fun quartersOfAnHourOnThisDay() {
        assertEquals(listOf(0, 15, 15, -15, 60), listOf(7f, 8f, 22f, -8f, 61f).map { Moves.snapped(it, 600) })
        assertEquals(-600, Moves.snapped(-5000f, 600))
        assertEquals(23 * 60 + 45 - 600, Moves.snapped(5000f, 600))
        assertEquals(0, Moves.snapped(300f, 23 * 60 + 50))      // starts later than the last quarter: stays
    }

    /** Card c568cc7d: half a second at the edge is not more than a quarter of an hour, and the long way stays quick. */
    @Test
    fun theDayStartsToScrollSlowly() {
        assertEquals(listOf(0f, 40f, 220f, 400f, 420f), listOf(0.2f, 0.3f, 1.3f, 2.3f, 9f).map { Math.round(Moves.edgeSpeed(it)).toFloat() })
        fun way(seconds: Float) = (0 until (seconds * 120).toInt()).sumOf { (Moves.edgeSpeed(it / 120f) / 120f).toDouble() }          // dp
        assertTrue(way(0.5f).toString(), way(0.5f) < 52 / 4.0)
        assertTrue(way(5f).toString(), way(5f) > 52 * 10)
    }

    @Test
    fun keepsEverythingButTheTime() {
        val store = store(coffee)
        val done = Moves.move(store, on(store, day).single(), 75)!!
        assertEquals(coffee.copy(start = "${day}T11:15", end = "${day}T12:45"), store.event("k"))
        assertTrue(done.undo(store))
        assertEquals(listOf(coffee), store.events.toList())
    }

    @Test
    fun onlyThisOneOfASeries() {
        val store = store(choir)
        val item = on(store, day).single()
        assertNull("a series asks first", Moves.move(store, item, 60))
        assertEquals(listOf(choir), store.events.toList())
        val done = Moves.move(store, item, 60, onlyThis = true)!!
        assertEquals(listOf("10:00", "11:00", "10:00"), listOf(-1L, 0L, 1L).flatMap { starts(store, day.plusWeeks(it)) })
        assertTrue(done.undo(store))
        assertEquals(listOf(choir), store.events.toList())
    }

    @Test
    fun allAfterItOfASeries() {
        val store = store(choir)
        val done = Moves.move(store, on(store, day).single(), -30, onlyThis = false)!!
        assertEquals(listOf("10:00", "09:30", "09:30"), listOf(-1L, 0L, 1L).flatMap { starts(store, day.plusWeeks(it)) })
        assertTrue(done.undo(store))
        assertEquals(listOf(choir), store.events.toList())
    }

    /** In its own zone it moves by the same time. */
    @Test
    fun anotherZone() {
        val trip = coffee.copy(tz = "America/New_York", start = "${day}T08:00", end = "${day}T09:00")
        val store = store(trip)
        val item = on(store, day).firstOrNull() ?: return          // this computer's zone may show it on another day
        Moves.move(store, item, 45)
        assertEquals(trip.copy(start = "${day}T08:45", end = "${day}T09:45"), store.event("k"))
    }

    /** The clock changes in the night (card 0f57944b): 28.03.2027 has no 02:30, 31.10.2027 has it twice. Nothing is lost or doubled, and
     *  taking it back restores all. */
    private fun inTheNight(event: Event, date: LocalDate, minutes: Int, stored: Pair<String, String>, shown: String) {
        val before = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"))
        try {
            val store = store(event)
            assertEquals(listOf("01:30"), starts(store, date))
            val done = Moves.move(store, on(store, date).single(), minutes)!!
            assertEquals(event.copy(start = stored.first, end = stored.second), store.event("k"))
            assertEquals(listOf(shown), starts(store, date))
            assertTrue(done.undo(store))
            assertEquals(listOf(event), store.events.toList())
        } finally { java.util.TimeZone.setDefault(before) }
    }
    private val spring = LocalDate.of(2027, 3, 28)
    private val autumn = LocalDate.of(2027, 10, 31)

    /** Without a zone the time on the clock counts, whatever the night does. */
    @Test
    fun clockChangeWithoutZone() {
        for (date in listOf(spring, autumn)) {
            val night = coffee.copy(start = "${date}T01:30", end = "${date}T02:30")
            inTheNight(night, date, 60, "${date}T02:30" to "${date}T03:30", "02:30")
            inTheNight(night, date, 90, "${date}T03:00" to "${date}T04:00", "03:00")
        }
    }

    /** In New York nothing changes that night. Dropped in the missing hour it is shown after it; in the double hour the first counts. */
    @Test
    fun clockChangeWithAnotherZone() {
        fun trip(date: LocalDate, from: String, to: String) = coffee.copy(tz = "America/New_York", start = "${date.minusDays(1)}T$from", end = "${date.minusDays(1)}T$to")
        fun there(date: LocalDate, from: String, to: String) = "${date.minusDays(1)}T$from" to "${date.minusDays(1)}T$to"
        inTheNight(trip(spring, "20:30", "21:30"), spring, 60, there(spring, "21:30", "22:30"), "03:30")
        inTheNight(trip(spring, "20:30", "21:30"), spring, 90, there(spring, "21:00", "22:00"), "03:00")
        inTheNight(trip(autumn, "19:30", "20:30"), autumn, 60, there(autumn, "20:30", "21:30"), "02:30")
        inTheNight(trip(autumn, "19:30", "20:30"), autumn, 90, there(autumn, "22:00", "23:00"), "03:00")
    }

    @Test
    fun whatIsNotMoved() {
        val whole = coffee.copy(allDay = true, start = "$day", end = "${day.plusDays(1)}")
        val store = store(whole)
        assertNull(Moves.move(store, on(store, day).single(), 60))
        assertEquals(listOf(whole), store.events.toList())
        val other = store(coffee)
        val item = on(other, day).single()
        assertNull(Moves.move(other, item, 0))
        val holiday = item.copy(event = coffee.copy(id = "f", calendar = Holidays.CALENDAR))
        assertNull(Moves.move(store(holiday.event), holiday, 60))
    }

    /** Changed or deleted since: nothing newer is overwritten, nothing deleted comes back. */
    @Test
    fun noUndoOverSomethingNewer() {
        val store = store(coffee)
        val done = Moves.move(store, on(store, day).single(), 60)!!
        val newer = store.event("k")!!.copy(title = "Tee")
        store.put(newer)
        assertFalse(done.undo(store))
        assertEquals(newer, store.event("k"))
        store.delete("k")
        assertFalse(done.undo(store))
        assertNull(store.event("k"))
    }

    // ---- the day view ----

    @Test
    fun holdAndDrag() {
        val store = store(coffee)
        open(store)
        drag("Kaffee", 2f, release = false)
        compose.onNodeWithTag(MOVING_EVENT, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("12:00–13:30", useUnmergedTree = true).assertExists()
        System.getProperty("lical.shots")?.let { compose.onRoot().captureRoboImage("$it/termin-ziehen.png") }
        compose.onRoot().performTouchInput { up() }; compose.waitForIdle()
        assertEquals(listOf("12:00"), starts(store, day))
        compose.onAllNodesWithTag(MOVING_EVENT, useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithText("Termin verschoben").assertIsDisplayed()
        System.getProperty("lical.shots")?.let { compose.onRoot().captureRoboImage("$it/termin-verschoben.png") }
        compose.onNodeWithText("Rückgängig").performClick(); compose.waitForIdle()
        assertEquals(listOf(coffee), store.events.toList())
        compose.onNodeWithText("Termin verschoben").assertDoesNotExist()
    }

    /** The finger rests near the lower edge: the day scrolls on, and the event with it. */
    @Test
    fun scrollsAlongAtTheEdge() {
        val store = store(coffee)
        open(store)
        compose.onNodeWithText("Kaffee").performTouchInput {
            down(center); advanceEventTime(900)
            moveBy(Offset(0f, 560.dp.toPx())); advanceEventTime(5000); up()
        }
        compose.waitForIdle()
        assertTrue(starts(store, day).toString(), starts(store, day).single() > "21:30")
    }

    @Test
    fun aSwipeScrollsAndATapOpens() {
        val store = store(coffee)
        open(store)
        compose.onNodeWithText("Kaffee").performTouchInput {
            down(center); repeat(5) { moveBy(Offset(0f, 8.dp.toPx())) }; up()
        }
        compose.waitForIdle()
        assertEquals(listOf(coffee), store.events.toList())
        compose.onNodeWithText("Termin verschoben").assertDoesNotExist()
        compose.onNodeWithText("Kaffee").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Bearbeiten").assertIsDisplayed()
    }

    /** Held and let go without moving: nothing is changed, nothing opens. */
    @Test
    fun heldOnly() {
        val store = store(coffee)
        open(store)
        drag("Kaffee", 0f)
        assertEquals(listOf(coffee), store.events.toList())
        compose.onNodeWithText("Bearbeiten").assertDoesNotExist()
        compose.onNodeWithText("Termin verschoben").assertDoesNotExist()
    }

    @Test
    fun aSeriesAsks() {
        val store = store(choir)
        open(store)
        drag("Chor", 1f)
        assertEquals("nothing before the answer", listOf(choir), store.events.toList())
        compose.onNodeWithText("Abbrechen").performClick(); compose.waitForIdle()
        assertEquals(listOf(choir), store.events.toList())
        drag("Chor", 1f)
        compose.onNodeWithText("Nur diesen Termin sichern").performClick(); compose.waitForIdle()
        assertEquals(listOf("11:00", "10:00"), listOf(0L, 1L).flatMap { starts(store, day.plusWeeks(it)) })
        compose.onNodeWithText("Rückgängig").performClick(); compose.waitForIdle()
        assertEquals(listOf(choir), store.events.toList())
    }

    @Test
    fun undoGoesAfterTenSeconds() {
        val store = store(coffee)
        open(store)
        drag("Kaffee", 1f)
        compose.onNodeWithText("Rückgängig").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(10_500); compose.waitForIdle()
        compose.onNodeWithText("Rückgängig").assertDoesNotExist()
        assertEquals(listOf("11:00"), starts(store, day))
    }

    /** A free hour held still starts a new event there. */
    @Test
    fun aFreeHourStillMakesAnEvent() {
        val store = store(coffee)
        open(store)
        compose.onNodeWithText("Kaffee").performTouchInput {
            val at = Offset(centerX, bottom + 60.dp.toPx())
            down(at); advanceEventTime(900); up()
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Titel").assertExists()
        assertNotNull(store.event("k"))
    }
}
