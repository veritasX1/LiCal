package io.github.veritasx1.lical

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Card c43d6ed1: a tap on an event in the widget opens its details, on a day that day (like the iPhone);
 *  card 6d439b65: widgets read LiCal's settings without MainActivity having run. Only demo/test events. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetTapTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val wednesday = LocalDate.of(2026, 10, 7)
    private val now = wednesday.atTime(10, 0)
    private fun store() = Store(null).apply { replaceAll(Store.demoEvents(LocalDate.of(2026, 10, 6))) }

    @After
    fun loadAgain() = Settings.init(context)

    @Test
    fun everyShownEventHasItsTapArea() {
        val store = store()
        for ((kind, size) in listOf(WidgetArt.Kind.UpNext to (160f to 160f), WidgetArt.Kind.UpNext to (340f to 160f), WidgetArt.Kind.List to (340f to 360f))) {
            val taps = mutableListOf<WidgetArt.Tap>()
            val bitmap = WidgetArt.draw(context, kind, store, now, size.first, size.second, false, taps)
            val shown = taps.map { it.target }.filterIsInstance<WidgetArt.Target.Show>()
            assertTrue("$kind $size: $taps", shown.isNotEmpty())
            // In the order drawn: the first is what comes next (Zahnarzt 8:30 is over).
            assertEquals(WidgetArt.upcoming(store, now).first().key, shown.first().item.key)
            for (tap in taps) assertTrue("${tap.label} inside", tap.area.top >= -1 && tap.area.bottom <= bitmap.height + 1 && tap.area.height() > 0)
            // No two event areas overlap: a tap hits exactly one event.
            val areas = taps.filter { it.target is WidgetArt.Target.Show }.map { it.area }
            for (i in areas.indices) for (j in i + 1 until areas.size) assertTrue(!(areas[i].left < areas[j].right && areas[j].left < areas[i].right &&
                areas[i].top < areas[j].bottom - 0.5f && areas[j].top < areas[i].bottom - 0.5f))
        }
        // The month: one area per day of the month, each opening its day.
        val taps = mutableListOf<WidgetArt.Tap>()
        WidgetArt.draw(context, WidgetArt.Kind.Month, store, now, 160f, 160f, false, taps)
        assertEquals((1..31).map { wednesday.withDayOfMonth(it) }, taps.map { (it.target as WidgetArt.Target.Day).day })
    }

    @Test
    fun tapOpensTheEventsDetailsAlsoTwice() {
        val store = store()
        val item = WidgetArt.upcoming(store, now).first()
        val intent = CalendarWidgets.intent(context, WidgetArt.Target.Show(item, wednesday))
        val incoming = IncomingIntents.read(context, store, intent)!!
        assertEquals(Screen.Day to wednesday, incoming.screen to incoming.day)
        assertEquals(item, incoming.show)
        assertNull(incoming.request)  // the details, not the editor
        // The free area: today's day, no details.
        val day = IncomingIntents.read(context, store, CalendarWidgets.intent(context, WidgetArt.Target.Day(wednesday)))!!
        assertEquals(Triple(Screen.Day, wednesday, null), Triple(day.screen, day.day, day.show))
        // Each event gets its own PendingIntent (else the last one drawn would answer every tap).
        val other = WidgetArt.upcoming(store, now)[1]
        assertTrue(!intent.filterEquals(CalendarWidgets.intent(context, WidgetArt.Target.Show(other, wednesday))))
        // Deleted meanwhile: its day opens.
        store.replaceAll(store.events.filter { it.id != item.event.id })
        assertNull(IncomingIntents.read(context, store, intent)!!.show)
    }

    /** Card c43d6ed1, a widget placed with 0.1.1 kept its old views after the update,
     *  because the launcher re-applies RemoteViews with an unchanged layout id onto them (no widget_taps there).
     *  The drawn widget must therefore use a layout id that 0.1.1 widgets do not carry, and contain the tap layer. */
    @Test
    fun drawnWidgetIsInflatedAnewOverWidgetsOf011() {
        val views = CalendarWidgets.views(context, WidgetArt.Kind.UpNext, store(), java.time.LocalDateTime.of(2026, 10, 6, 8, 0), 170f, 170f, false)
        assertTrue(views.layoutId != R.layout.calendar_widget)
        val shown = views.apply(context, android.widget.FrameLayout(context))
        assertTrue(shown.findViewById<android.view.View>(R.id.widget_taps) != null)
    }

    /** Emulator 13.12.: after the update the launcher re-applied three redraws onto one widget – three stacked
     *  sets of areas. Re-applying must leave exactly one area per tap. */
    @Test
    fun redrawsDoNotStackAreas() {
        val at = java.time.LocalDateTime.of(2026, 10, 6, 8, 0)
        val first = CalendarWidgets.views(context, WidgetArt.Kind.List, store(), at, 340f, 360f, false)
        val shown = first.apply(context, android.widget.FrameLayout(context))
        val layer = shown.findViewById<android.view.ViewGroup>(R.id.widget_taps)
        val once = layer.childCount
        assertTrue(once > 0)
        repeat(3) { CalendarWidgets.views(context, WidgetArt.Kind.List, store(), at, 340f, 360f, false).reapply(context, shown) }
        assertEquals(once, layer.childCount)
    }

    @Test
    fun areasLieOverWhatTheyOpen() {
        val store = store()
        val views = CalendarWidgets.views(context, WidgetArt.Kind.List, store, now, 340f, 360f, false)
        val parent = android.widget.FrameLayout(context)
        val root = views.apply(context, parent)
        parent.addView(root, android.view.ViewGroup.LayoutParams(1020, 1080))  // xxhdpi: 340 × 360 dp
        parent.measure(android.view.View.MeasureSpec.makeMeasureSpec(1020, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, 1020, 1080)
        val areas = root.findViewById<android.view.ViewGroup>(R.id.widget_taps)
        val taps = mutableListOf<WidgetArt.Tap>()
        WidgetArt.draw(context, WidgetArt.Kind.List, store, now, 340f, 360f, false, taps)
        assertEquals(taps.size, areas.childCount)
        for ((index, tap) in taps.withIndex()) {
            val area = areas.getChildAt(index)
            // Where the picture shows it (to the pixel) and labelled for TalkBack-less checks via uiautomator.
            assertEquals(tap.label, tap.area.top.toInt().coerceAtLeast(0).toFloat(), area.top.toFloat(), 1.5f)
            assertEquals(tap.label, tap.area.height(), area.height.toFloat(), 1.5f)
            assertEquals(tap.label, area.contentDescription)
            assertTrue(tap.label, area.hasOnClickListeners())
        }
    }

    @Test
    fun widgetsReadTheSettingsWithoutMainActivity() {
        context.getSharedPreferences("ansicht", Context.MODE_PRIVATE).edit().putStringSet("handy-aus", setOf(DEVICE + 7)).commit()
        Settings.forget()
        assertTrue(Settings.hiddenDevice.isEmpty())   // the fault: nothing loaded in a widget's process
        (context as LiCalApp).onCreate()               // what Android runs first in every process – receivers too
        assertEquals(setOf(DEVICE + 7), Settings.hiddenDevice)
        context.getSharedPreferences("ansicht", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Card dedc0520: a clock asks for a day in the calendar. With the calendar provider there Android adds the type „time/epoch“. Asked is
     *  Android's own choice of apps, not only LiCal's reading. */
    @Test
    fun anotherAppShowsADay() {
        val day = android.net.Uri.parse("content://com.android.calendar/time/1791367200000")
        fun taken(intent: android.content.Intent) = context.packageManager.queryIntentActivities(intent.addCategory(android.content.Intent.CATEGORY_DEFAULT), 0)
            .map { it.activityInfo.packageName }.contains(context.packageName)
        val view = android.content.Intent.ACTION_VIEW
        assertTrue("with the type", taken(android.content.Intent(view).setDataAndType(day, "time/epoch")))
        assertTrue("without", taken(android.content.Intent(view, day)))
        assertTrue("not everything", !taken(android.content.Intent(view).setDataAndType(android.net.Uri.parse("content://com.example/time/1"), "time/epoch")))
    }
}
