package io.github.veritasx1.lical

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime

/** Card ab8fe819: times as the phone shows them, the same on Ubuntu (test_clock.py). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE")
class ClockTest {
    @After fun back() = Clock.set(false)

    @Test
    fun sameAsUbuntu() {
        val cases = JSONObject(File(System.getProperty("lical.cases"), "clock.json").readText())
        fun plain(text: String) = text.replace('\u00A0', ' ')
        fun each(name: String, what: (org.json.JSONArray) -> Unit) = cases.getJSONArray(name).let { a -> for (i in 0 until a.length()) what(a.getJSONArray(i)) }
        for (twelve in listOf(false, true)) {
            Clock.set(twelve); val at = if (twelve) 1 else 0
            each("times") { c -> val time = LocalTime.parse(c.getString(0)); assertEquals(c.getString(1 + at), plain(Clock.text(time))); assertEquals(c.getString(if (twelve) 3 else 1), Clock.bare(time)) }
            each("hours") { c -> assertEquals(c.getString(1 + at), plain(Clock.hour(c.getInt(0)))) }
            each("ranges") { c -> assertEquals(c.getString(2 + at), plain(Clock.range(LocalTime.parse(c.getString(0)), LocalTime.parse(c.getString(1))))) }
        }
        val now = LocalDateTime.parse("2026-10-07T08:00")
        val alert = Alert("k", "2026-10-07T08:00", 0, "i", "Zahnarzt", "2026-10-07T13:00", "2026-10-07T14:00", false, "")
        assertEquals("Heute, 1:00–2:00 PM", plain(Alerts.text(alert, now)))
        assertEquals(listOf("1 Tag vorher (9:00 AM)", "1 Tag vorher (6:30 PM)"), listOf(900, 330).map { plain(Alerts.label(it, true)) })
    }

    @Test
    fun asThePhoneIsSet() {
        val context = RuntimeEnvironment.getApplication()
        for ((set, twelve) in listOf("12" to true, "24" to false)) {
            android.provider.Settings.System.putString(context.contentResolver, android.provider.Settings.System.TIME_12_24, set)
            Clock.look(context); assertEquals(twelve, Clock.twelve)
        }
    }
}
