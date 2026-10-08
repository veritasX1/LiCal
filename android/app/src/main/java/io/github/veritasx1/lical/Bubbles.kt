package io.github.veritasx1.lical

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/*
 * iOS 26 floats its choices and questions as glass right where they were asked for (Richard's iPhone pictures 05, 07, 16;
 * cards b61c1670, 2ee72a48): a pop-up menu at its row, a question with one red capsule at its button. Nothing slides up from
 * the bottom, nothing moves the form, there is no „Abbrechen“ – a tap next to it closes. Both are placed inside the Box of
 * the element that opened them, so the popup's anchor is that element.
 */

private val EDGE = 8.dp

/** Where a bubble goes: [above] with its foot on the anchor's foot, else with its head on the anchor's head; horizontally
 *  flush with the anchor's [end] (menus) or by the anchor's place on the screen (questions). Always inside the window. */
private class BubblePosition(private val edge: Int, private val overlap: Int, private val end: Boolean, private val above: Boolean?) : PopupPositionProvider {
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

/** The glass card both share: light, rounded, a soft shadow; it grows out of where it was opened. */
@Composable
private fun GlassCard(width: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp, origin: TransformOrigin, modifier: Modifier = Modifier,
                      content: @Composable () -> Unit) {
    val colors = palette()
    val shape = RoundedCornerShape(corner)
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(shown, enter = fadeIn() + scaleIn(initialScale = 0.8f, transformOrigin = origin)) {
        Box(modifier.padding(EDGE).width(width).shadow(24.dp, shape, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(shape).background(if (colors.dark) Color(0xFF2C2C2E) else Color(0xFFF9F9FB)).border(0.5.dp, colors.glassBorder, shape)) { content() }
    }
}

/**
 * A pop-up menu at its row (iOS 26, picture 05): the choices on glass, the chosen one with ✓ in front, a line after
 * [separatorAfter]. Opens over the row flush right, above it when it fits; a long list scrolls.
 */
@Composable
fun GlassMenu(choices: List<String>, selected: Int, dots: List<Color>? = null, separatorAfter: Set<Int> = emptySet(),
              onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    val colors = palette()
    val density = LocalDensity.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
    Popup(popupPositionProvider = remember { BubblePosition(with(density) { EDGE.roundToPx() }, with(density) { 6.dp.roundToPx() }, end = true, above = null) },
        onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        GlassCard(250.dp, 26.dp, TransformOrigin(1f, 0.5f)) {
            Column(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                choices.forEachIndexed { index, choice ->
                    Row(Modifier.fillMaxWidth().clickable { onChoose(index) }.padding(start = 14.dp, end = 18.dp, top = 11.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        BasicText(if (index == selected) "✓" else "", style = style(17f, 600, colors.label), modifier = Modifier.width(30.dp))
                        dots?.getOrNull(index)?.let { Box(Modifier.padding(end = 10.dp).size(12.dp).clip(CircleShape).background(it)) }
                        BasicText(choice, style = style(17f, 400, colors.label))
                    }
                    if (index in separatorAfter && index < choices.lastIndex)
                        Box(Modifier.padding(horizontal = 22.dp, vertical = 4.dp).fillMaxWidth().height(0.5.dp).background(colors.separator))
                }
            }
        }
    }
}

/**
 * A question at the button that asked it (iOS 26, pictures 07 and 16): the question, below it one capsule per action (red when
 * [destructive]).
 * No „Abbrechen“ – a tap next to it or Back closes it without doing anything.
 */
@Composable
fun ConfirmBubble(question: String, actions: List<String>, onDismiss: () -> Unit, destructive: Boolean = true, onChoose: (Int) -> Unit) {
    val colors = palette()
    val density = LocalDensity.current
    Popup(popupPositionProvider = remember { BubblePosition(with(density) { EDGE.roundToPx() }, with(density) { 18.dp.roundToPx() }, end = false, above = null) },
        onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        GlassCard(270.dp, 32.dp, TransformOrigin(0.5f, 0.5f)) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(question, style = style(17f, 400, colors.label), modifier = Modifier.padding(start = 14.dp, end = 8.dp, bottom = 12.dp))
                val fill = if (colors.dark) Color(0x3D767680) else Color(0x29767680)
                actions.forEachIndexed { index, action ->
                    // Red only for what destroys something (HIG; Richard) – saving is in the label color.
                    BasicText(action, style = style(17f, 400, if (destructive) colors.red else colors.label).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        modifier = Modifier.fillMaxWidth().clip(CircleShape).background(fill).clickable { onChoose(index) }
                            .semantics { contentDescription = "$question $action" }.padding(vertical = 14.dp))
                }
            }
        }
    }
}
