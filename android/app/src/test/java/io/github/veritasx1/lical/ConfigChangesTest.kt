package io.github.veritasx1.lical

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Card 2fbae02e: switching hell/dunkel threw LiCal out of the event details into the month view – the activity
 *  was created anew. With configChanges it stays the same activity and Compose only draws the new appearance. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-rDE")
class ConfigChangesTest {
    @Test
    fun appearanceChangeKeepsTheActivity() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val before = controller.get()
        val info = before.packageManager.getActivityInfo(before.componentName, 0)
        for (flag in listOf(ActivityInfo.CONFIG_UI_MODE, ActivityInfo.CONFIG_ORIENTATION, ActivityInfo.CONFIG_SCREEN_SIZE, ActivityInfo.CONFIG_FONT_SCALE))
            assertTrue("configChanges ohne $flag", info.configChanges and flag != 0)
        val night = Configuration(before.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        controller.configurationChange(night)
        assertSame(before, controller.get())
    }
}
