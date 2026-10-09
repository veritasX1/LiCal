package io.github.veritasx1.lical

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Card 061ec3b3 (Michelle): Back in „Termin bearbeiten“ closed the whole app, and „Änderungen verwerfen“ led to the day
 *  view. Like the iPhone, the editor closes and the details are there again – asking first when something was changed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val day = LocalDate.of(2026, 10, 7)

    private fun open(): Store {
        val store = Store(null).apply {
            events.add(Event(id = "z1", calendar = "privat", title = "Zahnarzt", allDay = false, start = "2026-10-07T10:00", end = "2026-10-07T11:00"))
        }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        compose.onNodeWithText("Zahnarzt").performClick()
        compose.onNodeWithText("Bearbeiten").performClick()
        compose.onNodeWithText("Termin bearbeiten").assertExists()
        return store
    }

    private fun back() {
        compose.waitForIdle()   // the editor has drawn the change (its Back reads the newest state)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun backWithoutChangeReturnsToTheDetails() {
        open()
        back()
        assertFalse("App geschlossen", compose.activity.isFinishing)
        compose.onNodeWithText("Termin bearbeiten").assertDoesNotExist()
        compose.onNodeWithText("Bearbeiten").assertExists()
        compose.onAllNodesWithText("Zahnarzt").onLast().assertExists()
        // Once more: now the details close – still inside the app.
        back()
        assertFalse(compose.activity.isFinishing)
        compose.onNodeWithText("Bearbeiten").assertDoesNotExist()
    }

    @Test
    fun backWithChangeAsksFirstThenTheDetails() {
        val store = open()
        compose.onNodeWithContentDescription("Titel").performTextReplacement("Zahnarzt Dr. Weiß")
        back()
        assertFalse(compose.activity.isFinishing)
        compose.onNodeWithText("Möchtest du die Änderungen an diesem Termin wirklich verwerfen?").assertExists()
        compose.onNodeWithText("Änderungen verwerfen").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Bearbeiten").assertExists()   // the details, not the day view
        assertEquals("Zahnarzt", store.events.single().title)
    }

    @Test
    fun cancelDiscardAndDoneReturnToTheDetails() {
        val store = open()
        compose.onNodeWithContentDescription("Titel").performTextReplacement("Kontrolle")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.onNodeWithText("Änderungen verwerfen").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Bearbeiten").assertExists()
        compose.onNodeWithText("Bearbeiten").performClick()
        compose.onNodeWithContentDescription("Titel").performTextReplacement("Kontrolle")
        compose.onNodeWithText("Fertig").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Bearbeiten").assertExists()
        compose.onAllNodesWithText("Kontrolle").onLast().assertExists()   // the details show the change
        assertEquals("Kontrolle", store.events.single().title)
    }

    @Test
    fun deletedInTheEditorClosesTheDetails() {
        val store = open()
        compose.onNodeWithText("Termin löschen").performScrollTo().performClick()
        compose.onAllNodesWithText("Termin löschen").onLast().performClick()
        compose.waitForIdle()
        assertTrue(store.events.isEmpty())
        compose.onNodeWithText("Bearbeiten").assertDoesNotExist()
        compose.onNodeWithText("Termin bearbeiten").assertDoesNotExist()
    }
}
