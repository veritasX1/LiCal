package io.github.veritasx1.lical

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime

/** Card 13cb929d: today's day view opens with the red now line in sight – also in the evening, when the morning
 *  would have won before and the line sat under the bottom bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
class DayNowTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun nowLineIsInSight() {
        val store = Store(null).apply {
            events.add(Event(id = "m", calendar = "privat", title = "Frühsport", allDay = false,
                start = "${LocalDate.now()}T06:00", end = "${LocalDate.now()}T07:00"))
        }
        try {
            currentTime = { LocalDate.now().atTime(21, 37, 5) }          // not a full hour: those stand beside the day, too
            compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = LocalDate.now()) }
            compose.waitForIdle(); compose.onNodeWithText("21:37").assertIsDisplayed()
        } finally { currentTime = { java.time.LocalDateTime.now() } }
    }

    /** Card a3a7ead9: „toute la journée“ was cut off at the left. */
    @Test
    fun allDayIsThereAsAWhole() {
        val before = io.github.veritasx1.lical.i18n.I18n.pinned
        io.github.veritasx1.lical.i18n.I18n.init(org.robolectric.RuntimeEnvironment.getApplication())
        val store = Store(null).apply { events.add(Event(id = "g", calendar = "privat", title = "Frühjahrsputz", allDay = true, start = "${LocalDate.now()}", end = "${LocalDate.now()}")) }
        var language by mutableStateOf("de")
        try {
            compose.setContent { key(language) { io.github.veritasx1.lical.i18n.I18n.pinned = language; LiCalApp(store, dark = false, start = Screen.Day, startDay = LocalDate.now()) } }
            for ((l, words) in mapOf("de" to "ganztägig", "en" to "all-day", "fr" to "toute la journée")) {
                language = l; compose.waitForIdle()
                val found = mutableListOf<TextLayoutResult>()
                // the page on the screen: the day before is ready beside it and may have a holiday
                val here = compose.onAllNodesWithText(words).fetchSemanticsNodes().single { it.positionInRoot.x in 0f..compose.onRoot().fetchSemanticsNode().size.width.toFloat() }
                here.config[SemanticsActions.GetTextLayoutResult].action!!(found)
                assertFalse("$l: ${found.single().size}", found.single().hasVisualOverflow)
            }
        } finally { io.github.veritasx1.lical.i18n.I18n.pinned = before }
    }

    /** Left open over midnight: the page for tomorrow was ready before, scrolled to the morning. */
    @Test
    fun nowLineIsInSightAfterMidnight() {
        val day = LocalDate.now()
        try {
            currentTime = { day.atTime(23, 59, 30) }
            compose.setContent { LiCalApp(Store(null), dark = false, start = Screen.Day, startDay = day) }
            compose.waitForIdle(); compose.onNodeWithText("23:59").assertIsDisplayed()
            currentTime = { day.plusDays(1).atTime(0, 20, 5) }
            compose.mainClock.advanceTimeBy(61_000); compose.waitForIdle()
            compose.onNodeWithText(day.plusDays(1).dayOfMonth.toString()).performClick(); compose.waitForIdle()
            compose.onNodeWithText("00:20").assertIsDisplayed()
        } finally { currentTime = { java.time.LocalDateTime.now() } }
    }
}
