package io.github.veritasx1.lical

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Card a9fc3cdf: LiCal says when it cannot save, keeps the change and tries again; a damaged file gives way to the version before it. Twin: test_sichern.py. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SavedTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val folder = kotlin.io.path.createTempDirectory("lical").toFile()
    private val plain = File(folder, "kalender.json")
    private val sealed = File(folder, "kalender.lical")
    private val before = File(folder, "kalender.vorige.lical")
    private var fails: String? = null
    private fun put(file: File, data: ByteArray) { fails?.let { file.writeBytes(data.copyOf(3)); throw IOException(it) }; Saved.through(file, data) }
    private fun store() = Store(plain, through = ::put)
    private fun one(title: String, id: String = title) = Event(id = id, calendar = "privat", title = title, allDay = false, start = "2026-10-07T08:30", end = "2026-10-07T09:15")
    private fun titles(store: Store = store()) = store.events.map { it.title }
    private fun all() = folder.listFiles()!!.associate { it.name to it.readBytes().toList() }

    @Test
    fun noRoom() {
        val store = store(); var told = 0; store.onSaved = { told++ }
        store.put(one("Zahnarzt")); assertNull(store.notSaved); assertEquals(1, told)
        fails = "write failed: ENOSPC (No space left on device)"
        store.put(one("Elternabend"))
        assertEquals(NotSaved.Full, store.notSaved); assertEquals(1, told); assertFalse(store.tryAgain())
        assertEquals(listOf("Zahnarzt", "Elternabend"), titles(store)); assertEquals(listOf("Zahnarzt"), titles())
        assertEquals("nothing half written stays", setOf("kalender.lical"), all().keys)
        fails = "write failed: EIO"; store.put(one("Kino")); assertEquals(NotSaved.Other, store.notSaved)
        fails = null; assertTrue(store.tryAgain()); assertNull(store.notSaved); assertEquals(2, told); assertEquals(3, titles().size)
        // the new name cannot be given: told as well
        sealed.delete(); File(sealed, "im Weg").mkdirs(); store.put(one("Konzert")); assertEquals(NotSaved.Other, store.notSaved)
        sealed.deleteRecursively(); assertTrue(store.tryAgain()); assertEquals(4, titles().size)
    }

    /** The plain file from before goes only once the sealed one is there. */
    @Test
    fun plainFileStaysUntilSealed() {
        val text = """{"version":1,"events":[{"id":"z","calendar":"privat","title":"Zahnarzt","start":"2026-10-07T08:30","end":"2026-10-07T09:15"}]}"""
        plain.writeText(text); fails = "ENOSPC"
        val store = store(); assertEquals(listOf("Zahnarzt"), titles(store)); assertEquals(NotSaved.Full, store.notSaved); assertEquals(text, plain.readText())
        fails = null; assertTrue(store.tryAgain()); assertFalse(plain.exists()); assertEquals(listOf("Zahnarzt"), titles())
    }

    @Test
    fun theOneBefore() {
        for (harm in listOf<(File) -> Unit>({ f -> f.writeBytes(f.readBytes().also { it[it.lastIndex] = (it.last() + 1).toByte() }) }, { it.writeBytes(ByteArray(0)) }, { it.delete() })) {
            folder.listFiles()!!.forEach { it.delete() }
            store().apply { put(one("Zahnarzt")); put(one("Elternabend")) }; assertNull(store().older)
            before.setLastModified(1_790_000_000_000); harm(sealed); val was = all()
            val back = store(); assertEquals(listOf("Zahnarzt"), titles(back)); assertFalse(back.unreadable)
            assertEquals(1_790_000_000L, back.older!!.atZone(java.time.ZoneId.systemDefault()).toEpochSecond()); assertEquals("reading changes nothing", was, all())
            back.save(); assertNull(back.older); assertNull(store().older); assertEquals(listOf("Zahnarzt"), titles())
            assertEquals(listOfNotNull(was["kalender.lical"]), all().filterKeys { "beschaedigt" in it }.values.toList())
        }
    }

    @Test
    fun anotherKeyTouchesNothing() {
        store().apply { put(one("Zahnarzt")); put(one("Elternabend")) }; val was = all()
        val other = Store(plain, sealer = Sealer.withKey(ByteArray(32) { 7 })); other.put(one("Fremd")); assertTrue(other.unreadable); assertEquals(was, all())
    }

    @Test
    fun saidOnTheScreen() {
        val store = store(); fails = "ENOSPC"; store.put(one("Zahnarzt"))
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Month, startDay = LocalDate.of(2026, 10, 8)) }
        val full = "Der Speicher ist voll. Deine letzten Änderungen sind noch nicht gesichert. Gib Speicherplatz frei und lass LiCal so lange offen."
        compose.onNodeWithText(full).assertExists(); compose.onNodeWithText("Noch einmal").assertDoesNotExist()
        System.getProperty("lical.shots")?.let { com.github.takahirom.roborazzi.captureScreenRoboImage("$it/nicht-gesichert.png") }
        compose.mainClock.advanceTimeBy(6_000); compose.onNodeWithText(full).assertExists()
        fails = "EIO"; compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("Deine letzten Änderungen lassen sich gerade nicht sichern. Lass LiCal offen und versuch es noch einmal.").assertExists()
        fails = null; compose.onNodeWithText("Noch einmal").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Noch einmal").assertDoesNotExist(); assertEquals(listOf("Zahnarzt"), titles())
        // by itself, without a tap
        fails = "ENOSPC"; compose.runOnIdle { store.put(one("Kino")) }; compose.onNodeWithText(full).assertExists()
        fails = null; compose.mainClock.advanceTimeBy(6_000); compose.waitForIdle(); compose.onNodeWithText(full).assertDoesNotExist(); assertEquals(2, titles().size)
    }

    /** 17b0dba8: nothing that is opened covers it – details, editor, search, the calendars. */
    @Test
    fun saidAboveEverything() {
        val store = store(); store.put(one("Zahnarzt")); val day = LocalDate.parse(store.events.single().start.take(10)); fails = "ENOSPC"; store.put(one("Zahnarzt"))
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = day) }
        fun seen(where: String) {
            compose.waitForIdle(); val bars = compose.onAllNodesWithText("Der Speicher ist voll.", substring = true)
            val nodes = bars.fetchSemanticsNodes(); assertTrue(where, nodes.isNotEmpty()); bars[nodes.lastIndex].assertIsDisplayed()
            val bar = nodes.last().boundsInRoot; assertTrue("$where: $bar", bar.height > 0)
            System.getProperty("lical.shots")?.let { com.github.takahirom.roborazzi.captureScreenRoboImage("$it/voll-$where.png") }
        }
        /** What stands on top is below the bar, not behind it. */
        fun below(where: String, text: String) { seen(where); val bar = compose.onNodeWithText("Der Speicher ist voll.", substring = true).fetchSemanticsNode().boundsInRoot
            assertTrue(where, compose.onAllNodesWithText(text).fetchSemanticsNodes().last().boundsInRoot.top >= bar.bottom) }
        seen("tag")
        compose.onAllNodesWithText("Zahnarzt", substring = true).onFirst().performClick(); below("details", "Bearbeiten")
        compose.onNodeWithText("Bearbeiten").performClick(); below("bearbeiten", "Abbrechen"); compose.onNodeWithText("Abbrechen").performClick(); compose.waitForIdle()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
        compose.onNodeWithContentDescription("Suchen").performClick(); seen("suche")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
        compose.onNodeWithText("Kalender").performClick(); seen("kalender")
    }

    @Test
    fun olderSaidOnce() {
        store().apply { put(one("Zahnarzt")); put(one("Elternabend")) }
        before.setLastModified(java.time.ZonedDateTime.now().with(java.time.LocalTime.of(0, 1)).toInstant().toEpochMilli()); sealed.writeBytes(ByteArray(40))
        val store = store(); compose.setContent { LiCalApp(store, dark = false, start = Screen.Month, startDay = LocalDate.of(2026, 10, 8)) }
        compose.onNodeWithText("LiCal hat den letzten guten Stand geöffnet, von heute um 00:01 Uhr. Was danach kam, fehlt.").assertExists()
        System.getProperty("lical.shots")?.let { com.github.takahirom.roborazzi.captureScreenRoboImage("$it/letzter-stand.png") }
        fails = "ENOSPC"; compose.onNodeWithText("OK").performClick(); compose.waitForIdle(); compose.onNodeWithText("OK").assertDoesNotExist()
        compose.onNodeWithText("Der Speicher ist voll.", substring = true).assertExists()
        fails = null; compose.mainClock.advanceTimeBy(6_000); compose.waitForIdle(); assertEquals(listOf("Zahnarzt"), titles()); assertNull(store().older)
    }

    /** The phone's calendar store with one event; what is deleted there. */
    class Phone : android.content.ContentProvider() {
        val deleted = mutableListOf<String>(); var refuses = false
        /** The calendar was deleted; events that are written and cannot be read; a delete that finds nothing. */
        var gone = false; val lost = mutableSetOf<String>(); var misses = false; var title = "Besprechung"
        override fun onCreate() = true
        override fun query(uri: android.net.Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): android.database.Cursor =
            android.database.MatrixCursor(projection!!).apply {
                if (uri.pathSegments.first() == (if (gone) "calendars" else null) || uri.lastPathSegment in lost) return@apply
                val row: Map<String, Any> = when (uri.pathSegments.first()) {
                    "calendars" -> mapOf("_id" to 5L, "calendar_displayName" to "Arbeit Handy", "calendar_color" to 1, "account_name" to "x", "calendar_access_level" to 700)
                    "events" -> mapOf("calendar_id" to 5L, "title" to title, "allDay" to 0, "dtstart" to 1_790_000_000_000L, "dtend" to 1_790_003_600_000L, "eventTimezone" to "UTC")
                    else -> return@apply
                }
                addRow(projection.map { row[it] }.toTypedArray())
            }
        override fun getType(uri: android.net.Uri): String? = null
        /** What happens to a new and to a changed event, the n-th time. */
        var adds: (Int) -> android.net.Uri? = { null }; var changes: (Int) -> Int = { 0 }; var added = 0; var changed = 0
        override fun insert(uri: android.net.Uri, values: android.content.ContentValues?) = adds(added++)
        override fun update(uri: android.net.Uri, values: android.content.ContentValues?, selection: String?, args: Array<String>?) = changes(changed++)
        override fun delete(uri: android.net.Uri, selection: String?, args: Array<String>?): Int { if (refuses) throw SecurityException("nein"); if (misses) return 0; deleted += uri.lastPathSegment!!; return 1 }
    }

    /** Card 29608144: an event of the phone's calendar that moves into LiCal leaves there only once LiCal has it on the disk. */
    @Test
    fun phoneEventLeavesOnlyWhenKept() {
        val app = org.robolectric.RuntimeEnvironment.getApplication(); org.robolectric.Shadows.shadowOf(app).grantPermissions("android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR")
        val phone = org.robolectric.Robolectric.buildContentProvider(Phone::class.java).create("com.android.calendar").get()
        fun open() = Store(plain, DeviceCalendars(app), through = ::put).apply { refreshDevice() }
        store().apply { put(one("Zahnarzt")) }; val good = sealed.readBytes()
        // the file cannot be opened: nothing goes into LiCal, no calendar of LiCal is offered
        sealed.writeBytes(ByteArray(40)); var store = open(); assertTrue(store.unreadable)
        assertEquals(listOf("dev:5"), store.writableCalendars().map { it.id }); val was = store.event("dev:9")!!; assertEquals("Besprechung", was.title)
        assertNull(store.put(was.copy(calendar = "privat"))); assertNull(store.refused); assertTrue(phone.deleted.isEmpty()); assertTrue(store.events.isEmpty()); assertEquals(40, sealed.readBytes().size)
        // no room: it stays on the phone until LiCal could save
        sealed.writeBytes(good); store = open(); fails = "ENOSPC"; store.put(was.copy(calendar = "privat"))
        assertEquals(NotSaved.Full, store.notSaved); assertTrue(phone.deleted.isEmpty()); assertEquals(listOf("Zahnarzt"), titles())
        // the phone refuses: saved all the same, and gone there with the next save
        fails = null; phone.refuses = true; assertTrue(store.tryAgain()); assertNull(store.notSaved); assertTrue(phone.deleted.isEmpty()); assertEquals(listOf("Zahnarzt", "Besprechung"), titles())
        phone.refuses = false; store.save(); store.save(); assertEquals(listOf("9"), phone.deleted)
    }

    /** Card 9cf62132: what the phone's calendar does not take stays in LiCal, and somebody is told. */
    @Test
    fun phoneTakesNothing() {
        val app = org.robolectric.RuntimeEnvironment.getApplication(); org.robolectric.Shadows.shadowOf(app).grantPermissions("android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR")
        val phone = org.robolectric.Robolectric.buildContentProvider(Phone::class.java).create("com.android.calendar").get()
        val store = Store(plain, DeviceCalendars(app)).apply { refreshDevice() }; val own = store.put(one("Zahnarzt"))!!
        val there = android.net.Uri.parse("content://com.android.calendar/events/77"); val was = store.event("dev:9")!!
        for (no in listOf<(Int) -> android.net.Uri?>({ null }, { throw SecurityException("nein") }, { throw IllegalArgumentException("nein") })) {
            phone.adds = no; assertNull(store.put(own.copy(calendar = "dev:5"))); assertEquals(Store.Refused.Saving, store.refused); store.refusalSeen()
            assertEquals(listOf("Zahnarzt"), titles(store)); assertEquals(listOf("Zahnarzt"), titles())
        }
        for (no in listOf<(Int) -> Int>({ 0 }, { throw SecurityException("nein") })) {
            phone.changes = no; assertNull(store.put(was.copy(title = "Neu"))); assertEquals(Store.Refused.Saving, store.refused); store.refusalSeen() }
        // a series cut in two: the new part is there, the old one cannot be shortened – the new part goes again
        phone.adds = { there }; phone.changes = { 0 }
        assertNull(store.put(was.copy(rrule = "FREQ=DAILY;COUNT=2"), was.copy(id = "neu"))); assertEquals(listOf("77"), phone.deleted); assertEquals(Store.Refused.Saving, store.refused); store.refusalSeen()
        phone.adds = { null }; phone.changes = { 1 }; val before = phone.changed
        assertNull(store.put(was, was.copy(id = "neu"))); assertEquals("the old part is not touched", before, phone.changed); store.refusalSeen()
        phone.refuses = true; assertFalse(store.delete("dev:9")); assertEquals(Store.Refused.Deleting, store.refused); store.refusalSeen(); phone.refuses = false
        // and when it does
        phone.adds = { there }; assertEquals("dev:77", store.put(own.copy(calendar = "dev:5"))!!.id); assertNull(store.refused); assertTrue(titles(store).isEmpty()); assertTrue(titles().isEmpty())
        phone.changes = { 1 }; assertEquals("dev:9", store.put(was)!!.id)
    }

    /** Card 9cf62132: into a calendar that was just deleted the provider writes without a word, and nobody sees
     *  the event again. Nor is one taken for deleted that is still there, and one changed on the phone in the meantime stays there. */
    @Test
    fun phoneTakesItAndNobodySeesIt() {
        val app = org.robolectric.RuntimeEnvironment.getApplication(); org.robolectric.Shadows.shadowOf(app).grantPermissions("android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR")
        val phone = org.robolectric.Robolectric.buildContentProvider(Phone::class.java).create("com.android.calendar").get()
        val store = Store(plain, DeviceCalendars(app), through = ::put).apply { refreshDevice() }; val own = store.put(one("Zahnarzt"))!!; val was = store.event("dev:9")!!
        phone.adds = { android.net.Uri.parse("content://com.android.calendar/events/77") }; phone.changes = { 1 }
        fun stays() { assertEquals(Store.Refused.Saving, store.refused); store.refusalSeen(); assertEquals(listOf("Zahnarzt"), titles(store)); assertEquals(listOf("Zahnarzt"), titles()) }
        phone.gone = true; assertNull(store.put(own.copy(calendar = "dev:5"))); stays(); assertEquals("nothing is written", 0, phone.added)
        assertTrue("it is not offered any more", store.writableCalendars().none { it.id == "dev:5" })
        phone.gone = false; phone.lost += "77"; assertNull(store.put(own.copy(calendar = "dev:5"))); stays(); assertEquals("what nobody sees goes again", listOf("77"), phone.deleted)
        phone.lost.clear(); phone.deleted.clear()
        phone.misses = true; assertFalse(store.delete("dev:9")); assertEquals(Store.Refused.Deleting, store.refused); store.refusalSeen(); phone.misses = false
        fails = "ENOSPC"; store.put(was.copy(calendar = "privat")); phone.title = "Besprechung, verlegt"; fails = null; assertTrue(store.tryAgain())
        assertTrue("changed there since", phone.deleted.isEmpty()); assertEquals(listOf("Zahnarzt", "Besprechung"), titles())
        phone.title = "Besprechung"; store.put(was.copy(calendar = "privat")); assertEquals(listOf("9"), phone.deleted)
    }

    /** The editor stays open with what was typed. */
    @Test
    fun editorStaysWhenThePhoneRefuses() {
        val app = org.robolectric.RuntimeEnvironment.getApplication(); org.robolectric.Shadows.shadowOf(app).grantPermissions("android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR")
        org.robolectric.Robolectric.buildContentProvider(Phone::class.java).create("com.android.calendar")
        val store = Store(plain, DeviceCalendars(app)).apply { refreshDevice() }
        compose.setContent { LiCalApp(store, dark = false, start = Screen.Day, startDay = LocalDate.of(2026, 10, 7), request = EditRequest(one("Sommerfest").copy(calendar = "dev:5"), null, true, focusTitle = false)) }
        compose.onNodeWithText("Hinzufügen").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Der Termin ist nicht gesichert.").assertExists(); compose.onNodeWithText("OK").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Der Termin ist nicht gesichert.").assertDoesNotExist(); compose.onNodeWithText("Sommerfest").assertExists(); compose.onNodeWithText("Hinzufügen").assertExists()
    }
}
