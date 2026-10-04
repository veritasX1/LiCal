package io.github.veritasx1.lical

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.time.LocalDate
import java.time.YearMonth

enum class Screen { Month, Day, Year }

/** LiCal on the phone, like iOS 26 Calendar: year → month → day, glass buttons floating over the
 *  content (top: back to the larger view; bottom: "Heute" and the calendars). */
@Composable
fun LiCalApp(store: Store, dark: Boolean = isSystemInDarkTheme(), start: Screen = Screen.Month, startDay: LocalDate = LocalDate.now()) {
    val colors = remember(dark) { Palette(dark) }
    CompositionLocalProvider(LocalPalette provides colors) {
        var screen by remember { mutableStateOf(start) }
        var day by remember { mutableStateOf(startDay) }
        var month by remember { mutableStateOf(YearMonth.from(startDay)) }
        var visibleMonth by remember { mutableStateOf(YearMonth.from(startDay)) }
        var calendarsOpen by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf<EditRequest?>(null) }
        fun create(on: LocalDate, hour: Int? = null) {
            val calendar = store.calendars.firstOrNull { it.visible }?.id ?: store.calendars.first().id
            editing = EditRequest(Editing.newEvent(on, java.time.LocalDateTime.now(), calendar, java.util.UUID.randomUUID().toString().replace("-", ""), hour), null, true)
        }
        fun edit(item: Occurrence) {
            editing = EditRequest(item.event.copy(start = item.start, end = item.end), item.start, false)
        }
        val monthList = rememberLazyListState()
        Box(Modifier.fillMaxSize().background(colors.background)) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
                Spacer(Modifier.height(64.dp))  // room for the floating top buttons
                when (screen) {
                    Screen.Month -> {
                        BasicText(MONTHS[visibleMonth.monthValue - 1], style = style(34f, 700, colors.label),
                            modifier = Modifier.padding(start = 16.dp, bottom = 2.dp))
                        WeekdayLetters(Modifier.padding(horizontal = 0.dp))
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
                        MonthScreen(store, month, monthList, onVisibleMonth = { visibleMonth = it }) { picked -> day = picked; screen = Screen.Day }
                    }
                    Screen.Day -> DayScreen(store, day, onEvent = { edit(it) }, onSlot = { on, hour -> create(on, hour) }) { picked -> day = picked }
                    Screen.Year -> YearScreen(visibleMonth.year) { picked -> month = picked; visibleMonth = picked; screen = Screen.Month }
                }
            }
            // A soft fade under the top buttons, as the content scrolls beneath them.
            Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(8.dp)
                .background(Brush.verticalGradient(listOf(colors.background, colors.background.copy(alpha = 0f)))))
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                when (screen) {
                    Screen.Month -> GlassText(visibleMonth.year.toString(), onClick = { screen = Screen.Year }, leading = Glyph.Back)
                    Screen.Day -> GlassText(MONTHS[day.monthValue - 1], onClick = { month = YearMonth.from(day); screen = Screen.Month }, leading = Glyph.Back)
                    Screen.Year -> Spacer(Modifier.size(1.dp))
                }
                Spacer(Modifier.weight(1f))
                GlassCapsule { GlassIcon(Glyph.Plus, "Neuer Termin") {
                    create(if (screen == Screen.Month && YearMonth.from(day) != visibleMonth) visibleMonth.atDay(1) else day)
                } }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                GlassText("Heute", onClick = {
                    val today = LocalDate.now()
                    day = today
                    month = YearMonth.from(today)
                    visibleMonth = month
                    if (screen == Screen.Year) screen = Screen.Month
                })
                GlassCapsule { GlassIcon(Glyph.Calendars, "Kalender") { calendarsOpen = true } }
            }
            if (calendarsOpen) CalendarsSheet(store) { calendarsOpen = false }
            editing?.let { request ->
                EditorSheet(store, request) {
                    if (request.isNew) day = Rules.parse(store.event(request.event.id)?.start ?: request.event.start).date
                    editing = null
                    if (request.isNew && store.event(request.event.id) != null) screen = Screen.Day
                }
            }
        }
    }
}

/** The calendars with their colors – a tap shows or hides one (like "Kalender" on the iPhone). */
@Composable
private fun CalendarsSheet(store: Store, onClose: () -> Unit) {
    val colors = palette()
    val revision = store.revision
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(if (colors.dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)).padding(vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Kalender", style = style(20f, 700, colors.label), modifier = Modifier.weight(1f))
                BasicText("Fertig", style = style(17f, 600, colors.red), modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(10.dp))
            }
            Column(Modifier.padding(16.dp).clip(RoundedCornerShape(14.dp)).background(if (colors.dark) Color(0xFF2C2C2E) else Color.White)) {
                key(revision) {
                    store.calendars.forEachIndexed { index, calendar ->
                        Row(Modifier.fillMaxWidth().clickable { store.setVisible(calendar.id, !calendar.visible) }.padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val color = colors.system(calendar.color)
                            Box(Modifier.size(24.dp).clip(CircleShape).background(if (calendar.visible) color else Color.Transparent)
                                .then(if (calendar.visible) Modifier else Modifier.background(color.copy(alpha = 0.18f))), contentAlignment = Alignment.Center) {
                                if (calendar.visible) BasicText("✓", style = style(14f, 700, Color.White))
                            }
                            BasicText(calendar.name, style = style(17f, 400, colors.label), modifier = Modifier.padding(start = 14.dp))
                        }
                        if (index < store.calendars.lastIndex) Box(Modifier.padding(start = 54.dp).fillMaxWidth().height(0.5.dp).background(colors.separator))
                    }
                }
            }
        }
    }
}

@Composable
private fun key(value: Any, content: @Composable () -> Unit) = androidx.compose.runtime.key(value) { content() }
