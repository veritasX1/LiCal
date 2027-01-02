package io.github.veritasx1.lical

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Card ed855d9c: a library new in the package needs its licence. Then: tools/lizenzen/android.txt and tools/lizenzen.py. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LicenceListTest {
    @Test
    fun namesEverythingInThePackage() {
        val packed = System.getProperty("lical.bestandteile").orEmpty().split(",").filter { it.isNotEmpty() }
        val listed = JSONObject(File(System.getProperty("lical.lizenzen")!!).readText()).getJSONArray("bestandteile").let { a -> List(a.length()) { a.getString(it) } }
        assertEquals(packed.sorted().joinToString("\n"), listed.sorted().joinToString("\n"))
    }
}
