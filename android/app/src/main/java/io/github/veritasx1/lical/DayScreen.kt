package io.github.veritasx1.lical

import io.github.veritasx1.lical.i18n.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private val HOUR = 52.dp
private val GUTTER = 54.dp

/** Held this near to the upper or lower edge, the day scrolls along. */
private val EDGE = 56.dp
const val MOVING_EVENT = "termin-gezogen"

/** An event held and dragged (card 51385f76). [grip]: where the finger took it, in the day; [finger]: where it is now, on the
 *  screen – so the event keeps following while the day scrolls under a resting finger. */
private class Dragging(val key: String, val top: Int, val grip: Float, val from: Float) {
    var finger by mutableFloatStateOf(from)
}

/** The days LiCal shows, the years 1 to 9999: every day has its page. Counted around today, a birthday of 1980 from an .ics
 *  file had none and the app closed (card 55cdb244). */
val FIRST_DAY: LocalDate = LocalDate.of(1, 1, 1)
val LAST_DAY: LocalDate = LocalDate.of(9999, 12, 31)
private fun pageOf(day: LocalDate) = ChronoUnit.DAYS.between(FIRST_DAY, day.coerceIn(FIRST_DAY, LAST_DAY)).toInt()
private fun dayOf(page: Int) = FIRST_DAY.plusDays(page.toLong())

/** Day view like the iPhone's: the week as a strip of letters and numbers (the chosen day in a black
 *  circle, today red), the date below it, all-day events, then the hours – swipe sideways for the next
 *  or previous day. */
@Composable
fun DayScreen(store: Store, day: LocalDate, onEvent: (Occurrence) -> Unit = {}, onSlot: (LocalDate, Int) -> Unit = { _, _ -> },
              onMove: (Occurrence, Int) -> Unit = { _, _ -> }, onDay: (LocalDate) -> Unit) {
    val colors = palette()
    val pager = rememberPagerState(initialPage = pageOf(day)) { pageOf(LAST_DAY) + 1 }
    LaunchedEffect(day) {
        val page = pageOf(day)
        if (pager.currentPage != page) pager.scrollToPage(page)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { page -> onDay(dayOf(page)) }
    }
    Column(Modifier.fillMaxSize()) {
        InPlace { WeekStrip(day, onDay) }
        BasicText(Dates.text(day),
            style = style(13f, 600, colors.label).copy(textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val shown = dayOf(page)
            InPlace { DayTimeline(store, shown, onEvent, onMove) { hour -> onSlot(shown, hour) } }
        }
    }
}

@Composable
private fun WeekStrip(day: LocalDate, onDay: (LocalDate) -> Unit) {
    val colors = palette()
    val monday = Rules.weekStart(day)
    val today = rememberNow().toLocalDate()   // changes at midnight (13cb929d)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        WeekdayLetters()
        Row(Modifier.fillMaxWidth()) {
            for (offset in 0 until 7) {
                val date = monday.plusDays(offset.toLong())
                val selected = date == day
                val background = when {
                    selected && date == today -> colors.red
                    selected -> colors.label
                    else -> Color.Transparent
                }
                val text = when {
                    selected -> colors.background
                    date == today -> colors.red
                    date.dayOfWeek.value >= 6 -> colors.secondary
                    else -> colors.label
                }
                Box(Modifier.weight(1f).height(40.dp).clickable { onDay(date) }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
                        BasicText(date.dayOfMonth.toString(), style = style(17f, if (selected || date == today) 600 else 400, text, tabular = true), softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTimeline(store: Store, day: LocalDate, onEvent: (Occurrence) -> Unit, onMove: (Occurrence, Int) -> Unit, onSlot: (Int) -> Unit) {
    val colors = palette()
    val revision = store.revision
    val items = remember(day, revision) { store.occurrences(day, day.plusDays(1)) }
    val allDay = items.filter { it.allDay || Rules.daysCovered(it).let { (a, b) -> b > a } }
    val blocks = remember(items) { Rules.timelineLayout(items, day) }
    val byKey = items.associateBy { it.key }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    var placed by remember(day) { mutableStateOf<Int?>(null) }      // where this view put it itself
    val clock = rememberNow()
    val today = clock.toLocalDate()
    LaunchedEffect(day, scroll.maxValue, day == today) {
        // Once – and again when the day becomes today, at midnight, unless somebody has scrolled here (the page for tomorrow is ready before).
        if (scroll.maxValue == 0 || placed != null && (day != today || scroll.value != placed)) return@LaunchedEffect
        // Another day opens at the morning: the first event (half an hour before), at the latest 7:30. Today opens an hour
        // before now, so the now line is always in sight – in the evening too (13cb929d: it sat under the bottom bar).
        val hour = if (day == today) clock.hour + clock.minute / 60f - 1f
            else blocks.minOfOrNull { it.top / 60f - 0.5f }?.coerceAtMost(7.5f) ?: 7.5f
        scroll.scrollTo(with(density) { (HOUR * maxOf(0f, hour)).roundToPx() })
        placed = scroll.value
    }
    // Hold an event and drag it to another time.
    val haptics = LocalHapticFeedback.current
    val drop by rememberUpdatedState(onMove)
    var dragging by remember { mutableStateOf<Dragging?>(null) }
    LaunchedEffect(items) { dragging = null }       // changed meanwhile: the event in hand may be another one
    fun shift(drag: Dragging) = Moves.snapped((drag.finger + scroll.value - drag.grip) / with(density) { HOUR.toPx() } * 60f, drag.top)
    val edge by remember {
        derivedStateOf {
            val drag = dragging
            val near = with(density) { EDGE.toPx() }
            when {
                drag == null || kotlin.math.abs(drag.finger - drag.from) < near / 4 -> 0       // only held so far
                drag.finger < near -> -1
                drag.finger > scroll.viewportSize - near -> 1
                else -> 0
            }
        }
    }
    LaunchedEffect(edge) {
        var last = -1L
        var began = -1L
        while (edge != 0 && if (edge < 0) scroll.canScrollBackward else scroll.canScrollForward) {
            val now = withFrameNanos { it }
            if (began < 0) began = now
            if (last >= 0) scroll.scrollBy(edge * with(density) { Moves.edgeSpeed((now - began) / 1e9f).dp.toPx() } * (now - last) / 1e9f)
            last = now
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (allDay.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(end = 10.dp, top = 4.dp, bottom = 4.dp)) {
                // „toute la journée“ needs two lines (card a3a7ead9); a single word is never taken apart
                val word = ' ' !in tr("ganztägig")
                BasicText(tr("ganztägig"), style = style(9.5f, 500, colors.secondary).copy(textAlign = TextAlign.End, lineHeight = 11.sp), softWrap = !word, maxLines = if (word) 1 else 2,
                    modifier = Modifier.width(textWidth(GUTTER - 4.dp)).padding(top = 5.dp))
                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                    for (item in allDay) EventPill(item.title + (item.event.deputy?.let { tr(" · Vertretung: {it}", "it" to it) } ?: ""),
                        colors.system(store.calendar(item.event.calendar)?.color ?: "blue"),
                        Modifier.fillMaxWidth().padding(bottom = 2.dp).clickable { onEvent(item) }, height = maxOf(22.dp, textWidth(20.dp)), fontSize = 12f,
                        striped = item.event.absence != null)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.separator))
        BoxWithConstraints(Modifier.fillMaxSize().verticalScroll(scroll)) {
            val width = maxWidth
            // Long press on a free hour: a new event there (like the iPhone).
            Box(Modifier.fillMaxWidth().height(HOUR * 24 + 16.dp).pointerInput(day) {
                detectTapGestures(onLongPress = { offset -> onSlot(((offset.y - 8.dp.toPx()) / HOUR.toPx()).toInt().coerceIn(0, 23)) })
            }) {
                Canvas(Modifier.fillMaxSize()) {
                    val hour = HOUR.toPx()
                    for (h in 1 until 24) {
                        val y = 8.dp.toPx() + h * hour
                        drawLine(colors.separator, Offset(GUTTER.toPx() - 6.dp.toPx(), y), Offset(size.width, y), 1.dp.toPx())
                    }
                }
                val now = clock.toLocalTime()
                for (h in 1 until 24) {
                    val nearNow = day == today && kotlin.math.abs(now.hour * 60 + now.minute - h * 60) < 14
                    // „12 PM“ is wider than „12:00“, and the place beside the lines stays as it is
                    if (!nearNow) InPlace(if (Clock.twelve) 1.15f else MOST_IN_PLACE) { BasicText(Clock.hour(h), style = style(11f, 500, colors.secondary, tabular = true).copy(textAlign = TextAlign.End), softWrap = false,
                        modifier = Modifier.width(GUTTER - 10.dp).offset(y = 8.dp + HOUR * h - 7.dp)) }
                }
                val area = width - GUTTER - 8.dp
                for (block in blocks) {
                    val item = byKey.getValue(block.key)
                    val color = colors.system(store.calendar(item.event.calendar)?.color ?: "blue")
                    val left = GUTTER + area * block.column / block.columns
                    val top = 8.dp + HOUR * (block.top / 60f) + 1.dp
                    val height = maxOf(18.dp, HOUR * ((block.bottom - block.top) / 60f) - 2.dp)
                    Box(Modifier.offset(x = left, y = top).width(area / block.columns - 2.dp).height(height)
                        .alpha(if (dragging?.key == block.key) 0.35f else 1f)
                        .clip(RoundedCornerShape(6.dp)).background(colors.eventFill(color)).clickable { onEvent(item) }
                        .then(if (!movable(store, item, day)) Modifier else Modifier.pointerInput(item) {
                            val above = top.toPx()
                            detectDragGesturesAfterLongPress(
                                onDragStart = { at ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    dragging = Dragging(item.key, block.top, above + at.y, above + at.y - scroll.value)
                                },
                                onDrag = { change, _ -> change.consume(); dragging?.finger = above + change.position.y - scroll.value },
                                onDragCancel = { dragging = null },
                                onDragEnd = {
                                    val minutes = dragging?.let(::shift) ?: 0
                                    dragging = null
                                    if (minutes != 0) drop(item, minutes)
                                })
                        })) {
                        Box(Modifier.width(4.dp).fillMaxSize().background(color))
                        Column(Modifier.padding(start = 9.dp, top = 3.dp, end = 4.dp)) {
                            BasicText(item.title, style = style(12.5f, 600, colors.eventText(color)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (height > maxOf(36.dp, textWidth(33.dp))) BasicText(listOfNotNull(item.event.location.ifEmpty { null }, Clock.text(Rules.parse(item.start).at)).joinToString(" · "),
                                style = style(12f, 400, colors.eventText(color).copy(alpha = 0.8f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                // Where it would go, with the new time – over everything else, like on Ubuntu.
                val drag = dragging
                val held = blocks.firstOrNull { it.key == drag?.key }
                if (drag != null && held != null) MovingEvent(store, byKey.getValue(held.key), held, area) { shift(drag) }
                if (day == today) {
                    val y = 8.dp + HOUR * ((now.hour * 60 + now.minute) / 60f)
                    Canvas(Modifier.fillMaxWidth().height(4.dp).offset(y = y - 2.dp)) {
                        drawLine(colors.red, Offset(GUTTER.toPx() - 6.dp.toPx(), size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
                    }
                    // The time on a small red label, like the iPhone.
                    Box(Modifier.offset(x = 4.dp, y = y - 9.dp).clip(RoundedCornerShape(5.dp)).background(colors.red).padding(horizontal = 4.dp, vertical = 1.dp)) {
                        BasicText(Clock.bare(now), style = style(11f, 700, Color.White, tabular = true))
                    }
                }
                Spacer(Modifier.height(1.dp))
            }
        }
    }
}

/** Only what has a time, starts on this day and may be changed at all. */
private fun movable(store: Store, item: Occurrence, day: LocalDate) =
    !store.unreadable && !item.allDay && Rules.parse(item.start).date == day && !store.isReadOnly(item.event.calendar)

/** The event in hand. On its own, so that a move of the finger draws this again and not the whole day. */
@Composable
private fun MovingEvent(store: Store, item: Occurrence, block: Rules.Block, width: androidx.compose.ui.unit.Dp, shift: () -> Int) {
    val colors = palette()
    val minutes = shift()
    val color = colors.system(store.calendar(item.event.calendar)?.color ?: "blue")
    Column(Modifier.offset(x = GUTTER, y = 8.dp + HOUR * ((block.top + minutes) / 60f) + 1.dp).width(width - 2.dp)
        .height(maxOf(38.dp, HOUR * ((block.bottom - block.top) / 60f) - 2.dp)).shadow(8.dp, RoundedCornerShape(6.dp))
        .clip(RoundedCornerShape(6.dp)).background(colors.background).background(colors.eventFill(color))
        .padding(start = 9.dp, top = 3.dp, end = 4.dp).testTag(MOVING_EVENT)) {
        BasicText(item.title, style = style(12.5f, 600, colors.eventText(color)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(Clock.range(Rules.parse(item.start).at.plusMinutes(minutes.toLong()), Rules.parse(item.end).at.plusMinutes(minutes.toLong())),
            style = style(12f, 600, colors.eventText(color), tabular = true), maxLines = 1)
    }
}
