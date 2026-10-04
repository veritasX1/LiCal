package io.github.veritasx1.lical

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Settings.init(this)
        val store = Store(File(filesDir, "kalender.json"), DeviceCalendars(this))
        store.refreshDevice()
        // DAVx⁵ (or another app) changed the phone's calendars: draw again.
        contentResolver.registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true,
            object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
                override fun onChange(selfChange: Boolean) = store.refreshDevice()
            })
        setContent { LiCalApp(store) }
    }
}
