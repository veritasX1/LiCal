package io.github.veritasx1.lical

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import java.io.File

class MainActivity : ComponentActivity() {
    companion object {
        private const val OPENED = "opened"
        const val DAY = "day"
        /** From a widget (card c43d6ed1): the event's id and the occurrence's start – its details open. */
        const val EVENT = "event"
        const val START = "start"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = Store(File(filesDir, "kalender.json"), DeviceCalendars(this))
        // DAVx⁵ (or another app) changed the phone's calendars: draw again. Android allows watching
        // only with the calendar permission – so only once it is granted (at start or later).
        var watching = false
        store.onDeviceAllowed = {
            if (!watching) {
                watching = true
                contentResolver.registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true,
                    object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
                        override fun onChange(selfChange: Boolean) {
                            store.refreshDevice()
                            Thread { CalendarWidgets.refresh(applicationContext) }.start()
                        }
                    })
            }
        }
        store.refreshDevice()
        // Alerts (card 91adf47e): set the alarm now and after every change of LiCal's events.
        store.onSaved = { Thread { Reminders.ring(applicationContext); CalendarWidgets.refresh(applicationContext) }.start() }
        Thread { Reminders.ring(applicationContext) }.start()
        this.store = store
        // Opened from a notification or by another app (LiCal as the phone's calendar app). Only once (f4c7f6cf): not again after Android ended
        // LiCal, nor from the list of recent apps – the event of a file would be added twice.
        opened.intValue = savedInstanceState?.getInt(OPENED) ?: 0
        val asked = intent.takeIf { savedInstanceState == null && it.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 }
        incoming.value = IncomingIntents.read(this, store, asked)?.also { unreadable.value = it.unreadable } ?: Incoming()
        setContent {
            val wanted = incoming.value
            val serial = opened.intValue
            val dark = androidx.compose.foundation.isSystemInDarkTheme()
            // The activity is not created anew when the appearance changes (configChanges, card 2fbae02e) – so the status
            // bar's clock and symbols follow it here, not only once in enableEdgeToEdge() (like LiMail, card 5015c530).
            androidx.compose.runtime.SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            // Keyed by every opening, not only by what it asks: a second tap on the same widget event, after LiCal was
            // moved elsewhere, must show it again (card c43d6ed1) – an equal Incoming would leave the screen as it was.
            // By the number alone: it is the same after Android ended LiCal, so what was open comes back.
            androidx.compose.runtime.key(serial) {
                androidx.compose.runtime.CompositionLocalProvider(LocalUnsaved provides unsaved) {
                    LiCalApp(store, dark = dark, start = wanted.screen, startDay = wanted.day, request = wanted.request, show = wanted.show)
                }
            }
            // Something typed is not saved yet (card ac6d8882): first the question ✕ asks too. „Abbrechen“ leaves the editor as it is.
            waiting.value?.let { next ->
                androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides androidx.compose.runtime.remember(dark) { Palette(dark) }) {
                    DiscardSheet(unsaved.value != Unsaved.Changed, onCancel = { waiting.value = null }) { take(next) }
                }
            }
            // Above the app, which stays as it is: an event being written keeps what was typed (card 1185f397).
            unreadable.value?.let { UnreadableFile(it, dark) { unreadable.value = null } }
        }
    }

    /** The clock may have been switched between 12 and 24 hours meanwhile (ab8fe819). */
    override fun onStart() { super.onStart(); Clock.look(this) }

    private lateinit var store: Store
    private val incoming = androidx.compose.runtime.mutableStateOf(Incoming())
    private val unreadable = androidx.compose.runtime.mutableStateOf<String?>(null)
    private val opened = androidx.compose.runtime.mutableIntStateOf(0)
    private val unsaved = androidx.compose.runtime.mutableStateOf(Unsaved.Nothing)
    /** Asked for from outside while something unsaved is open – the latest counts. */
    private val waiting = androidx.compose.runtime.mutableStateOf<Incoming?>(null)

    private fun take(next: Incoming) {
        waiting.value = null
        incoming.value = next
        opened.intValue++
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(OPENED, opened.intValue)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        IncomingIntents.read(this, store, intent)?.let {
            unreadable.value = it.unreadable
            if (it.unreadable != null) return
            if (unsaved.value != Unsaved.Nothing) waiting.value = it else take(it)
        }
    }
}
