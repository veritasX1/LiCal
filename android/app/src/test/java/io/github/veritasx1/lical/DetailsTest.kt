package io.github.veritasx1.lical

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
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

/** Card 45400a07: a tap shows the event first – its notes whole, links tappable (limail:// back into the mail). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
class DetailsTest {
    @get:Rule val compose = createComposeRule()
    private val out = System.getProperty("lical.shots")

    @Test
    fun detailsWithLinks() {
        val day = LocalDate.of(2026, 10, 8)
        val notes = "Zustellung zwischen 10 und 14 Uhr.\n\n— E-Mail von Paketdienst: Ihr Paket kommt heute\nlimail://message/abc123%40paket.example"
        val store = Store(null).apply {
            events.add(Event(id = "p1", calendar = "privat", title = "Paket", allDay = false, start = "2026-10-08T10:00", end = "2026-10-08T14:00", notes = notes))
        }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.onNodeWithText("Paket").performClick()
        compose.onNodeWithText("Bearbeiten").assertExists()
        compose.onNodeWithText(notes).assertExists()
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/termin-details.png")
        val linked = linked(notes, androidx.compose.ui.graphics.Color.Blue)
        val links = linked.getLinkAnnotations(0, linked.length).map { (it.item as androidx.compose.ui.text.LinkAnnotation.Url).url }
        assertEquals(listOf("limail://message/abc123%40paket.example"), links)
        compose.onNodeWithText("Bearbeiten").performClick()
        assertTrue(compose.onNodeWithText("Termin bearbeiten").fetchSemanticsNode() != null)
    }

    /** iOS 18 (cards 1d71cdef, b61c1670; Liquid Glass taken back 09.10.): the calendar changes right in the details' pop-up
     *  menu, „Termin löschen“ is the red row at the end and asks in an action sheet with „Abbrechen“. */
    @Test
    fun detailsChangeAndDelete() {
        val day = LocalDate.of(2026, 10, 7)
        val store = Store(null).apply {
            events.add(Event(id = "z1", calendar = "privat", title = "Zahnarzt", allDay = false, start = "2026-10-07T10:00", end = "2026-10-07T11:00"))
        }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.onNodeWithText("Zahnarzt").performClick()
        compose.onNodeWithContentDescription("Zurück").assertExists()
        compose.onAllNodesWithText("Oktober").onLast().assertExists()   // „‹ Oktober“: back, named by the month
        compose.onAllNodesWithText("Kalender").onLast().performClick()   // the details' row (the toolbar has one too)
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/details-menue-kalender.png")
        compose.onNodeWithText("Familie").performClick()
        assertEquals("familie", store.events.single().calendar)
        compose.onNodeWithText("Termin löschen").performClick()
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/details-loeschen-blatt.png")
        compose.onNodeWithText("Möchtest du diesen Termin wirklich löschen? Du kannst ihn danach nicht zurückholen.").assertExists()
        compose.onNodeWithText("Abbrechen").performClick()   // „Abbrechen“ changes nothing
        compose.waitForIdle()
        assertEquals(1, store.events.size)
        compose.onNodeWithText("Termin löschen").performClick()
        compose.onAllNodesWithText("Termin löschen").onLast().performClick()   // the sheet's red choice
        compose.waitForIdle()
        assertTrue(store.events.isEmpty())
    }

    /** Card a7ca4e69: „Neuer Termin“ (iOS 18), ✓ grey and without effect until there is a title; ✕ after typing asks in an action sheet. */
    @Test
    fun newEventHeaderAndDiscard() {
        val day = LocalDate.of(2026, 10, 8)
        val store = Store(null)
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.onNodeWithContentDescription("Neuer Termin").performClick()
        compose.onNodeWithText("Neuer Termin").assertExists()
        compose.onNodeWithText("Hinzufügen").assertIsNotEnabled()
        if (out != null) captureScreenRoboImage("$out/neu-leer.png")
        compose.onNodeWithContentDescription("Titel").performTextReplacement("Probe")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/neu-verwerfen-blatt.png")
        compose.onNodeWithText("Soll dieser neue Termin wirklich gelöscht werden?").assertExists()
        compose.onNodeWithText("Änderungen verwerfen").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Neuer Termin").assertDoesNotExist()
        assertTrue(store.events.isEmpty())
    }

    /** Card b869e922: an unreadable calendar file – the notice sits under the bar (nothing covered), ＋ is grey and off. */
    @Test
    fun unreadableNoticeUnderTheBar() {
        val folder = kotlin.io.path.createTempDirectory("lical").toFile()
        val plain = java.io.File(folder, "kalender.json").apply { writeText("""{"version":1,"events":[]}""") }
        Store(plain)   // sealed with this process' key
        val store = Store(plain, sealer = Sealer.withKey(ByteArray(32) { 7 }))
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Month, startDay = LocalDate.of(2026, 10, 8)) }
        compose.onNodeWithText("Deine Termine lassen sich gerade nicht öffnen", substring = true).assertExists()
        compose.onNodeWithContentDescription("Neuer Termin").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Monatsansicht wählen").assertExists()
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/unlesbar-hinweis.png")
    }

    /** Card cf07ab69 (4): a changed occurrence of a series asks in an action sheet – „Nur diesen Termin“ makes it an event of its own. */
    @Test
    fun seriesAsksOnlyThisOrFuture() {
        val day = LocalDate.of(2026, 10, 12)
        val store = Store(null).apply {
            events.add(Event(id = "s", calendar = "arbeit", title = "Jour fixe", allDay = false, start = "2026-10-05T09:00", end = "2026-10-05T10:00", rrule = "FREQ=WEEKLY"))
        }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.onNodeWithText("Jour fixe").performClick()
        compose.onNodeWithText("Jede Woche am Montag").assertExists()          // how often, under the time (card a46324f4)
        if (out != null) captureScreenRoboImage("$out/serie-details.png")
        compose.onNodeWithText("Bearbeiten").performClick()
        compose.onNodeWithContentDescription("Titel").performTextReplacement("Jour fixe extra")
        compose.onNodeWithText("Fertig").performClick()
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/serie-frage.png")
        compose.onNodeWithText("Dieser Termin wiederholt sich.").assertExists()
        compose.onNodeWithText("Nur diesen Termin sichern").performClick()
        compose.waitForIdle()
        val single = store.events.single { it.id != "s" }
        assertEquals("Jour fixe extra", single.title)
        assertEquals(null, single.rrule)
        assertEquals(listOf("2026-10-12"), store.events.single { it.id == "s" }.exdates)
    }
}
