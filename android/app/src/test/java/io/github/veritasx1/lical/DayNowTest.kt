package io.github.veritasx1.lical

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime

/** Card 13cb929d (Olaf): today's day view opens with the red now line in sight – also in the evening, when the morning
 *  would have won before and the line sat under the bottom bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class DayNowTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun nowLineIsInSight() {
        val store = Store(null).apply {
            events.add(Event(id = "m", calendar = "privat", title = "Frühsport", allDay = false,
                start = "${LocalDate.now()}T06:00", end = "${LocalDate.now()}T07:00"))
        }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = LocalDate.now()) }
        compose.waitForIdle()
        val now = LocalTime.now()
        compose.onNodeWithText("%02d:%02d".format(now.hour, now.minute)).assertIsDisplayed()
    }
}
