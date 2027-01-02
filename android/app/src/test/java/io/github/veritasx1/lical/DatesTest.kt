package io.github.veritasx1.lical

import io.github.veritasx1.lical.i18n.I18n
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.util.Locale

/** Card e8fff09f: 3/4 is the third of April except where the month comes first, the same cases as on Ubuntu (test_dates.py). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE")
class DatesTest {
    private val locale = Locale.getDefault()
    private val pinned = I18n.pinned

    @After fun back() { Locale.setDefault(locale); I18n.pinned = pinned }

    @Test
    fun theOrderFollowsTheRegion() {
        val cases = JSONObject(File(System.getProperty("lical.cases"), "dates.json").readText())
        val day = LocalDate.parse(cases.getString("day")); val written = cases.getJSONArray("written")
        assertTrue(written.length() >= 10)
        for (i in 0 until written.length()) {
            val case: JSONArray = written.getJSONArray(i); val language = case.getString(0); val region = case.getString(1)
            // A device without any region: what [Dates.style] makes of it.
            if (region.isEmpty()) { assertEquals(language, Dates.style(language, region)); continue }
            Locale.setDefault(Locale("en", region)); I18n.pinned = language
            assertEquals(case.toString(), listOf(case.getString(2), case.getString(3), case.getString(4)),
                listOf(Dates.numeric(day), Dates.numeric(day, year = false), Dates.text(day, weekday = false)))
        }
    }
}
