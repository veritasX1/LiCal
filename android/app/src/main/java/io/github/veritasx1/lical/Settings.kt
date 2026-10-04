package io.github.veritasx1.lical

import android.content.Context
import android.content.SharedPreferences

/** Small view preferences of this phone (not calendar data): the month view's compact mode. */
object Settings {
    private var preferences: SharedPreferences? = null

    fun init(context: Context) {
        preferences = context.getSharedPreferences("ansicht", Context.MODE_PRIVATE)
    }

    /** Phone calendars the user hid in LiCal (only in LiCal – the phone's own setting stays). */
    var hiddenDevice: Set<String>
        get() = preferences?.getStringSet("handy-aus", emptySet())?.toSet() ?: memoryHidden
        set(value) {
            memoryHidden = value
            preferences?.edit()?.putStringSet("handy-aus", value)?.apply()
        }
    private var memoryHidden: Set<String> = emptySet()

    /** How the month shows events – Apple's default: compact (marks under the day numbers). */
    var monthMode: MonthMode
        get() = runCatching { MonthMode.valueOf(preferences?.getString("monat", null) ?: "Compact") }.getOrDefault(MonthMode.Compact)
        set(value) { preferences?.edit()?.putString("monat", value.name)?.apply() }
}

/** The month's three looks on the iPhone: marks, event pills, month with the day's list. */
enum class MonthMode(val label: String) { Compact("Kompakt"), Stacked("Gestapelt"), Details("Details") }
