package io.github.veritasx1.lical

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.veritasx1.lical.i18n.tr

/** Web addresses, mail and phone links and the way back into LiMail/LiNotes – tappable in the notes (card 45400a07). */
private val LINK = Regex("""(?:https?://|www\.|(?:mailto|tel):|(?:limail|lical|linotes)://)[^\s<>"']+[^\s<>"'.,;:!?)\]]""")

/** The notes with their links: blue, underlined, a tap opens them (the system hands limail:// to LiMail). */
fun linked(text: String, color: Color) = buildAnnotatedString {
    var at = 0
    for (m in LINK.findAll(text)) {
        append(text.substring(at, m.range.first))
        val url = m.value.let { if (it.startsWith("www.")) "https://$it" else it }
        withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline)))) { append(m.value) }
        at = m.range.last + 1
    }
    append(text.substring(at))
}

/**
 * A tapped event like on the iPhone (card 45400a07): first what it is – title, place, day and time, calendar, notes with
 * tappable links –, „Bearbeiten“ top right opens the editor. Before, a tap went straight into editing and the notes were cut.
 * A page of its own (card 1d71cdef) like iOS 18: „‹ Mai“ and „Bearbeiten“ as plain text in the bar, Kalender and Erinnerung
 * change right here in their pop-up menus, „Termin löschen“ is the red row at the end of the list and asks in an action sheet.
 */
@Composable
fun EventDetails(store: Store, item: Occurrence, onEdit: () -> Unit, fromSearch: Boolean = false, onMoved: (Event) -> Unit = {}, onClose: () -> Unit) {
    val colors = palette()
    val card = if (colors.dark) Color(0xFF1C1C1E) else Color.White
    val start = Rules.parse(item.start)
    val end = Rules.parse(item.end)
    // The stored event (a series for a repeating one): what the menus change.
    val stored = store.event(item.event.id) ?: item.event
    var calendarId by remember(item) { mutableStateOf(stored.calendar) }
    var alerts by remember(item) { mutableStateOf(if (item.event.id.startsWith(DEVICE)) stored.alerts else item.event.alerts) }
    val calendar = store.calendar(calendarId)
    val readOnly = store.isReadOnly(item.event.calendar)
    var confirmDelete by remember(item) { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val notifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(if (colors.dark) Color.Black else Color(0xFFF2F2F7)).clickable(enabled = false) {}) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                // Back to where the event was tapped, named by its month like the iPhone („‹ Mai“), or „Suche“ (cf07ab69).
                BarButton(tr("Zurück"), onClose) {
                    BackChevron(colors.red)
                    BasicText(if (fromSearch) tr("Suche") else MONTHS[start.date.monthValue - 1], style = style(17f, 400, colors.red), softWrap = false, modifier = Modifier.padding(start = 6.dp))
                }
                Box(Modifier.weight(1f))
                if (!readOnly) BarButton(tr("Bearbeiten"), onEdit) { BasicText(tr("Bearbeiten"), style = style(17f, 400, colors.red)) }
            }
            Column(Modifier.padding(horizontal = 32.dp, vertical = 12.dp)) {
                BasicText(item.title.ifBlank { tr("Neuer Termin") }, style = style(22f, 700, colors.label))
                if (item.event.location.isNotBlank()) BasicText(item.event.location, style = style(15f, 400, colors.secondary),
                    modifier = Modifier.padding(top = 2.dp))
                BasicText(Dates.text(start.date), style = style(15f, 400, colors.label), modifier = Modifier.padding(top = 10.dp))
                val time = when {
                    item.allDay -> tr("ganztägig")
                    start.date == end.date -> Clock.range(start.at, end.at, " – ")   // „16:00 – 17:00“ like iOS
                    else -> tr("bis {day}, {to}", "day" to Dates.text(end.date, weekday = false), "to" to Clock.text(end.at))
                }
                BasicText(time, style = style(15f, 400, colors.label))
                val ownDay = item.zoneStart?.let { Rules.parse(it).date } ?: start.date
                Editing.repeatText(item.event.rrule, start.date.takeIf { it == ownDay }, Rules.endZone(item.event))
                    ?.let { BasicText(it, style = style(15f, 400, colors.label)) }
            }
            // The day around the event like the iPhone (card 9ce07a9f, picture 14): an hour before to an hour after.
            if (!item.allDay && start.date == end.date) Cell(card) {
                DayStrip(start.at.toLocalTime(), end.at.toLocalTime(), item.title, colors.system(calendar?.color ?: "blue"))
            }
            if (calendar != null) Cell(card) {
                val choices = store.writableCalendars()
                if (readOnly || choices.size < 2) LabelAndValue(tr("Kalender ").trim(), Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(colors.system(calendar.color)))
                    BasicText(calendar.name, style = style(17f, 400, colors.secondary), modifier = Modifier.padding(start = 8.dp))
                } else MenuRow(tr("Kalender ").trim(), calendar.name, choices.map { it.name }, dot = colors.system(calendar.color),
                    dots = choices.map { colors.system(it.color) }) { index ->
                    store.event(item.event.id)?.let { store.put(it.copy(calendar = choices[index].id)) }?.let { kept ->
                        calendarId = kept.calendar
                        if (kept.id != item.event.id) onMoved(kept)          // between LiCal and the phone it gets another number
                    }
                }
            }
            if (!readOnly) Cell(card) {
                val options = Alerts.choices(item.allDay).filter { !calendarId.startsWith(DEVICE) || it.first >= 0 }
                val labels = listOf(tr("Ohne")) + options.map { it.second }
                MenuRow(tr("Erinnerung"), Alerts.label(alerts.getOrNull(0), item.allDay), labels, separatorAfter = setOf(0)) { index ->
                    val chosen = if (index == 0) null else options[index - 1].first
                    val next = if (chosen == null) emptyList() else listOf(chosen) + alerts.drop(1)
                    if (store.event(item.event.id)?.let { store.put(Alerts.setAlerts(it, next)) } != null) alerts = next.filterNotNull()
                    if (chosen != null && !calendarId.startsWith(DEVICE) && !Reminders.mayNotify(context) && android.os.Build.VERSION.SDK_INT >= 33)
                        notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            // Like the editor: a change here is a change of the whole series (d03d3c6).
            if (!readOnly && stored.rrule != null) BasicText(tr("Kalender und Erinnerung gelten für alle Termine dieser Serie."),
                style = style(13f, 400, colors.secondary), modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 2.dp, bottom = 6.dp))
            if (item.event.notes.isNotBlank()) Cell(card) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    BasicText(tr("Notizen"), style = style(13f, 400, colors.secondary))
                    BasicText(linked(item.event.notes, colors.system("blue")), style = style(17f, 400, colors.label), modifier = Modifier.padding(top = 4.dp))
                }
            }
            // iOS 18: the red row at the end of the list.
            if (!readOnly) Cell(card) {
                BasicText(tr("Termin löschen"), style = style(17f, 400, colors.red).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    modifier = Modifier.fillMaxWidth().clickable { confirmDelete = true }.padding(vertical = 14.dp))
            }
            Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars).height(24.dp))
        }
        if (confirmDelete) DeleteSheet(store, item.event.id, Rules.forEditing(item).start, onCancel = { confirmDelete = false }) { onClose() }
    }
}

/** A small day view: the hours from one before the start to one after the end, the event as a block in its calendar's color. */
@Composable
private fun DayStrip(from: java.time.LocalTime, to: java.time.LocalTime, title: String, color: Color) = InPlace(1.15f) {
    val colors = palette()
    val first = maxOf(0, from.hour - 1)
    val last = minOf(24, (if (to.minute > 0) to.hour + 1 else to.hour) + 1)
    val hour = 36.dp
    val top = 18.dp   // room for the first hour's label above its line
    fun at(minutes: Int) = top + hour * ((minutes - first * 60) / 60f)
    Box(Modifier.fillMaxWidth().height(top * 2 + hour * (last - first)).padding(horizontal = 16.dp)) {
        for (h in first..last) {
            Row(Modifier.padding(top = at(h * 60) - 9.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(Clock.hour(h % 24), style = style(13f, 400, colors.secondary, tabular = true), modifier = Modifier.size(width = 52.dp, height = 18.dp))
                Box(Modifier.weight(1f).height(0.5.dp).background(colors.separator))
            }
        }
        val startMin = from.hour * 60 + from.minute
        val endMin = maxOf(startMin + 15, if (to == java.time.LocalTime.MIDNIGHT) 24 * 60 else to.hour * 60 + to.minute)
        Box(Modifier.padding(start = 56.dp, top = at(startMin)).fillMaxWidth().height(at(endMin) - at(startMin))
            .clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
            BasicText(title.ifBlank { tr("Neuer Termin") }, style = style(13f, 600, Color.White), maxLines = 1)
        }
    }
}

/** A cell of the details page, an inset group like iOS 18's. */
@Composable
private fun Cell(background: Color, content: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(background)) { content() }
}

/** A text button in the bar (iOS 18): no capsule, 44 dp high. */
@Composable
private fun BarButton(description: String, onClick: () -> Unit, content: @Composable () -> Unit) = InPlace {
    Row(Modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).semantics { contentDescription = description }
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

/** The back arrow, drawn (no „‹“ character, Li-Gestaltung). */
@Composable
private fun BackChevron(color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(width = 12.dp, height = 20.dp)) {
        val path = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.85f, size.height * 0.08f); lineTo(size.width * 0.15f, size.height * 0.5f)
            lineTo(size.width * 0.85f, size.height * 0.92f) }
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(2.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}
