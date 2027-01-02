package io.github.veritasx1.lical

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Card 1185f397: a file LiCal cannot read is named, and an event that is just being written stays open below the notice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnreadableFileTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun file(text: String): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(
        Uri.fromFile(File.createTempFile("einladung", ".ics").apply { writeText(text) }), "text/calendar")
    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test
    fun noticeAboveTheEventBeingWritten() {
        val app = Robolectric.buildActivity(MainActivity::class.java, file("BEGIN:VEVENT\r\nSUMMARY:Sommerfest\r\nDTSTART:20270701T180000\r\nEND:VEVENT")).setup()
        compose.waitForIdle()
        assertTrue(count("Sommerfest") > 0); assertEquals(0, count("Kein Termin gefunden"))
        compose.onNodeWithText("Sommerfest").performTextReplacement("Sommerfest am See")
        compose.waitForIdle()
        val before = app.get()
        app.newIntent(file("kein Kalender"))
        compose.waitForIdle()
        assertEquals(1, count("Kein Termin gefunden")); assertEquals(1, count("steht kein Termin, den LiCal lesen kann."))
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        assertEquals(0, count("Kein Termin gefunden"))
        assertTrue("what was typed is gone", count("Sommerfest am See") > 0)
        assertSame(before, app.get())
    }

    @Test
    fun noticeWhenLiCalStartsWithTheFile() {
        Robolectric.buildActivity(MainActivity::class.java, file("kein Kalender")).setup()
        compose.waitForIdle()
        assertEquals(1, count("Kein Termin gefunden"))
    }
}
