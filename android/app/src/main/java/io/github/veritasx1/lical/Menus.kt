package io.github.veritasx1.lical

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import io.github.veritasx1.lical.i18n.tr

/*
 * iOS 18 (Liquid Glass taken back, card 7d17b8be): a choice opens as a pop-up menu at its row on a matt
 * material, a question comes up from the bottom as an action sheet with „Abbrechen“ (rule 730101d2).
 */

private val EDGE = 8.dp

/** Where a menu goes: [above] with its foot on the anchor's foot, else with its head on the anchor's head; horizontally
 *  flush with the anchor's [end] (menus) or by the anchor's place on the screen (questions). Always inside the window. */
private class MenuPosition(private val edge: Int, private val overlap: Int, private val end: Boolean, private val above: Boolean?) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = when {
            end -> anchorBounds.right - popupContentSize.width
            anchorBounds.center.x < windowSize.width / 3 -> anchorBounds.left - overlap
            anchorBounds.center.x > windowSize.width * 2 / 3 -> anchorBounds.right - popupContentSize.width + overlap
            else -> anchorBounds.center.x - popupContentSize.width / 2
        }
        val up = above ?: (anchorBounds.center.y > windowSize.height / 2)
        val wantedUp = anchorBounds.bottom + overlap - popupContentSize.height
        val y = if (up && wantedUp >= edge || !up && anchorBounds.top - overlap + popupContentSize.height > windowSize.height - edge && wantedUp >= edge)
            wantedUp else anchorBounds.top - overlap
        return IntOffset(x.coerceIn(edge, maxOf(edge, windowSize.width - popupContentSize.width - edge)),
            y.coerceIn(edge, maxOf(edge, windowSize.height - popupContentSize.height - edge)))
    }
}

/** The menu's card: matt like iOS 18's menu material, rounded 13 dp, a soft shadow; it grows out of its row. */
@Composable
private fun MenuCard(origin: TransformOrigin, content: @Composable () -> Unit) {
    val colors = palette()
    val shape = RoundedCornerShape(13.dp)
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(shown, enter = fadeIn() + scaleIn(initialScale = 0.8f, transformOrigin = origin)) {
        Box(Modifier.padding(EDGE).width(250.dp).shadow(24.dp, shape, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape).background(if (colors.dark) Color(0xFF252527) else Color(0xFFEDEDF0))) { content() }
    }
}

/**
 * A pop-up menu at its row (iOS 18): the choices one under the other with hairlines between them, the chosen one with ✓
 * in front, a wider gap after [separatorAfter]. Opens over the row flush right, above it when it fits; a long list scrolls.
 */
@Composable
fun PopupMenu(choices: List<String>, selected: Int, dots: List<Color>? = null, separatorAfter: Set<Int> = emptySet(),
              onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    val colors = palette()
    val density = LocalDensity.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
    Popup(popupPositionProvider = remember { MenuPosition(with(density) { EDGE.roundToPx() }, with(density) { 6.dp.roundToPx() }, end = true, above = null) },
        onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        MenuCard(TransformOrigin(1f, 0.5f)) {
            Column(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
                choices.forEachIndexed { index, choice ->
                    Row(Modifier.fillMaxWidth().clickable { onChoose(index) }.padding(start = 12.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        BasicText(if (index == selected) "✓" else "", style = style(17f, 600, colors.label), modifier = Modifier.width(28.dp))
                        dots?.getOrNull(index)?.let { Box(Modifier.padding(end = 10.dp).size(12.dp).clip(CircleShape).background(it)) }
                        BasicText(choice, style = style(17f, 400, colors.label))
                    }
                    if (index < choices.lastIndex)
                        Box(Modifier.fillMaxWidth().height(if (index in separatorAfter) 8.dp else 0.5.dp)
                            .background(if (index in separatorAfter) (if (colors.dark) Color(0x33000000) else Color(0x14000000)) else colors.separator))
                }
            }
        }
    }
}

/** An iOS action sheet: the choices in a card, "Abbrechen" below. */
@Composable
fun ActionSheet(choices: List<Pair<String, Boolean>>, onCancel: () -> Unit, message: String? = null, onChoose: (Int) -> Unit) {
    val colors = palette()
    val card = if (colors.dark) Color(0xFF2C2C2E) else Color.White
    // Its own edge-to-edge window: inside another dialog the system bars give no insets, and „Abbrechen“ slid
    // under the gesture bar (288c354d). The window dims the screen itself.
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel, properties = androidx.compose.ui.window.DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Measured where it matters (288c354d, three tries with window flags and insets failed): where the
        // „Abbrechen“ card ends on the screen, and where it should end – above the gesture zone of the app's own window
        // (inside dialogs the insets read 0), 8 dp higher. The difference goes onto the bottom space.
        val view = androidx.compose.ui.platform.LocalView.current
        val density = androidx.compose.ui.platform.LocalDensity.current
        val gestureFoot = remember { activityBottomInset(view.context) }
        var lift by remember { mutableStateOf(0) }
        Box(Modifier.fillMaxSize().clickable(onClick = onCancel), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 10.dp + with(density) { lift.toDp() })) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(card)) {
                    // The explanation above the choices, small and grey like iOS
                    if (message != null) {
                        BasicText(message, style = style(13f, 400, colors.secondary).copy(textAlign = TextAlign.Center),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp))
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
                    }
                    choices.forEachIndexed { index, (label, destructive) ->
                        if (index > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
                        BasicText(label, style = style(19f, 400, if (destructive) colors.red else colors.system("blue")).copy(textAlign = TextAlign.Center),
                            modifier = Modifier.fillMaxWidth().clickable { onChoose(index) }.padding(vertical = 17.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                BasicText(tr("Abbrechen"), style = style(19f, 600, colors.red).copy(textAlign = TextAlign.Center),   // LiCal's accent, bold like the iOS calendar
                    modifier = Modifier.fillMaxWidth().onGloballyPositioned { card ->
                        val origin = IntArray(2).also { view.getLocationOnScreen(it) }
                        val cardFoot = origin[1] + card.boundsInWindow().bottom.toInt()
                        val wanted = screenHeight(view.context) - gestureFoot - with(density) { 8.dp.roundToPx() }
                        val next = (lift + cardFoot - wanted).coerceIn(0, screenHeight(view.context) / 4)   // never more than a quarter
                        if (kotlin.math.abs(next - lift) > 1) lift = next
                    }.clip(RoundedCornerShape(14.dp)).background(card).clickable(onClick = onCancel).padding(vertical = 17.dp))
            }
        }
    }
}

/** An .ics file without an event LiCal can read, in the words of the Ubuntu app; an iOS alert with "OK". */
@Composable
fun UnreadableFile(name: String, dark: Boolean, onClose: () -> Unit) =
    Notice(tr("Kein Termin gefunden"), tr("In „{name}“ steht kein Termin, den LiCal lesen kann.", "name" to name), dark, onClose, onClose)

/** [onAway]: back and a tap beside it. */
@Composable
private fun Notice(title: String, text: String, dark: Boolean, onAway: () -> Unit, onClose: () -> Unit) {
    val colors = remember(dark) { Palette(dark) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onAway) {
        Column(Modifier.width(270.dp).clip(RoundedCornerShape(14.dp)).background(if (colors.dark) Color(0xFF2C2C2E) else Color.White)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 19.dp, bottom = 16.dp)) {
                BasicText(title, style = style(17f, 600, colors.label).copy(textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
                BasicText(text,
                    style = style(13f, 400, colors.label).copy(textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
            BasicText("OK", style = style(17f, 600, colors.red).copy(textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onClose).padding(vertical = 13.dp))
        }
    }
}

/** What is not on the disk yet (card a9fc3cdf): said as long as it is so, and tried again by itself. */
@Composable
internal fun NotSavedBar(store: Store) {
    val why = store.notSaved ?: return
    val colors = LocalPalette.current
    androidx.compose.runtime.LaunchedEffect(store) { while (!store.tryAgain()) kotlinx.coroutines.delay(5_000) }
    Column(Modifier.fillMaxWidth().background(colors.red).padding(horizontal = 16.dp, vertical = 8.dp)) {
        BasicText(if (why == NotSaved.Full) tr("Der Speicher ist voll. Deine letzten Änderungen sind noch nicht gesichert. Gib Speicherplatz frei und lass {app} so lange offen.", "app" to "LiCal")
            else tr("Deine letzten Änderungen lassen sich gerade nicht sichern. Lass {app} offen und versuch es noch einmal.", "app" to "LiCal"), style = style(13f, 400, Color.White))
        if (why != NotSaved.Full) BasicText(tr("Noch einmal"), style = style(15f, 600, Color.White),
            modifier = Modifier.clickable { store.tryAgain() }.padding(vertical = 13.dp))
    }
}

/** The newest file was damaged (card a9fc3cdf). „OK“ puts it aside and keeps what is shown. */
@Composable
internal fun OlderShown(at: java.time.LocalDateTime, dark: Boolean, onClose: () -> Unit) {
    val hour = if (Clock.twelve) Clock.text(at) else tr("{hm} Uhr", "hm" to Clock.text(at))
    val day = at.toLocalDate()
    val told = if (day == java.time.LocalDate.now()) tr("von heute um {time}", "time" to hour) else tr("vom {day} um {time}", "day" to Dates.text(day), "time" to hour)
    Notice(tr("Die Datei mit deinen Terminen war beschädigt."), tr("{app} hat den letzten guten Stand geöffnet, {when}. Was danach kam, fehlt.", "app" to "LiCal", "when" to told), dark, {}, onClose)
}

/** The phone's own calendar did not take a change (card 9cf62132). */
@Composable
internal fun PhoneRefused(what: Store.Refused, dark: Boolean, onClose: () -> Unit) = when (what) {
    Store.Refused.Saving -> Notice(tr("Der Termin ist nicht gesichert."), tr("Dein Handy hat die Änderung nicht angenommen. Versuch es noch einmal oder wähle einen anderen Kalender."), dark, onClose, onClose)
    Store.Refused.Deleting -> Notice(tr("Der Termin ist noch da."), tr("Dein Handy hat das Löschen nicht angenommen. Versuch es noch einmal."), dark, onClose, onClose)
}

/** The bottom inset of the app's own (edge-to-edge) window: the larger of navigation bar and gesture zone. */
private fun activityBottomInset(context: android.content.Context): Int {
    var c: android.content.Context? = context
    while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
    val insets = (c as? android.app.Activity)?.window?.decorView?.rootWindowInsets ?: return 0
    val compat = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets)
    return maxOf(compat.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom,
        compat.getInsets(androidx.core.view.WindowInsetsCompat.Type.mandatorySystemGestures()).bottom)
}

/** The whole screen's height in pixels (status and navigation bars included). */
private fun screenHeight(context: android.content.Context): Int =
    if (android.os.Build.VERSION.SDK_INT >= 30)
        context.getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.bounds.height()
    else context.resources.displayMetrics.heightPixels
