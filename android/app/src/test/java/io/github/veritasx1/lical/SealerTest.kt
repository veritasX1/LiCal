package io.github.veritasx1.lical

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Card 401b90b4 (twin of test_vault.py): the calendar file is sealed on the phone. A plain file from before is sealed at
 *  the first start and wiped; the sealed file names nothing of the events; a wrong key or a changed byte is refused and
 *  then nothing is written over the file; what Ubuntu seals (shared/cases/vault.json) opens here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE")
class SealerTest {
    private val event = """{"id":"z","calendar":"privat","title":"Zahnarzt","allDay":false,"start":"2026-10-07T08:30","end":"2026-10-07T09:15","location":"Praxis Weber","notes":"geheim"}"""

    @Test
    fun plainFileIsSealedAndWiped() {
        val folder = kotlin.io.path.createTempDirectory("lical").toFile()
        val plain = File(folder, "kalender.json").apply { writeText("""{"version":1,"events":[$event]}""") }
        val store = Store(plain)
        assertEquals(listOf("Zahnarzt"), store.events.map { it.title })
        assertFalse("Klartextdatei wurde nicht entfernt", plain.exists())
        val raw = Sealer.sealedFile(plain).readBytes()
        assertTrue(Sealer.isSealed(raw))
        for (word in listOf("Zahnarzt", "Weber", "geheim", "privat", "2026-10-07")) assertFalse(word, String(raw, Charsets.ISO_8859_1).contains(word))

        store.put(Event(id = "y", calendar = "privat", title = "Elternabend", allDay = false, start = "2026-10-08T19:00", end = "2026-10-08T20:00"))
        assertEquals(setOf("Zahnarzt", "Elternabend"), Store(plain).events.map { it.title }.toSet())
        assertFalse(plain.exists())
        // a plain file left next to a readable sealed one (cut off between sealing and wiping) – wiped too.
        plain.writeText("""{"version":1,"events":[$event]}""")
        assertEquals(setOf("Zahnarzt", "Elternabend"), Store(plain).events.map { it.title }.toSet())
        assertFalse("Klartext neben der versiegelten Datei blieb liegen", plain.exists())
    }

    @Test
    fun wrongKeyIsRefusedAndNothingOverwritten() {
        val folder = kotlin.io.path.createTempDirectory("lical").toFile()
        val plain = File(folder, "kalender.json").apply { writeText("""{"version":1,"events":[$event]}""") }
        Store(plain)
        val sealed = Sealer.sealedFile(plain)
        val before = sealed.readBytes()
        val stranger = Store(plain, sealer = Sealer.withKey(ByteArray(32) { 7 }))
        assertTrue(stranger.events.isEmpty() && stranger.unreadable)
        stranger.put(Event(id = "x", calendar = "privat", title = "Fremd", allDay = false, start = "2026-10-08T10:00", end = "2026-10-08T11:00"))
        assertTrue("die Datei wurde überschrieben", before.contentEquals(sealed.readBytes()))
        val changed = before.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
        assertTrue(runCatching { Sealer.system().open(changed) }.isFailure)
    }

    @Test
    fun opensWhatUbuntuSealed() {
        val case = JSONObject(File(System.getProperty("lical.cases"), "vault.json").readText())
        val key = case.getString("key").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val sealed = case.getString("sealed").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals(case.getString("plain"), Sealer.withKey(key).open(sealed).decodeToString())
        // And the other way: sealed here, opened with the same key (Python's open_sealed reads the same layout).
        val again = Sealer.withKey(key).seal("Testtermin".toByteArray())
        assertTrue(Sealer.isSealed(again) && again.size == 6 + 12 + "Testtermin".length + 16)
        assertEquals("Testtermin", Sealer.withKey(key).open(again).decodeToString())
    }
}
