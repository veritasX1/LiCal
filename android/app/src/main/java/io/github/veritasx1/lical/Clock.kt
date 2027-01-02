package io.github.veritasx1.lical

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalTime
import java.time.temporal.Temporal
import java.time.temporal.ChronoField

/** Times as the phone shows them (card ab8fe819): 14:51 or 2:51 PM. Only for the eyes – what is stored stays 24 hours.
 *  The same cases as on Ubuntu (clock.py): shared/cases/clock.json. */
object Clock {
    var twelve by mutableStateOf(false)
        private set

    /** Asked anew whenever LiCal comes to the front, draws a widget or shows a notification. */
    fun look(context: Context) { twelve = !android.text.format.DateFormat.is24HourFormat(context) }
    internal fun set(twelve: Boolean) { this.twelve = twelve }

    fun half(hour: Int) = if (hour < 12) "AM" else "PM"
    fun twelfth(hour: Int) = (hour + 11) % 12 + 1

    /** Without AM and PM: on the red label of now, where the hours beside it say it. */
    fun bare(at: Temporal): String {
        val hour = at.get(ChronoField.HOUR_OF_DAY); val minute = at.get(ChronoField.MINUTE_OF_HOUR)
        return if (twelve) "%d:%02d".format(twelfth(hour), minute) else "%02d:%02d".format(hour, minute)
    }
    fun text(at: Temporal) = bare(at) + if (twelve) "\u00A0" + half(at.get(ChronoField.HOUR_OF_DAY)) else ""

    /** "1:00–2:00 PM": the half of the day is said once if it is the same. */
    fun range(from: Temporal, to: Temporal, between: String = "–"): String {
        val same = twelve && half(from.get(ChronoField.HOUR_OF_DAY)) == half(to.get(ChronoField.HOUR_OF_DAY))
        return (if (same) bare(from) else text(from)) + between + text(to)
    }

    /** A full hour beside the lines of a day. */
    fun hour(hour: Int) = if (twelve) "${twelfth(hour)}\u00A0${half(hour)}" else text(LocalTime.of(hour, 0))
}
