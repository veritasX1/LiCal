package io.github.veritasx1.lical

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import java.io.File

class MainActivity : ComponentActivity() {
    companion object {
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
        // Opened from a notification or by another app (LiCal as the phone's calendar app).
        incoming.value = IncomingIntents.read(this, store, intent) ?: Incoming()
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
            androidx.compose.runtime.key(wanted, serial) {
                LiCalApp(store, dark = dark, start = wanted.screen, startDay = wanted.day, request = wanted.request, show = wanted.show)
            }
        }
    }

    private lateinit var store: Store
    private val incoming = androidx.compose.runtime.mutableStateOf(Incoming())
    private val opened = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        IncomingIntents.read(this, store, intent)?.let {
            incoming.value = it
            opened.intValue++
        }
    }
}
