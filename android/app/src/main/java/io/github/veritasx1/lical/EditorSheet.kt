package io.github.veritasx1.lical

import io.github.veritasx1.lical.i18n.tr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import java.time.LocalDate
import java.time.YearMonth

/** What the editor works on: a new event, or an occurrence of a stored one. */
/** [focusTitle]: false when another app hands the event over (Apple: no keyboard then – taps on the calendar choice landed
 *  in the title). */
data class EditRequest(val event: Event, val occurrenceStart: String?, val isNew: Boolean, val focusTitle: Boolean = true,
                       /** Said above the title from the start (a repetition that could not be read). */
                       val hint: String? = null,
                       /** The event was deleted while Android had ended LiCal: what was typed becomes a new one (Kept.kt). */
                       val gone: Boolean = false)

private enum class Picker { None, StartDate, StartTime, EndDate, EndTime }

/** What the open editor holds that is not saved (card ac6d8882): who would close it from outside asks first. */
enum class Unsaved { Nothing, New, Changed }
val LocalUnsaved = androidx.compose.runtime.staticCompositionLocalOf { mutableStateOf(Unsaved.Nothing) }

@Composable
fun DiscardSheet(isNew: Boolean, onCancel: () -> Unit, onDiscard: () -> Unit) = ActionSheet(listOf(tr("Änderungen verwerfen") to true), onCancel = onCancel,
    message = if (isNew) tr("Soll dieser neue Termin wirklich gelöscht werden?") else tr("Möchtest du die Änderungen an diesem Termin wirklich verwerfen?")) { onDiscard() }

/** The event editor like the iPhone's: a sheet with ✕ and a red ✓, the title large on top, then
 *  grouped cards – start/end as date and time pills that open a calendar or a time wheel inline,
 *  all-day, repeat, calendar, notes, and "Termin löschen" for an existing event. Saved only with ✓. */
@Composable
fun EditorSheet(store: Store, request: EditRequest, onClose: (saved: Event?) -> Unit) {
    val colors = palette()
    val series = remember(request) { store.event(request.event.id) }
    val initial = remember(request) { if (request.isNew && Editing.isDefaultTitle(request.event.title)) request.event.copy(title = "") else request.event }
    var draft by rememberSaveable(request, saver = draftSaver(request)) { mutableStateOf(initial) }
    val titleFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var picker by remember(request) { mutableStateOf(Picker.None) }
    var confirmDiscard by remember(request) { mutableStateOf(false) }
    var confirmDelete by remember(request) { mutableStateOf(false) }
    val changed = draft != request.event || request.isNew
    // Like iOS 18 (card a7ca4e69): „Hinzufügen“ / „Fertig“ is grey and does nothing until a new event has a title, or an existing one was changed.
    val canSave = if (request.isNew) draft.title.isNotBlank() else draft != request.event
    // ✕ asks only when something would be lost (a new event: anything typed or chosen).
    val dirty = draft != initial
    // A read-only calendar (holidays): the event is shown, not changed.
    val readOnly = !request.isNew && store.isReadOnly(request.event.calendar)
    val unsaved = LocalUnsaved.current
    androidx.compose.runtime.SideEffect { unsaved.value = if (!dirty || readOnly) Unsaved.Nothing else if (request.isNew) Unsaved.New else Unsaved.Changed }
    androidx.compose.runtime.DisposableEffect(unsaved) { onDispose { unsaved.value = Unsaved.Nothing } }
    val lock = if (readOnly) Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() } } } } else Modifier
    var sharing by remember(request) { mutableStateOf(false) }
    var scanning by remember(request) { mutableStateOf(false) }
    var scanHint by remember(request) { mutableStateOf(request.hint) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scanning = true else scanHint = tr("LiCal darf die Kamera nicht benutzen – in den Einstellungen erlauben.")
    }
    var alertHint by remember(request) { mutableStateOf<String?>(null) }
    val notifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        alertHint = if (granted) null else tr("Erinnerungen brauchen Mitteilungen. Erlaube sie in den Einstellungen deines Handys für LiCal.")
    }
    val groupBackground = if (colors.dark) Color(0xFF1C1C1E) else Color.White
    val sheetBackground = if (colors.dark) Color(0xFF000000) else Color(0xFFF2F2F7)

    // A changed occurrence of a series: „Nur diesen“ or „Alle zukünftigen“, asked at ✓ (card cf07ab69, 4; like iOS).
    var confirmSeries by remember(request) { mutableStateOf(false) }
    val repeating = series?.rrule != null && request.occurrenceStart != null
    // Another repeat rule is about what comes: it cannot be meant for „Nur diesen“ (like iOS).
    val repeatChanged = repeating && draft.rrule != series?.rrule

    fun save(onlyThis: Boolean? = null) {
        if (draft.title.isBlank()) draft = draft.copy(title = tr("Neuer Termin"))
        if (!repeating) { store.put(draft)?.let(onClose); return }          // not taken: the editor stays as it is
        if (onlyThis == null) { confirmSeries = true; return }
        val newId = java.util.UUID.randomUUID().toString().replace("-", "")
        val (head, tail) = if (onlyThis) Editing.detachOccurrence(series!!, request.occurrenceStart!!, draft, newId)
            else if (repeatChanged) Editing.changeRepeat(series!!, request.occurrenceStart!!, draft, newId)
            else Editing.splitSeries(series!!, request.occurrenceStart!!, draft, newId)
        store.put(head, tail)?.let { (kept, added) -> onClose(added ?: kept) }
    }

    // Back (card 061ec3b3): first closes an open wheel, then asks like „Abbrechen“ – it never leaves the app.
    androidx.activity.compose.BackHandler {
        when {
            picker != Picker.None -> picker = Picker.None
            dirty && !readOnly -> confirmDiscard = true
            else -> onClose(null)
        }
    }

    // A new event: the keyboard opens for the title right away (like the iPhone).
    if (request.isNew && request.focusTitle) LaunchedEffect(request) { runCatching { titleFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable(enabled = false) {}) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(top = 10.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(sheetBackground)) {
            // „Abbrechen“  title  „Hinzufügen“ / „Fertig“ as text like iOS 18 (Liquid Glass's ✕ and ✓ taken back 09.10.).
            // A title that does not fit between the two (larger text, longer language) stands below them (card 3ebfb9c9).
            val heading = if (request.isNew) tr("Neuer Termin") else if (readOnly) tr("Termin") else tr("Termin bearbeiten")
            val leave = if (readOnly) tr("Fertig") else tr("Abbrechen")
            val confirm = if (readOnly) "" else if (request.isNew) tr("Hinzufügen") else tr("Fertig")
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            var below by remember { mutableStateOf(false) }
            InPlace { androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                val fits = remember(heading, leave, confirm, maxWidth, density) {
                    fun width(text: String, weight: Int) = with(density) { measurer.measure(text, style(17f, weight), density = density).size.width.toDp() }
                    width(heading, 600) / 2 + maxOf(width(leave, 400), width(confirm, 600)) + 22.dp <= maxWidth / 2
                }
                androidx.compose.runtime.SideEffect { below = !fits }
                HeaderButton(leave, colors.red, Modifier.align(Alignment.CenterStart)) {
                    if (dirty && !readOnly) confirmDiscard = true else onClose(null)
                }
                // „Neuer Termin“ like iOS 18's „Neues Ereignis“.
                if (fits) BasicText(heading, style = style(17f, 600, colors.label),
                    maxLines = 1, modifier = Modifier.align(Alignment.Center))
                if (!readOnly) HeaderButton(confirm, if (canSave) colors.red else colors.tertiary,
                    Modifier.align(Alignment.CenterEnd), bold = true, enabled = canSave) { save() }
            } }
            if (below) BasicText(heading, style = style(17f, 600, colors.label), modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.ime).padding(horizontal = 16.dp)
                ) {
                // A passed-on event (card b483dadf): fill the new event from its QR code.
                if (request.isNew) {
                    Group(groupBackground) {
                        BasicText(tr("Aus QR-Code übernehmen"), style = style(17f, 400, colors.red), modifier = Modifier.fillMaxWidth().clickable {
                            scanHint = null
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) ==
                                android.content.pm.PackageManager.PERMISSION_GRANTED) scanning = true
                            else camera.launch(android.Manifest.permission.CAMERA)
                        }.padding(14.dp))
                    }
                    scanHint?.let { BasicText(it, style = style(13f, 400, colors.secondary), modifier = Modifier.padding(start = 16.dp, top = 6.dp)) }
                    Spacer(Modifier.height(18.dp))
                }
                Group(groupBackground, lock) {
                    BasicTextField(draft.title, { draft = draft.copy(title = it) }, textStyle = style(22f, 700, colors.label),
                        cursorBrush = SolidColor(colors.red), modifier = Modifier.fillMaxWidth().padding(14.dp)
                            .focusRequester(titleFocus).semantics { contentDescription = tr("Titel") },
                        decorationBox = { inner -> if (draft.title.isEmpty()) BasicText(tr("Titel"), style = style(22f, 700, colors.tertiary)); inner() })
                    Divider(colors)
                    BasicTextField(draft.location, { draft = draft.copy(location = it) }, textStyle = style(17f, 400, colors.label),
                        cursorBrush = SolidColor(colors.red), singleLine = true, modifier = Modifier.fillMaxWidth().padding(14.dp),
                        decorationBox = { inner -> if (draft.location.isEmpty()) BasicText(tr("Ort oder Videoanruf"), style = style(17f, 400, colors.tertiary)); inner() })
                }
                Spacer(Modifier.height(18.dp))
                Group(groupBackground, lock) {
                    // Ganztägig first, then Beginn and Ende – the iPhone's order.
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(tr("Ganztägig"), style = style(17f, 400, colors.label), modifier = Modifier.weight(1f))
                        IosSwitch(draft.allDay) { on -> draft = Editing.setAllDay(draft, on); picker = Picker.None }
                    }
                    Divider(colors)
                    val start = Rules.parse(draft.start)
                    val endDay = Editing.lastDay(draft)
                    val endTime = Rules.parse(draft.end).at.toLocalTime()
                    TimeRow(tr("Beginn"), dateText(start.date), if (draft.allDay) null else Clock.text(start.at),
                        picker == Picker.StartDate, picker == Picker.StartTime,
                        { picker = if (picker == Picker.StartDate) Picker.None else Picker.StartDate },
                        { picker = if (picker == Picker.StartTime) Picker.None else Picker.StartTime })
                    AnimatedVisibility(picker == Picker.StartDate) {
                        InPlace { InlineCalendar(start.date) { day -> draft = Editing.setStart(draft, Moment(day.atStartOfDay(), false)) } }
                    }
                    AnimatedVisibility(picker == Picker.StartTime) {
                        TimeWheel(start.at.hour, start.at.minute) { h, m -> draft = Editing.setStart(draft, Moment(start.date.atTime(h, m), true)) }
                    }
                    Divider(colors)
                    TimeRow(tr("Ende"), dateText(endDay), if (draft.allDay) null else Clock.text(endTime),
                        picker == Picker.EndDate, picker == Picker.EndTime,
                        { picker = if (picker == Picker.EndDate) Picker.None else Picker.EndDate },
                        { picker = if (picker == Picker.EndTime) Picker.None else Picker.EndTime })
                    AnimatedVisibility(picker == Picker.EndDate) {
                        InPlace { InlineCalendar(endDay) { day -> draft = Editing.setEnd(draft, Moment(day.atStartOfDay(), false)) } }
                    }
                    AnimatedVisibility(picker == Picker.EndTime) {
                        val end = Rules.parse(draft.end).at
                        TimeWheel(end.hour, end.minute) { h, m -> draft = Editing.setEnd(draft, Moment(end.toLocalDate().atTime(h, m), true)) }
                    }
                    // Time zone (card 7a9187d6): with "Zeitzonen-Unterstützung" or when the event has one; the clock time stays.
                    if (!draft.allDay && (Settings.timeZones || draft.tz != null)) {
                        Divider(colors)
                        val zones = listOf<String?>(null) + (Settings.ZONES + listOfNotNull(draft.tz, Rules.localZone())).distinct().sortedBy { Settings.zoneLabel(it) }
                        MenuRow(tr("Zeitzone"), draft.tz?.let { Settings.zoneLabel(it) } ?: tr("Immer Ortszeit"),
                            zones.map { it?.let(Settings::zoneLabel) ?: tr("Immer Ortszeit") }, enabled = !readOnly, separatorAfter = setOf(0)) { index -> draft = draft.copy(tz = zones[index]) }
                    }
                    Divider(colors)
                    MenuRow(tr("Wiederholen"), Editing.repeatLabel(draft.rrule), Editing.REPEATS.map { it.second }) { index ->
                        val rule = Editing.REPEATS[index].first          // back to what it was: nothing has changed
                        draft = draft.copy(rrule = rule, exdates = if (rule == request.event.rrule) request.event.exdates else emptyList())
                    }
                }
                // Absence with a deputy (card 471febc2): Urlaub, Krank … – all-day, quick lengths. Only in
                // LiCal's own calendars: Google and other phone calendars have no field for it (it would be lost).
                if (!draft.calendar.startsWith(DEVICE) && draft.calendar != Holidays.CALENDAR) Spacer(Modifier.height(18.dp))
                if (!draft.calendar.startsWith(DEVICE) && draft.calendar != Holidays.CALENDAR) Group(groupBackground, lock) {
                    val labels = listOf(tr("Keine")) + Editing.ABSENCES.map { it.label }
                    MenuRow(tr("Abwesenheit"), if (draft.absence == null) tr("Keine") else Editing.absenceLabel(draft.absence), labels, enabled = !readOnly, separatorAfter = setOf(0)) { index ->
                        draft = Editing.setAbsence(draft, if (index == 0) null else Editing.ABSENCES[index - 1].key)
                    }
                    if (draft.absence != null) {
                        Divider(colors)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(tr("Vertretung"), style = style(17f, 400, colors.label), modifier = Modifier.width(textWidth(110.dp)))
                            BasicTextField(draft.deputy ?: "", { draft = Editing.setDeputy(draft, it).copy(deputy = it.ifEmpty { null }) },
                                textStyle = style(17f, 400, colors.label), singleLine = true, cursorBrush = SolidColor(colors.red),
                                modifier = Modifier.weight(1f).semantics { contentDescription = tr("Vertretung") },
                                decorationBox = { inner -> if ((draft.deputy ?: "").isEmpty()) BasicText(tr("Name"), style = style(17f, 400, colors.tertiary)); inner() })
                        }
                        Divider(colors)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (weeks in 1..4) InPlace(1.3f) {
                                BasicText(tr("{weeks} Wo.", "weeks" to weeks), style = style(15f, 500, colors.red).copy(textAlign = TextAlign.Center), maxLines = 1,
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(colors.red.copy(alpha = 0.12f))
                                        .clickable { draft = Editing.absenceWeeks(draft, weeks) }
                                        .semantics { contentDescription = if (weeks == 1) tr("1 Woche") else tr("{weeks} Wochen", "weeks" to weeks) }.padding(vertical = 8.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Group(groupBackground, lock) {
                    val calendar = store.calendar(draft.calendar)
                    val choices = store.writableCalendars()
                    MenuRow(tr("Kalender ").trim(), calendar?.name ?: "", choices.map { it.name }, dot = colors.system(calendar?.color ?: "blue"),
                        dots = choices.map { colors.system(it.color) }, enabled = !readOnly) { index -> draft = draft.copy(calendar = choices[index].id) }
                }
                // Alerts (card 91adf47e) like the iPhone: "Erinnerung", then "Zweite Erinnerung" once the first is set.
                // A phone calendar's all-day event gets no "am Tag (9:00)" (Google stores no alert after the start).
                Spacer(Modifier.height(18.dp))
                Group(groupBackground, lock) {
                    val options = Alerts.choices(draft.allDay).filter { !draft.calendar.startsWith(DEVICE) || it.first >= 0 }
                    val labels = listOf(tr("Ohne")) + options.map { it.second }
                    fun choose(slot: Int, index: Int) {
                        val chosen = if (index == 0) null else options[index - 1].first
                        val current = draft.alerts.map<Int, Int?> { it }.toMutableList().apply { while (size < 2) add(null) }
                        current[slot] = chosen
                        if (slot == 0 && chosen == null) current[1] = null
                        draft = Alerts.setAlerts(draft, current)
                        if (chosen != null && !draft.calendar.startsWith(DEVICE) && !Reminders.mayNotify(context) && android.os.Build.VERSION.SDK_INT >= 33)
                            notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    MenuRow(tr("Erinnerung"), Alerts.label(draft.alerts.getOrNull(0), draft.allDay), labels, enabled = !readOnly, separatorAfter = setOf(0)) { choose(0, it) }
                    if (draft.alerts.isNotEmpty()) {
                        Divider(colors)
                        MenuRow(tr("Zweite Erinnerung"), Alerts.label(draft.alerts.getOrNull(1), draft.allDay), labels, enabled = !readOnly, separatorAfter = setOf(0)) { choose(1, it) }
                    }
                }
                if (alertHint != null) BasicText(alertHint!!, style = style(13f, 400, colors.secondary), modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                Spacer(Modifier.height(18.dp))
                Group(groupBackground, lock) {
                    BasicTextField(draft.notes, { draft = draft.copy(notes = it) }, textStyle = style(17f, 400, colors.label),
                        cursorBrush = SolidColor(colors.red), modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp).padding(14.dp),
                        decorationBox = { inner -> if (draft.notes.isEmpty()) BasicText(tr("Notizen"), style = style(17f, 400, colors.tertiary)); inner() })
                }
                if (readOnly) BasicText(tr("Dieser Kalender kann nur gelesen werden."), style = style(13f, 400, colors.secondary),
                    modifier = Modifier.padding(start = 16.dp, top = 10.dp))
                if (!request.isNew) {
                    Spacer(Modifier.height(18.dp))
                    Group(groupBackground) {
                        BasicText(tr("Als QR-Code teilen"), style = style(17f, 400, colors.red), modifier = Modifier.fillMaxWidth().clickable { sharing = true }.padding(14.dp))
                    }
                }
                if (!request.isNew && !readOnly) {
                    Spacer(Modifier.height(18.dp))
                    Group(groupBackground, lock) {
                        BasicText(tr("Termin löschen"), style = style(17f, 500, colors.red).copy(textAlign = TextAlign.Center),
                            modifier = Modifier.fillMaxWidth().clickable { confirmDelete = true }.padding(14.dp))
                    }
                }
                Spacer(Modifier.height(40.dp))
                Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            }
        }
        if (sharing) QrShareSheet(series ?: draft) { sharing = false }
        if (scanning) QrScanner { text ->
            scanning = false
            val found = text?.let { Ics.fromIcs(it) }
            if (found != null) {
                draft = draft.copy(title = found.title, allDay = found.allDay, start = found.start, end = found.end, location = found.location,
                    notes = found.notes, rrule = found.rrule, exdates = found.exdates, tz = found.tz)
                scanHint = tr("Stimmt alles? Dann tipp auf „Hinzufügen“.") + Ics.hint(text)?.let { " $it" }.orEmpty()
            } else if (text != null) {
                scanHint = tr("In diesem QR-Code steht kein Termin.")
            }
        }
        // iOS 18: the questions come up from the bottom with „Abbrechen“ (rule 730101d2).
        if (confirmDiscard) DiscardSheet(request.isNew, onCancel = { confirmDiscard = false }) { onClose(null) }
        if (confirmSeries) ActionSheet(listOfNotNull((tr("Nur diesen Termin sichern") to false).takeIf { !repeatChanged }, tr("Alle zukünftigen Termine sichern") to false),
            onCancel = { confirmSeries = false }, message = tr("Dieser Termin wiederholt sich.")) { index ->
            confirmSeries = false
            save(onlyThis = index == 0 && !repeatChanged)
        }
        if (confirmDelete) DeleteSheet(store, request.event.id, request.occurrenceStart, onCancel = { confirmDelete = false }) { onClose(null) }
    }
}

private fun dateText(day: LocalDate) = Dates.text(day, weekday = false, short = true)

@Composable
private fun Group(background: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(background).then(modifier), content = content)
}

@Composable
private fun Divider(colors: Palette) = Box(Modifier.padding(start = 14.dp).fillMaxWidth().height(0.5.dp).background(colors.separator))

/** A text button in the sheet's head (iOS 18): red, the confirming one bold, grey while it cannot be used. */
@Composable
private fun HeaderButton(label: String, color: Color, modifier: Modifier, bold: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    BasicText(label, style = style(17f, if (bold) 600 else 400, color),
        modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp))
}

@Composable
private fun TimeRow(label: String, date: String, time: String?, dateOpen: Boolean, timeOpen: Boolean, onDate: () -> Unit, onTime: () -> Unit) {
    val colors = palette()
    LabelAndValue(label, Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Pill(date, dateOpen, tr("{label} Datum", "label" to label), onDate)
        if (time != null) {
            Spacer(Modifier.width(8.dp))
            Pill(time, timeOpen, tr("{label} Uhrzeit", "label" to label), onTime)
        }
    }
}

@Composable
private fun Pill(text: String, open: Boolean, description: String, onClick: () -> Unit) = InPlace(1.3f) {
    val colors = palette()
    val fill = if (colors.dark) Color(0xFF2C2C2E) else Color(0xFFEFEFF0)
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(fill).clickable(onClick = onClick).semantics { contentDescription = "$description $text" }
        .padding(horizontal = 12.dp, vertical = 8.dp)) {
        BasicText(text, style = style(17f, 400, if (open) colors.red else colors.label, tabular = true), softWrap = false)
    }
}

/** An iOS switch: a green track with a white knob. */
@Composable
fun IosSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val colors = palette()
    val track = if (on) colors.system("green") else if (colors.dark) Color(0xFF39393D) else Color(0xFFE9E9EA)
    Box(Modifier.width(52.dp).height(32.dp).clip(CircleShape).background(track).clickable { onChange(!on) }.padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White).border(0.5.dp, Color(0x14000000), CircleShape))
    }
}

/** A label and what belongs to it: side by side, with large text one below the other. */
@Composable
fun LabelAndValue(label: String, modifier: Modifier, value: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val text = style(17f, 400, palette().label)
    if (largeText) Column(modifier.fillMaxWidth()) {
        BasicText(label, style = text)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, content = value)
    } else Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, style = text, modifier = Modifier.weight(1f))
        value()
    }
}

/** A row that opens a short list to choose from (iOS 18: a pop-up menu at the row, card b61c1670; the form stays
 *  where it is). [separatorAfter]: a line after these choices, like iOS after „Ohne“. Also used in the event details. */
@Composable
fun MenuRow(label: String, value: String, choices: List<String>, dot: Color? = null, dots: List<Color>? = null, enabled: Boolean = true,
            separatorAfter: Set<Int> = emptySet(), onChoose: (Int) -> Unit) {
    val colors = palette()
    var open by remember { mutableStateOf(false) }
    // A tap on the row while the menu is open only closes it (the popup's outside tap comes first).
    var closedAt by remember { mutableStateOf<Long?>(null) }
    Box {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { if (closedAt.let { it == null || android.os.SystemClock.uptimeMillis() - it > 300 }) open = true }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (largeText) Column(Modifier.weight(1f)) {
                BasicText(label, style = style(17f, 400, colors.label))
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (dot != null) Box(Modifier.padding(end = 8.dp).size(12.dp).clip(CircleShape).background(dot))
                    BasicText(value, style = style(17f, 400, colors.secondary), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            // The label stays whole; a long value (an e-mail address as calendar name) is shortened with "…".
            else BasicText(label, style = style(17f, 400, colors.label), maxLines = 1, softWrap = false)
            // The value takes the rest, flush right; only a value too long for it ends in "…".
            if (!largeText) Row(Modifier.weight(1f).padding(start = 12.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) Box(Modifier.padding(end = 8.dp).size(12.dp).clip(CircleShape).background(dot))
                BasicText(value, style = style(17f, 400, colors.secondary), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
            }
            UpDownChevron(colors.secondary)
        }
        if (open) PopupMenu(choices, choices.indexOf(value), dots, separatorAfter, onDismiss = { open = false; closedAt = android.os.SystemClock.uptimeMillis() }) { index -> open = false; onChoose(index) }
    }
}

/** The calendar that opens under a date (iOS graphical date picker): month with ‹ ›, the chosen day
 *  in red on a light red circle, today in red. */
@Composable
private fun InlineCalendar(selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val colors = palette()
    var month by remember(selected) { mutableStateOf(YearMonth.from(selected)) }
    val today = LocalDate.now()
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("${MONTHS[month.monthValue - 1]} ${month.year}", style = style(17f, 600, colors.label), modifier = Modifier.weight(1f))
            BasicText("‹", style = style(26f, 500, colors.red), modifier = Modifier.clip(CircleShape).clickable { month = month.minusMonths(1) }.padding(horizontal = 14.dp))
            BasicText("›", style = style(26f, 500, colors.red), modifier = Modifier.clip(CircleShape).clickable { month = month.plusMonths(1) }.padding(horizontal = 14.dp))
        }
        WeekdayLetters()
        for (week in Rules.monthWeeks(month.year, month.monthValue)) {
            Row(Modifier.fillMaxWidth()) {
                for (day in week) {
                    Box(Modifier.weight(1f).height(42.dp), contentAlignment = Alignment.Center) {
                        if (YearMonth.from(day) != month) return@Box
                        val chosen = day == selected
                        Box(Modifier.size(38.dp).clip(CircleShape).background(if (chosen) colors.red.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onPick(day) }, contentAlignment = Alignment.Center) {
                            BasicText(day.dayOfMonth.toString(), style = style(19f, if (chosen) 700 else 400,
                                if (chosen || day == today) colors.red else colors.label, tabular = true))
                        }
                    }
                }
            }
        }
    }
}

/** A time wheel like iOS: hours and minutes (in 5-minute steps) roll under a gray band. */
@Composable
private fun TimeWheel(hour: Int, minute: Int, onPick: (Int, Int) -> Unit) = InPlace(1.3f) {
    val colors = palette()
    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp))
            .background(if (colors.dark) Color(0xFF2C2C2E) else Color(0xFFEFEFF0)))
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val afternoon = if (hour < 12) 0 else 12
            if (Clock.twelve) Wheel((0..11).toList(), hour % 12, { Clock.twelfth(it).toString() }) { onPick(afternoon + it, minute) }
            else Wheel((0..23).toList(), hour) { onPick(it, minute) }
            BasicText(":", style = style(21f, 500, colors.label))
            Wheel((0..55 step 5).toList(), minute - minute % 5) { onPick(hour, it) }
            if (Clock.twelve) Wheel(listOf(0, 12), afternoon, { Clock.half(it) }) { onPick(it + hour % 12, minute) }
        }
    }
}

@Composable
private fun Wheel(values: List<Int>, selected: Int, text: (Int) -> String = { "%02d".format(it) }, onPick: (Int) -> Unit) {
    val colors = palette()
    val itemHeight = 36.dp
    val start = values.indexOf(selected).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    // What is chosen now, not when the wheel was opened: else turning the minutes brought back the hour from before.
    val chosen by androidx.compose.runtime.rememberUpdatedState(selected); val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    fun middle() = (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > 0) 1 else 0).coerceIn(0, values.lastIndex)
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.drop(1).collect { scrolling -> if (!scrolling && values[middle()] != chosen) pick(values[middle()]) }
    }
    // Tapped, or changed from elsewhere: the wheel turns there.
    LaunchedEffect(selected) { if (!state.isScrollInProgress && values[middle()] != selected) state.animateScrollToItem(start) }
    LazyColumn(state = state, modifier = Modifier.testTag("rad").width(72.dp).height(itemHeight * 5), flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(vertical = itemHeight * 2), horizontalAlignment = Alignment.CenterHorizontally) {
        items(values.size) { index ->
            Box(Modifier.height(itemHeight).fillMaxWidth().clickable { onPick(values[index]) }, contentAlignment = Alignment.Center) {
                BasicText(text(values[index]), style = style(21f, if (values[index] == selected) 500 else 400,
                    if (values[index] == selected) colors.label else colors.secondary, tabular = true))
            }
        }
    }
}

/** „Termin löschen“ asked in an action sheet (iOS 18), for a repeating event „Nur diesen“ / „Alle zukünftigen“ / „Alle“.
 *  Shared by the editor and the event details. [occurrenceStart]: the tapped occurrence in a series. */
@Composable
fun DeleteSheet(store: Store, eventId: String, occurrenceStart: String?, onCancel: () -> Unit, onDeleted: () -> Unit) {
    val series = store.event(eventId)
    val repeating = series?.rrule != null && occurrenceStart != null
    if (repeating) ActionSheet(listOf(tr("Nur diesen Termin löschen") to true, tr("Alle zukünftigen Termine löschen") to true, tr("Alle Termine dieser Serie löschen") to true), onCancel,
        message = tr("Dieser Termin wiederholt sich. Was soll gelöscht werden?")) { index ->
        val rest = when (index) {
            0 -> Editing.skipOccurrence(series!!, occurrenceStart!!)
            1 -> Editing.endSeries(series!!, occurrenceStart!!)
            else -> null
        }
        if (if (rest != null) store.put(rest) != null else store.delete(eventId)) onDeleted() else onCancel()
    } else ActionSheet(listOf(tr("Termin löschen") to true), onCancel, message = tr("Möchtest du diesen Termin wirklich löschen? Du kannst ihn danach nicht zurückholen.")) {
        if (store.delete(eventId)) onDeleted() else onCancel()
    }
}
