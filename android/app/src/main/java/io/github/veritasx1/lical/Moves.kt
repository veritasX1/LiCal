package io.github.veritasx1.lical

import io.github.veritasx1.lical.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.UUID

/** An event dragged to another time in the day view (card 51385f76), like the iPhone and LiCal on Ubuntu (window.move_event). */
object Moves {
    const val STEP = 15
    private const val LATEST = 24 * 60 - STEP

    /** What a drag of so many minutes means for an event that starts at [top] minutes of the day: whole quarters of an hour, and it
     *  still starts on this day. */
    fun snapped(minutes: Float, top: Int): Int =
        (Math.round(minutes / STEP) * STEP).coerceIn(-top, maxOf(0, LATEST - top))

    /** How fast the day scrolls along, in dp a second, after so many seconds at the edge (card c568cc7d): a short rest first, then slowly,
     *  so that the time can be met, and faster for the long way. */
    fun edgeSpeed(seconds: Float): Float = if (seconds < 0.3f) 0f else (40f + (seconds - 0.3f) * 180f).coerceAtMost(420f)

    /** What was stored before a move and what is stored since – enough to take it back. [added]: the event that left its series. */
    class Done internal constructor(private val before: Event, private val after: Event, private val added: Event?) {
        /** Back to before – false (and nothing changes) if one of them was changed or deleted since. */
        fun undo(store: Store): Boolean {
            if (store.event(after.id) != after || added != null && store.event(added.id) != added) return false
            if (store.put(before) == null) return false
            added?.let { store.delete(it.id) }
            return true
        }
    }

    /** Move one occurrence by [minutes]. [onlyThis] answers the question for a series (null: this is none); the rules are the editor's. */
    fun move(store: Store, item: Occurrence, minutes: Int, onlyThis: Boolean? = null): Done? {
        // The stored event, not the occurrence's: a phone calendar's occurrence carries no alerts.
        val stored = store.event(item.event.id) ?: return null
        if (minutes == 0 || stored.allDay || store.isReadOnly(stored.calendar)) return null
        val own = Rules.forEditing(item)
        val start = Rules.toEventZone(stored, Rules.parse(item.start).at.plusMinutes(minutes.toLong()))
        val moved = Editing.setStart(stored.copy(start = own.start, end = own.end), Moment(start, true))
        if (stored.rrule == null) return store.put(moved)?.let { done(store, stored, it, null) }
        if (onlyThis == null) return null
        val id = UUID.randomUUID().toString().replace("-", "")
        val (head, tail) = if (onlyThis) Editing.detachOccurrence(stored, own.start, moved, id) else Editing.splitSeries(stored, own.start, moved, id)
        return store.put(head, tail)?.let { (kept, added) -> done(store, stored, kept, added) }
    }

    /** Read back: a phone calendar may keep an event slightly differently than it was given. */
    private fun done(store: Store, before: Event, after: Event, added: Event?) =
        Done(before, store.event(after.id) ?: after, added?.let { store.event(it.id) ?: it })
}

/** After a move: what happened, with „Rückgängig“. */
@Composable
fun MovedBar(text: String, modifier: Modifier = Modifier, onUndo: (() -> Unit)?) {
    val colors = palette()
    Row(modifier.padding(horizontal = 16.dp).shadow(12.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
        .background(if (colors.dark) Color(0xFF2C2C2E) else Color.White).padding(start = 18.dp, end = if (onUndo == null) 18.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicText(text, style = style(15f, 400, colors.label),
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
        if (onUndo != null) BasicText(tr("Rückgängig"), style = style(15f, 600, colors.red),
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onUndo).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 12.dp))
    }
}
