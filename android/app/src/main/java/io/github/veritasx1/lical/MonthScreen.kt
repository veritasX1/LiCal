package io.github.veritasx1.lical

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

private const val MONTHS_AROUND = 120
private val ROW_HEIGHT = 104.dp

/** The rows of the month list: a month's name, then its weeks (only that month's days shown). */
sealed class MonthRow {
    data class Title(val month: YearMonth) : MonthRow()
    data class Week(val month: YearMonth, val days: List<LocalDate>) : MonthRow()
}

fun monthRows(center: YearMonth): List<MonthRow> {
    val rows = mutableListOf<MonthRow>()
    for (offset in -MONTHS_AROUND..MONTHS_AROUND) {
        val month = center.plusMonths(offset.toLong())
        rows.add(MonthRow.Title(month))
        Rules.monthWeeks(month.year, month.monthValue).forEach { rows.add(MonthRow.Week(month, it)) }
    }
    return rows
}

/** Month view like the iPhone's: the months scroll on without end, the weekday letters stay on top,
 *  each day shows its number (today white in a red circle) and up to two events as tinted pills. */
@Composable
fun MonthScreen(store: Store, focus: YearMonth, state: LazyListState, onVisibleMonth: (YearMonth) -> Unit, onDay: (LocalDate) -> Unit) {
    val colors = palette()
    val center = remember { YearMonth.now() }
    val rows = remember(center) { monthRows(center) }
    LaunchedEffect(focus) {
        val index = rows.indexOfFirst { it is MonthRow.Title && it.month == focus }
        // Start at the month's first week: its name is already the large title above the list.
        if (index >= 0 && rows.getOrNull(state.firstVisibleItemIndex)?.let { monthOf(it) } != focus) state.scrollToItem(index + 1)
    }
    val visible by remember { derivedStateOf { rows.getOrNull(state.firstVisibleItemIndex)?.let(::monthOf) } }
    LaunchedEffect(visible) { visible?.let(onVisibleMonth) }
    val revision = store.revision
    val today = LocalDate.now()
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        items(rows.size, key = { index -> rows[index].let { if (it is MonthRow.Title) "t${it.month}" else "w${(it as MonthRow.Week).month}${it.days.first()}" } }) { index ->
            when (val row = rows[index]) {
                is MonthRow.Title -> BasicText(MONTHS[row.month.monthValue - 1], style = style(22f, 700, if (row.month == YearMonth.from(today)) colors.red else colors.label),
                    modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp).fillMaxWidth())
                is MonthRow.Week -> WeekRow(store, row, today, revision, onDay)
            }
        }
    }
}

private fun monthOf(row: MonthRow) = when (row) {
    is MonthRow.Title -> row.month
    is MonthRow.Week -> row.month
}

@Composable
private fun WeekRow(store: Store, row: MonthRow.Week, today: LocalDate, revision: Int, onDay: (LocalDate) -> Unit) {
    val colors = palette()
    val items = remember(row, revision) { store.occurrences(row.days.first(), row.days.last().plusDays(1)) }
    val layout = remember(items) { Rules.weekLayout(items, row.days) }
    val byKey = remember(items) { items.associateBy { it.key } }
    val inMonth = row.days.map { YearMonth.from(it) == row.month }
    Box(Modifier.fillMaxWidth().height(ROW_HEIGHT)) {
        // The line above the week, only over the month's own days (like the iPhone).
        Canvas(Modifier.fillMaxWidth().height(1.dp)) {
            val column = size.width / 7
            val first = inMonth.indexOfFirst { it }
            val last = inMonth.indexOfLast { it }
            if (first >= 0) drawLine(colors.separator, Offset(column * first + 4.dp.toPx(), 0f), Offset(column * (last + 1) - 4.dp.toPx(), 0f), 1.dp.toPx())
        }
        Row(Modifier.fillMaxSize()) {
            row.days.forEachIndexed { column, day ->
                Column(Modifier.weight(1f).fillMaxSize().clickable(enabled = inMonth[column]) { onDay(day) }.padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!inMonth[column]) return@Column
                    DayNumber(day, today, colors)
                    Spacer(Modifier.height(5.dp))
                    val cell = Rules.cellRows(layout, column, 3)
                    // Bars of all-day/multi-day events (their lane keeps them straight across the week), then the others.
                    val barsHere = layout.bars.filter { it.first <= column && column <= it.last && it.lane < cell.lanes }.sortedBy { it.lane }
                    for (lane in 0 until cell.lanes) {
                        val bar = barsHere.firstOrNull { it.lane == lane }
                        if (bar == null) Spacer(Modifier.height(20.dp)) else {
                            val item = byKey.getValue(bar.key)
                            EventPill(if (bar.first == column || column == 0) item.title else "", colors.system(store.calendar(item.event.calendar)?.color ?: "blue"),
                                Modifier.fillMaxWidth().padding(start = if (bar.first == column) 2.dp else 0.dp, end = if (bar.last == column) 2.dp else 0.dp, bottom = 2.dp))
                        }
                    }
                    for (key in cell.lines) {
                        val item = byKey.getValue(key)
                        EventPill(item.title, colors.system(store.calendar(item.event.calendar)?.color ?: "blue"),
                            Modifier.fillMaxWidth().padding(horizontal = 2.dp).padding(bottom = 2.dp))
                    }
                    if (cell.hidden > 0) BasicText("+${cell.hidden}", style = style(11f, 500, colors.secondary), modifier = Modifier.padding(top = 1.dp))
                }
            }
        }
    }
}

@Composable
private fun DayNumber(day: LocalDate, today: LocalDate, colors: Palette) {
    val weekend = day.dayOfWeek.value >= 6
    if (day == today) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(colors.red), contentAlignment = Alignment.Center) {
            BasicText(day.dayOfMonth.toString(), style = style(20f, 600, Color.White, tabular = true))
        }
    } else {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            BasicText(day.dayOfMonth.toString(), style = style(20f, 500, if (weekend) colors.secondary else colors.label, tabular = true).copy(textAlign = TextAlign.Center))
        }
    }
}

/** The weekday letters under the toolbar, as on the iPhone (Monday first in Germany). */
@Composable
fun WeekdayLetters(modifier: Modifier = Modifier) {
    val colors = palette()
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        WEEKDAY_LETTERS.forEachIndexed { index, letter ->
            BasicText(letter, style = style(13f, 500, if (index >= 5) colors.secondary else colors.label).copy(textAlign = TextAlign.Center), modifier = Modifier.weight(1f))
        }
    }
}
