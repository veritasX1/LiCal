package io.github.veritasx1.lical

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

private const val YEARS_AROUND = 50

/** Year view like the iPhone's: the years scroll on, each with twelve small months in three columns,
 *  month names in red, today in a red circle. A tap on a month opens it in the month view. */
@Composable
fun YearScreen(focus: Int, onMonth: (YearMonth) -> Unit) {
    val colors = palette()
    val center = LocalDate.now().year
    val state = rememberLazyListState(initialFirstVisibleItemIndex = YEARS_AROUND + (focus - center))
    val today = LocalDate.now()
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        items(2 * YEARS_AROUND + 1, key = { it }) { index ->
            val year = center - YEARS_AROUND + index
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                BasicText(year.toString(), style = style(34f, 700, if (year == today.year) colors.red else colors.label),
                    modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.separator))
                for (row in 0 until 4) {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        for (column in 0 until 3) {
                            val month = YearMonth.of(year, row * 3 + column + 1)
                            MiniMonth(month, today, Modifier.weight(1f).clickable { onMonth(month) }.padding(horizontal = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMonth(month: YearMonth, today: LocalDate, modifier: Modifier) {
    val colors = palette()
    Column(modifier) {
        BasicText(MONTHS[month.monthValue - 1], style = style(16f, 700, colors.red), modifier = Modifier.padding(bottom = 4.dp, start = 2.dp))
        for (week in Rules.monthWeeks(month.year, month.monthValue)) {
            Row(Modifier.fillMaxWidth()) {
                for (day in week) {
                    Box(Modifier.weight(1f).height(16.dp), contentAlignment = Alignment.Center) {
                        if (YearMonth.from(day) != month) return@Box
                        if (day == today) Box(Modifier.size(16.dp).clip(CircleShape).background(colors.red))
                        BasicText(day.dayOfMonth.toString(), style = style(9.5f, if (day == today) 700 else 500,
                            if (day == today) Color.White else colors.label, tabular = true))
                    }
                }
            }
        }
    }
}
