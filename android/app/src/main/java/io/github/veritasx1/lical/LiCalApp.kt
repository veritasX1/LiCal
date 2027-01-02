package io.github.veritasx1.lical

import android.app.Application
import io.github.veritasx1.lical.i18n.I18n

/** Sets the language and loads the settings before any screen, widget or alarm needs them – widgets and alarms
 *  run without MainActivity, and without Settings.init they showed the phone calendars hidden in LiCal (card 6d439b65). */
class LiCalApp : Application() {
    override fun onCreate() {
        super.onCreate()
        I18n.init(this)
        Settings.init(this)
        Clock.look(this)
    }
}
