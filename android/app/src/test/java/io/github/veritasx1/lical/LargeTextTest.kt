package io.github.veritasx1.lical

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.veritasx1.lical.i18n.I18n
import io.github.veritasx1.lical.i18n.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Card 3ebfb9c9: with the phone's largest font no number and no word is cut off or taken apart, and nothing covers anything else. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "de-rDE-w393dp-h852dp-xxhdpi")
class LargeTextTest {
    @get:Rule val compose = createComposeRule()
    private val out = System.getProperty("lical.shots")
    private val found = mutableListOf<String>()
    private val day = LocalDate.of(2026, 9, 16)
    private val titles get() = store.events.map { it.title }
    private val store = Store(null).apply { replaceAll(Store.demoEvents()) }
    private var name = ""
    private val before = I18n.pinned
    @Before fun words() = I18n.init(RuntimeEnvironment.getApplication())
    @After fun back() { I18n.pinned = before }

    private fun texts() = compose.onAllNodes(SemanticsMatcher("text") { SemanticsActions.GetTextLayoutResult in it.config }, useUnmergedTree = true).fetchSemanticsNodes()
    private fun SemanticsNode.words() = config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString("") { it.text }
    private fun layout(node: SemanticsNode) = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.firstOrNull()

    /** Looks at every text on the screen. */
    private fun look(screen: String) {
        compose.waitForIdle()
        if (out != null) captureScreenRoboImage("$out/gross-$name-$screen.png")
        for (node in texts()) {
            val text = node.words(); val laid = layout(node) ?: continue
            if (text.isBlank() || titles.any { text.startsWith(it) }) continue       // an event's own words may end early in a small place
            for (line in 0 until laid.lineCount - 1) {
                val end = laid.getLineEnd(line)
                if (end in 1 until text.length && !text[end - 1].isWhitespace() && text[end - 1] !in "-–/’\u00AD\u200B") found += "$name $screen: „$text“ zerteilt nach „${text.take(end)}“"
            }
            val ends = laid.layoutInput.overflow == androidx.compose.ui.text.style.TextOverflow.Ellipsis
            // Measured line by line: hasVisualOverflow speaks of the room the text was offered, not of its words.
            val wide = (0 until laid.lineCount).maxOf { laid.getLineRight(it) - laid.getLineLeft(it) }
            if (!ends && (wide > laid.size.width + 1.5f || laid.getLineBottom(laid.lineCount - 1) > laid.size.height + 1.5f)) found += "$name $screen: „$text“ abgeschnitten"
            if (ends && laid.lineCount > 0 && laid.isLineEllipsized(laid.lineCount - 1)) found += "$name $screen: „$text“ gekürzt"
        }
    }

    private fun apart(screen: String, vararg words: String) {
        val places = words.map { word -> word to texts().last { it.words() == word }.boundsInRoot }
        for ((i, a) in places.withIndex()) for (b in places.drop(i + 1))
            if (Rect(a.second.left, a.second.top, a.second.right, a.second.bottom).overlaps(b.second)) found += "$name $screen: „${a.first}“ und „${b.first}“ überdecken sich"
    }

    private fun screens(language: String, scale: Float) {
        name = "$language-${(scale * 100).toInt()}"
        I18n.pinned = language.take(2).takeIf { it in I18n.LANGUAGES } ?: "de"
        RuntimeEnvironment.setFontScale(scale)
        compose.setContent { LiCalApp(store, dark = scale == 1.5f, start = Screen.Month, startDay = day) }
        look("monat")
        apart("monat", tr("Heute"), tr("Kalender"))
        for (label in listOf(tr("Gestapelt"), tr("Details"), tr("Kompakt"))) {
            compose.onNodeWithContentDescription(tr("Monatsansicht wählen")).performClick()
            look("auswahl")
            compose.onNodeWithText(label).performClick()
            look("monat-$label")
        }
        compose.onNodeWithText(tr("Kalender")).performClick(); look("kalender")
        compose.onNodeWithText(tr("Kalender hinzufügen")).performClick(); look("kalender-neu")
        apart("kalender-neu", tr("Abbrechen"), tr("Neuer Kalender"), tr("Fertig"))
        compose.onNodeWithText(tr("Abbrechen")).performClick(); compose.onNodeWithText(tr("Fertig")).performClick()
        compose.onAllNodesWithText("16", useUnmergedTree = true).onFirst().performClick(); look("tag")
        compose.onNodeWithContentDescription(tr("Neuer Termin")).performClick(); look("neu")
        apart("neu", tr("Abbrechen"), tr("Neuer Termin"), tr("Hinzufügen"), tr("Aus QR-Code übernehmen"))
        for (word in listOf(tr("Beginn"), tr("Ende"))) apart("neu", word, Clock.text(java.time.LocalTime.of(if (word == tr("Beginn")) 9 else 10, 0)))
        compose.onAllNodesWithContentDescription(tr("{label} Datum", "label" to tr("Beginn")), substring = true).onLast().performClick(); look("neu-datum")
        compose.onAllNodesWithContentDescription(tr("{label} Uhrzeit", "label" to tr("Beginn")), substring = true).onLast().performClick(); look("neu-uhrzeit")
        assertEquals(found.distinct().joinToString("\n"), 0, found.size)
    }

    @Test fun german200() = screens("de", 2f)
    @Test fun german150() = screens("de", 1.5f)
    @Test fun german130() = screens("de", 1.3f)
    @Test fun german100() = screens("de", 1f)
    @Test @Config(qualifiers = "fr-rFR-w393dp-h852dp-xxhdpi") fun french200() = screens("fr", 2f)
    @Test @Config(qualifiers = "fr-rFR-w393dp-h852dp-xxhdpi") fun french130() = screens("fr", 1.3f)
    @Test @Config(qualifiers = "en-rUS-w393dp-h852dp-xxhdpi") fun english200() = screens("en", 2f)
    /** Android 14 lets large text grow less than small text. */
    @Test @Config(sdk = [34]) fun german200On14() = screens("de14", 2f)
    /** A narrow phone. */
    @Test @Config(qualifiers = "de-rDE-w360dp-h720dp-xhdpi") fun narrow200() = screens("schmal", 2f)

    /** French: the reminder is „Aucun“, a single calendar „Calendrier“, the list „Calendriers“. */
    @Test @Config(qualifiers = "fr-rFR-w393dp-h852dp-xxhdpi")
    fun frenchWords() {
        I18n.pinned = "fr"
        assertEquals("Aucun", Alerts.label(null, false)); assertEquals("Calendrier", tr("Kalender ").trim()); assertEquals("Calendriers", tr("Kalender"))
        assertTrue(tr("Erinnerung") == "Rappel")
    }
}
