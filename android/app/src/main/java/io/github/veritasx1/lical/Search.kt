package io.github.veritasx1.lical

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.veritasx1.lical.i18n.tr

/**
 * Search like the iPhone's calendar (card cf07ab69, 1 – Android had none): a field with a round ✕ beside it (iOS 26 on) on top, the hits
 * below by day, each with its time, the calendar's color, title and place. A tap shows the event (details).
 */
@Composable
fun SearchScreen(store: Store, onOpen: (Occurrence) -> Unit, onClose: () -> Unit) {
    val colors = palette()
    var text by remember { mutableStateOf("") }
    val hits = remember(text, store.revision) { store.search(text) }
    val focus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focused = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(colors.background).clickable(enabled = false) {}
        .windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.ime)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape)
                .background(if (colors.dark) Color(0x3D767680) else Color(0x1F767680)).padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.Search, colors.secondary, 18.dp)
                Spacer(Modifier.width(6.dp))
                BasicTextField(text, { text = it }, singleLine = true, textStyle = style(17f, 400, colors.label), cursorBrush = SolidColor(colors.red),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = tr("Suchen") },
                    decorationBox = { inner -> if (text.isEmpty()) BasicText(tr("Suchen"), style = style(17f, 400, colors.secondary)); inner() })
                if (text.isNotEmpty()) Box(Modifier.size(44.dp).clip(CircleShape).clickable { text = ""; runCatching { focus.requestFocus() } }
                    .semantics { contentDescription = tr("Suche leeren") }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(colors.secondary), contentAlignment = Alignment.Center) {
                        GlyphIcon(Glyph.Close, colors.background, 10.dp)
                    }
                } else Spacer(Modifier.width(8.dp))
            }
            Box(Modifier.padding(start = 8.dp).size(44.dp).clip(CircleShape).background(if (colors.dark) Color(0x3D767680) else Color(0x1F767680))
                .clickable(onClick = onClose).semantics { contentDescription = tr("Suche schließen") }, contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.Close, colors.label, 17.dp)
            }
        }
        if (text.isNotBlank() && hits.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                BasicText(tr("Keine Treffer"), style = style(17f, 400, colors.secondary))
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            hits.groupBy { Rules.daysCovered(it).first }.forEach { (day, items) ->
                item(key = "tag-$day") {
                    BasicText(Dates.text(day), style = style(15f, 600, colors.label),
                        modifier = Modifier.fillMaxWidth().background(if (colors.dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7))
                            .padding(horizontal = 16.dp, vertical = 6.dp))
                }
                items.forEach { item ->
                    item(key = item.key) { Hit(store, item) { keyboard?.hide(); focused.clearFocus(); onOpen(item) } }
                }
            }
        }
    }
}

@Composable
private fun Hit(store: Store, item: Occurrence, onClick: () -> Unit) {
    val colors = palette()
    val start = Rules.parse(item.start).at.toLocalTime()
    val end = Rules.parse(item.end).at.toLocalTime()
    val color = colors.system(store.calendar(item.event.calendar)?.color ?: "blue")
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(textWidth(64.dp))) {
            if (item.allDay) BasicText(tr("ganztägig"), style = style(13f, 400, colors.label))
            else {
                BasicText(Clock.text(start), style = style(13f, 400, colors.label, tabular = true))
                BasicText(Clock.text(end), style = style(13f, 400, colors.secondary, tabular = true))
            }
        }
        Box(Modifier.width(4.dp).height(textWidth(36.dp)).clip(CircleShape).background(color))
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            BasicText(item.title.ifBlank { tr("Neuer Termin") }, style = style(17f, 400, colors.label), maxLines = if (largeText) 3 else 1)
            if (item.event.location.isNotBlank()) BasicText(item.event.location, style = style(13f, 400, colors.secondary), maxLines = if (largeText) 3 else 1)
        }
    }
    Box(Modifier.padding(start = 90.dp).fillMaxWidth().height(0.5.dp).background(colors.separator))
}
