package io.github.veritasx1.lical

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Card f4c7f6cf: Android ends LiCal in the background. What was typed is there again, and a file is not opened a second time. Each time the
 *  activity is made from nothing but what it had saved, written out and read in like between two processes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeptTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val calendar get() = File(RuntimeEnvironment.getApplication().filesDir, "kalender.json")
    private fun stored(title: String) = Store(calendar).occurrences(LocalDate.now().minusDays(60), LocalDate.now().plusDays(60)).filter { it.event.title == title }
    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size
    private fun open(intent: Intent = Intent(Intent.ACTION_MAIN)) = Robolectric.buildActivity(MainActivity::class.java, intent).setup().also { compose.waitForIdle() }

    private fun ended(app: ActivityController<MainActivity>, meanwhile: () -> Unit = {}): ActivityController<MainActivity> {
        val out = Bundle(); val intent = app.get().intent
        app.pause().stop().saveInstanceState(out).destroy()
        val parcel = android.os.Parcel.obtain(); parcel.writeBundle(out)
        assertTrue("Android ends an app that keeps this much: ${parcel.dataSize()}", parcel.dataSize() < 500_000)
        val bytes = parcel.marshall(); parcel.recycle()
        val again = android.os.Parcel.obtain().run { unmarshall(bytes, 0, bytes.size); setDataPosition(0); readBundle(MainActivity::class.java.classLoader)!! }
        meanwhile()
        return Robolectric.buildActivity(MainActivity::class.java, intent).setup(again).also { compose.waitForIdle() }
    }

    private fun title() = compose.onNodeWithContentDescription("Titel")
    private fun notes() = compose.onAllNodes(hasSetTextAction()).onLast()          // the last field of the sheet
    private fun write(title: String, notes: String? = null) { title().performTextReplacement(title); notes?.let { notes().performScrollTo().performTextReplacement(it) }; compose.waitForIdle() }

    @Test fun newEvent() {
        val app = open()
        compose.onNodeWithContentDescription("Neuer Termin").performClick()
        write("Zahnarzt Mustermann", "Karte mitnehmen\nund \"Befund\"")
        ended(ended(app))          // twice
        title().assertTextContains("Zahnarzt Mustermann")
        notes().performScrollTo().assertTextContains("Karte mitnehmen\nund \"Befund\"")
        compose.onNodeWithText("Hinzufügen").performClick(); compose.waitForIdle()
        assertEquals(1, stored("Zahnarzt Mustermann").size)
        assertEquals("Karte mitnehmen\nund \"Befund\"", stored("Zahnarzt Mustermann").single().event.notes)
    }

    private val today = LocalDate.now()
    private fun series() = Store(calendar).put(Event("reihe", "privat", "Chorprobe", false, "${today}T19:00", "${today}T20:00", rrule = "FREQ=DAILY"))
    private fun editOccurrence(): ActivityController<MainActivity> {
        series()
        val app = open(Intent().putExtra(MainActivity.DAY, today.toString()).putExtra(MainActivity.EVENT, "reihe").putExtra(MainActivity.START, "${today}T19:00"))
        compose.onNodeWithText("Bearbeiten").performClick(); compose.waitForIdle()
        write("Generalprobe")
        return app
    }

    @Test fun oneOfASeries() {
        ended(editOccurrence())
        title().assertTextContains("Generalprobe")
        compose.onNodeWithText("Fertig").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Nur diesen Termin sichern").performClick(); compose.waitForIdle()
        assertEquals(1, stored("Generalprobe").size); assertTrue(stored("Chorprobe").size > 50)
    }

    @Test fun deletedMeanwhile() {
        ended(editOccurrence()) { Store(calendar).let { it.delete("reihe") } }
        title().assertTextContains("Generalprobe")
        compose.onNodeWithText("Hinzufügen").performClick(); compose.waitForIdle()
        assertEquals("a single event, no series", 1, stored("Generalprobe").size); assertEquals(0, stored("Chorprobe").size)
    }

    private fun file() = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(File.createTempFile("einladung", ".ics").apply {
        writeText("BEGIN:VEVENT\r\nSUMMARY:Sommerfest\r\nDTSTART:${today.toString().replace("-", "")}T180000\r\nEND:VEVENT") }), "text/calendar")

    @Test fun aFileIsOpenedOnce() {
        val app = open(file())
        write("Sommerfest am See")
        val second = ended(app)
        title().assertTextContains("Sommerfest am See")
        compose.onNodeWithText("Hinzufügen").performClick(); compose.waitForIdle()
        ended(second)
        compose.onAllNodesWithText("Hinzufügen").assertCountEquals(0)
        assertEquals(1, stored("Sommerfest am See").size); assertEquals(0, stored("Sommerfest").size)
    }

    @Test fun notFromTheRecentApps() {
        open(file().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        compose.onAllNodesWithText("Hinzufügen").assertCountEquals(0)
    }

    /** Afterwards another app's request still opens, twice the same one too – but what was typed goes only after a yes (card ac6d8882). */
    @Test fun aNewRequestAfterwards() {
        val app = open()
        compose.onNodeWithContentDescription("Neuer Termin").performClick(); write("Entwurf")
        val again = ended(app); val asked = file()
        again.newIntent(asked); compose.waitForIdle()
        assertEquals(0, count("Sommerfest")); assertEquals(1, count("Soll dieser neue Termin wirklich gelöscht werden?"))
        compose.onNodeWithText("Änderungen verwerfen").performClick(); compose.waitForIdle()
        assertEquals(1, count("Sommerfest")); assertEquals(0, count("Entwurf"))
        again.newIntent(asked); compose.waitForIdle()          // nothing typed into it: no question
        assertEquals(1, count("Sommerfest")); assertEquals(0, count("Änderungen verwerfen"))
    }

    @Test fun aRequestLeavesWhatIsTyped() {
        val app = open()
        compose.onNodeWithContentDescription("Neuer Termin").performClick(); write("Entwurf", "Karte mitnehmen")
        repeat(2) { app.newIntent(file()); compose.waitForIdle() }          // one question, whatever asks
        assertEquals(1, count("Änderungen verwerfen"))
        compose.onNode(hasText("Abbrechen") and hasAnyAncestor(isDialog())).performClick(); compose.waitForIdle()
        assertEquals(0, count("Änderungen verwerfen")); assertEquals(0, count("Sommerfest"))
        title().assertTextContains("Entwurf"); notes().performScrollTo().assertTextContains("Karte mitnehmen")
        compose.onNodeWithText("Hinzufügen").performClick(); compose.waitForIdle()
        assertEquals(1, stored("Entwurf").size)
        app.newIntent(file()); compose.waitForIdle()          // saved: opens at once
        assertEquals(1, count("Sommerfest"))
    }

    @Test fun aRequestWhileAnEventIsChanged() {
        val app = editOccurrence()
        app.newIntent(file()); compose.waitForIdle()
        assertEquals(1, count("Möchtest du die Änderungen an diesem Termin wirklich verwerfen?")); assertEquals(0, count("Sommerfest"))
        compose.onNodeWithText("Änderungen verwerfen").performClick(); compose.waitForIdle()
        assertEquals(1, count("Sommerfest")); assertEquals(0, stored("Generalprobe").size); assertTrue(stored("Chorprobe").size > 50)
    }

    @Test fun aVeryLongNoteDoesNotEndLiCal() {
        val app = open()
        compose.onNodeWithContentDescription("Neuer Termin").performClick()
        write("Protokoll", "Wort ".repeat(60_000))
        ended(app)          // not kept, but it starts
        title().assertExists()
    }
}
