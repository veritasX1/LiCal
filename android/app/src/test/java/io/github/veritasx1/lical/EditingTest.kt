package io.github.veritasx1.lical

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Card 502ccfb2: Editing.kt gives what editing.py gives – every case of shared/cases/editing.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE")
class EditingTest {
    private fun moment(text: String) = Rules.parse(text)
    private fun json(event: Event) = canonical(Store.eventJson(event))

    /** How often, in words (card a46324f4): the same sentences as on Ubuntu, and the end of a series stored in UTC on its local day. */
    @Test
    fun saysHowOften() {
        val cases = JSONArray(File(System.getProperty("lical.cases"), "repeats.json").readText())
        assertTrue(cases.length() >= 30)
        for (index in 0 until cases.length()) cases.getJSONObject(index).let { case ->
            fun text(key: String) = if (case.isNull(key)) null else case.getString(key)
            assertEquals(case.toString(), text("text"), Editing.repeatText(text("rrule"), text("day")?.let(LocalDate::parse),
                case.optString("tz").ifEmpty { null }?.let(java.time.ZoneId::of)))
        }
        val friday = LocalDate.parse("2027-01-15"); val berlin = java.time.ZoneId.of("Europe/Berlin")
        assertEquals("Jede Woche am Freitag, bis 1. Juli 2027", Editing.repeatText("FREQ=WEEKLY;UNTIL=20270630T220000Z", friday, berlin))
        assertEquals("Jede Woche am Freitag, bis 30. Juni 2027", Editing.repeatText("FREQ=WEEKLY;UNTIL=20270630T215959Z", friday, berlin))
        assertEquals("Jede Woche am Freitag, bis 30. Juni 2027", Editing.repeatText("FREQ=WEEKLY;UNTIL=20270630", friday, berlin))
    }

    /** Card cd51f42f: in French the first of a month is „le 1er“, and only the first. */
    @Test
    fun theFirstInFrench() {
        val i18n = io.github.veritasx1.lical.i18n.I18n; val before = i18n.pinned
        try {
            i18n.pinned = "fr"
            fun said(rule: String, day: String) = Editing.repeatText(rule, LocalDate.parse(day))
            assertEquals("Chaque mois le 1er", said("FREQ=MONTHLY", "2027-02-01")); assertEquals("Tous les 2 mois le 1er", said("FREQ=MONTHLY;INTERVAL=2", "2027-02-01"))
            assertEquals("Chaque mois le 11", said("FREQ=MONTHLY", "2027-02-11"))
            i18n.pinned = "de"; assertEquals("Jeden Monat am 1.", said("FREQ=MONTHLY", "2027-02-01"))
        } finally { i18n.pinned = before }
    }

    @Test
    fun sameAsUbuntu() {
        val cases = JSONArray(File(System.getProperty("lical.cases"), "editing.json").readText())
        assertTrue(cases.length() >= 20)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val label = case.toString().take(120)
            when (case.getString("kind")) {
                "new" -> {
                    val hour = if (case.isNull("hour")) null else case.getInt("hour")
                    val made = Editing.newEvent(LocalDate.parse(case.getString("day")), LocalDateTime.parse(case.getString("now")), "privat", "n", hour)
                    assertEquals(label, canonical(case.getJSONObject("result")), json(made))
                }
                "start" -> assertEquals(label, canonical(case.getJSONObject("result")),
                    json(Editing.setStart(Store.eventFrom(case.getJSONObject("event")), moment(case.getString("value")))))
                "end" -> assertEquals(label, canonical(case.getJSONObject("result")),
                    json(Editing.setEnd(Store.eventFrom(case.getJSONObject("event")), moment(case.getString("value")))))
                "allday" -> assertEquals(label, canonical(case.getJSONObject("result")),
                    json(Editing.setAllDay(Store.eventFrom(case.getJSONObject("event")), case.getBoolean("on"))))
                "label" -> assertEquals(label, case.getString("result"), Editing.repeatLabel(if (case.isNull("rrule")) null else case.getString("rrule")))
                "series" -> assertEquals(label, canonical(case.getJSONObject("result")), json(Editing.applyToSeries(
                    Store.eventFrom(case.getJSONObject("series")), case.getString("occurrence"), Store.eventFrom(case.getJSONObject("edited")))))
                "skip" -> assertEquals(label, canonical(case.getJSONObject("result")),
                    json(Editing.skipOccurrence(Store.eventFrom(case.getJSONObject("series")), case.getString("occurrence"))))
                "end_series" -> {
                    val rest = Editing.endSeries(Store.eventFrom(case.getJSONObject("series")), case.getString("occurrence"))
                    if (case.isNull("result")) assertEquals(label, null, rest) else assertEquals(label, canonical(case.getJSONObject("result")), json(rest!!))
                }
                "split", "detach", "repeat" -> {
                    val series = Store.eventFrom(case.getJSONObject("series"))
                    val edited = Store.eventFrom(case.getJSONObject("edited"))
                    val (head, tail) = if (case.getString("kind") == "split") Editing.splitSeries(series, case.getString("occurrence"), edited, "neu")
                        else if (case.getString("kind") == "repeat") Editing.changeRepeat(series, case.getString("occurrence"), edited, "neu")
                        else Editing.detachOccurrence(series, case.getString("occurrence"), edited, "neu")
                    assertEquals(label, canonical(case.getJSONObject("head")), json(head))
                    if (case.isNull("tail")) assertEquals(label, null, tail) else assertEquals(label, canonical(case.getJSONObject("tail")), json(tail!!))
                }
                "absence" -> assertEquals(label, canonical(case.getJSONObject("result")), json(Editing.setAbsence(
                    Store.eventFrom(case.getJSONObject("event")), if (case.isNull("absence")) null else case.getString("absence"))))
                "deputy" -> assertEquals(label, canonical(case.getJSONObject("result")),
                    json(Editing.setDeputy(Store.eventFrom(case.getJSONObject("event")), case.getString("name"))))
                "weeks" -> assertEquals(label, canonical(case.getJSONObject("result")),
                    json(Editing.absenceWeeks(Store.eventFrom(case.getJSONObject("event")), case.getInt("weeks"))))
                "absence_text" -> assertEquals(label, case.getString("result"), Editing.absenceText(Store.eventFrom(case.getJSONObject("event"))))
                else -> error("unbekannter Fall")
            }
        }
    }

    private fun canonical(value: Any?): String = when (value) {
        is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { "\"$it\":" + canonical(value.get(it)) }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    /** Card bd82e0d3: in English a new event was called "New event" for real. */
    @Test
    fun defaultTitleInEveryLanguage() {
        for (title in listOf("", " ", "New event", "Neuer Termin")) org.junit.Assert.assertTrue(title, Editing.isDefaultTitle(title))
        org.junit.Assert.assertFalse(Editing.isDefaultTitle("Chorprobe"))
        val made = Editing.newEvent(java.time.LocalDate.of(2026, 12, 31), java.time.LocalDateTime.of(2026, 12, 31, 9, 0), "privat", "n")
        org.junit.Assert.assertTrue(Editing.isDefaultTitle(made.title))
        org.junit.Assert.assertEquals("Krank", Editing.setAbsence(made, "krank").title)
    }

    /** Card 157269ec: every kind is named in the language of the app, at once when it changes – and known by its name in any of them. */
    @Test
    fun absencesInEveryLanguage() {
        val i18n = io.github.veritasx1.lical.i18n.I18n; val before = i18n.pinned
        try {
            val names = i18n.LANGUAGES.keys.associateWith { i18n.pinned = it; Editing.ABSENCES.map { a -> a.label } }
            assertEquals(listOf("Urlaub", "Krank"), names["de"]!!.take(2)); assertEquals(listOf("Vacation", "Sick"), names["en"]!!.take(2)); assertEquals(listOf("Congés", "Malade"), names["fr"]!!.take(2))
            for (place in Editing.ABSENCES.indices) assertEquals("${names["de"]!![place]} is translated", 3, names.values.map { it[place] }.toSet().size)
            val old = Event("u", "privat", "Urlaub", true, "2026-10-12", "2026-10-17", absence = "urlaub", deputy = "Jens")
            for ((language, own) in names) {
                i18n.pinned = language
                for (title in names.values.flatten()) assertEquals("$language: $title", own[1], Editing.setAbsence(old.copy(title = title), "krank").title)
                assertEquals("Vacation in Rome", Editing.setAbsence(old.copy(title = "Vacation in Rome"), "krank").title)
                assertTrue(Editing.absenceText(old).startsWith(own[0]))
            }
        } finally { i18n.pinned = before }
    }
}
