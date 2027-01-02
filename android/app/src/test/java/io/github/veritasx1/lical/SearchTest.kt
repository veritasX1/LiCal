package io.github.veritasx1.lical

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Card cf07ab69 (1): Android searches like Ubuntu – every word in title, place or note; each event once, at its next
 *  occurrence (else its last); coming ones first; hidden calendars not; a hit opens the details. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
class SearchTest {
    @get:Rule val compose = createComposeRule()
    private val out = System.getProperty("lical.shots")
    private val today = LocalDate.of(2026, 10, 8)

    private fun store() = Store(null).apply {
        events.add(Event(id = "a", calendar = "privat", title = "Zahnarzt", allDay = false, start = "2025-03-04T08:30", end = "2025-03-04T09:00", location = "Praxis Weber"))
        events.add(Event(id = "b", calendar = "privat", title = "Zahnarzt Kontrolle", allDay = false, start = "2026-11-02T10:00", end = "2026-11-02T10:30"))
        events.add(Event(id = "c", calendar = "arbeit", title = "Jour fixe", allDay = false, start = "2026-09-07T09:00", end = "2026-09-07T10:00",
            rrule = "FREQ=WEEKLY", notes = "Raum Weber"))
        events.add(Event(id = "d", calendar = "familie", title = "Elternabend", allDay = false, start = "2026-10-20T19:00", end = "2026-10-20T20:00"))
    }

    @Test
    fun findsLikeUbuntu() {
        val store = store()
        assertEquals(listOf("b", "a"), store.search("zahnarzt", today).map { it.event.id })          // coming first, then the past one
        assertEquals(listOf("2026-10-12T09:00", "2025-03-04T08:30"), store.search("Weber", today).map { it.start })   // series: next one
        assertEquals(listOf("a"), store.search("zahnarzt weber", today).map { it.event.id })        // every word
        assertTrue(store.search("   ", today).isEmpty())
        store.setHolidays(store.holidays.copy(visible = true, chosen = true))
        assertEquals(listOf("2026-12-25", "2026-12-26"), store.search("weihnachtstag", today).map { it.start })   // each once, the next one
        assertEquals(listOf("2027-10-03"), store.search("Tag der Deutschen", today).map { it.start })
        store.setHolidays(store.holidays.copy(visible = false, chosen = true)); assertTrue(store.search("weihnachtstag", today).isEmpty())
        store.setVisible("familie", false)
        assertTrue(store.search("Elternabend", today).isEmpty())                                    // hidden calendar
    }

    @Test
    fun hitOpensDetails() {
        val store = store()
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Month, startDay = today) }
        compose.onNodeWithContentDescription("Suchen").performClick()
        compose.onAllNodesWithContentDescription("Suchen").onLast().performTextReplacement("Zahnarzt")   // the field (the button stays below)
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/suche.png")
        compose.onNodeWithText("Praxis Weber").assertExists()
        compose.onNodeWithText("Zahnarzt Kontrolle").performClick()
        compose.onNodeWithText("Bearbeiten").assertExists()
        compose.onNodeWithText("Suche").assertExists()                                              // named by where it came from
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.onNodeWithText("Zahnarzt Kontrolle").assertExists()                                 // back to the hits
        compose.onNodeWithContentDescription("Suche leeren").performClick()
        compose.onNodeWithText("Zahnarzt Kontrolle").assertDoesNotExist(); compose.onNodeWithContentDescription("Suche leeren").assertDoesNotExist()
        compose.onAllNodesWithContentDescription("Suchen").onLast().performTextReplacement("Zahnarzt"); compose.onNodeWithText("Zahnarzt Kontrolle").assertExists()
        compose.onNodeWithContentDescription("Suche schließen").performClick()
        compose.onNodeWithText("Zahnarzt Kontrolle").assertDoesNotExist()
    }
}
