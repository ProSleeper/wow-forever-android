package app.gamenative.ui.screen.xserver

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val PREFS = "wow_forever"
private const val KEY_ENABLED = "edge_guard_enabled"

// The button takes over the place of the screen lock button it replaced, so it stays where it was dragged to.
private const val KEY_BUTTON_X = "lock_button_x"
private const val KEY_BUTTON_Y = "lock_button_y"
private val BUTTON_PLACE = Offset(0.54f, 0.02f)

// In automatic size the strips are never thinner than this, for devices that report no gesture area at an edge
// (three-button navigation).
private const val MIN_EDGE_DP = 20f

/** The tallest a strip can be made, in dp. 0 means no strip at that edge. */
internal const val MAX_EDGE_DP = 150

/** Stored in place of a height: the strip follows the system's gesture area at that edge. */
internal const val AUTO_EDGE = -1

/** The narrowest a strip can be made, as a share of the screen's width. */
internal const val MIN_SPAN = 0.1f

private val HANDLE = 32.dp

/** How tall a strip is, in dp: the height the player set, or in [AUTO_EDGE] the system gesture area but at least 20 dp. */
internal fun edgeStripDp(height: Int, systemGestureDp: Float): Float =
    if (height == AUTO_EDGE) maxOf(systemGestureDp, MIN_EDGE_DP) else height.coerceIn(0, MAX_EDGE_DP).toFloat()

/** A strip's left and right ends moved together by [delta] (a share of the width), keeping its width on screen. */
internal fun moveSpan(left: Float, right: Float, delta: Float): Pair<Float, Float> {
    val width = right - left
    val newLeft = (left + delta).coerceIn(0f, 1f - width)
    return newLeft to newLeft + width
}

/** A strip's left end moved by [delta], never past the screen or closer than [MIN_SPAN] to the right end. */
internal fun stretchLeft(left: Float, right: Float, delta: Float): Float = (left + delta).coerceIn(0f, right - MIN_SPAN)

/** A strip's right end moved by [delta], never past the screen or closer than [MIN_SPAN] to the left end. */
internal fun stretchRight(left: Float, right: Float, delta: Float): Float = (right + delta).coerceIn(left + MIN_SPAN, 1f)

/**
 * One strip: how tall it is from its edge of the screen, and which part of the width it covers (0 = the left side of
 * the screen, 1 = the right). It always starts at its edge, since that is where the swipes it stops begin.
 */
@Stable
internal class EdgeStripSetting(private val prefs: SharedPreferences, private val prefix: String) {
    var height by mutableIntStateOf(prefs.getInt("${prefix}_dp", AUTO_EDGE))
    var left by mutableFloatStateOf(prefs.getFloat("${prefix}_left", 0f))
    var right by mutableFloatStateOf(prefs.getFloat("${prefix}_right", 1f))

    val isFullWidth get() = left <= 0f && right >= 1f

    fun fullWidth() {
        left = 0f
        right = 1f
    }

    fun save() {
        prefs.edit().putInt("${prefix}_dp", height).putFloat("${prefix}_left", left).putFloat("${prefix}_right", right).apply()
    }
}

/** Whether the edge guard is on and where its strips are. It starts on, with full-width strips in automatic height. */
@Stable
internal class EdgeGuardSetting(private val prefs: SharedPreferences) {
    var enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, true))
        private set

    val top = EdgeStripSetting(prefs, "edge_guard_top")
    val bottom = EdgeStripSetting(prefs, "edge_guard_bottom")

    /** While the strips are being placed; they are then shown and can be dragged. Not remembered. */
    var adjusting by mutableStateOf(false)
        private set

    fun toggle() {
        enabled = !enabled
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun startAdjusting() {
        adjusting = true
    }

    fun finishAdjusting() {
        top.save()
        bottom.save()
        adjusting = false
    }
}

@Composable
internal fun rememberEdgeGuardSetting(): EdgeGuardSetting {
    val context = LocalContext.current
    return remember { EdgeGuardSetting(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)) }
}

/**
 * Turns the edge guard on and off, shown with the on-screen controls. A closed lock means it's on. A long press lets
 * the player place the strips. It can be dragged like the keyboard button, for an on-screen control at the edge that
 * the guard would otherwise cover.
 */
@Composable
internal fun EdgeGuardButton(setting: EdgeGuardSetting) {
    FloatingButton(
        keyX = KEY_BUTTON_X,
        keyY = KEY_BUTTON_Y,
        defaultPlace = BUTTON_PLACE,
        icon = if (setting.enabled) Icons.Default.Lock else Icons.Default.LockOpen,
        contentDescription = if (setting.enabled) "Edge swipe guard on" else "Edge swipe guard off",
        onClick = setting::toggle,
        onLongClick = setting::startAdjusting,
    )
}

/** The system's gesture area at the top and at the bottom, in dp. */
@Composable
private fun systemGestureDp(): Pair<Float, Float> {
    val density = LocalDensity.current
    val gestures = WindowInsets.systemGestures
    return with(density) { gestures.getTop(density).toDp().value to gestures.getBottom(density).toDp().value }
}

/** Where a strip sits on a screen [width] by [height] pixels, in pixels. */
private class StripRect(val x: Float, val y: Float, val width: Float, val height: Float)

private fun stripRect(strip: EdgeStripSetting, atTop: Boolean, systemDp: Float, density: Density, width: Float, height: Float): StripRect {
    val tall = with(density) { edgeStripDp(strip.height, systemDp).dp.toPx() }
    return StripRect(strip.left * width, if (atTop) 0f else height - tall, (strip.right - strip.left) * width, tall)
}

private fun Modifier.place(rect: StripRect, density: Density): Modifier = with(density) {
    offset { IntOffset(rect.x.roundToInt(), rect.y.roundToInt()) }.size(rect.width.toDp(), rect.height.toDp())
}

/**
 * While the guard is on, keeps a touch that starts on a strip at the top or bottom edge of the screen from reaching the
 * game. Those are the swipes that pull down the status bar or go home, and Android only takes one over once it has
 * begun, so until then the game would read it as a drag and turn the camera. A touch that starts anywhere else works
 * as before.
 *
 * Each strip is by default as tall as the system's gesture area at that edge and as wide as the screen; the player can
 * change both (see [EdgeGuardPanel]). Being hit is enough: Compose gives a touch to the first sibling under it that
 * takes pointer input and keeps the whole gesture there, so nothing below the strip sees it.
 */
@Composable
internal fun BoxScope.EdgeSwipeGuard(setting: EdgeGuardSetting) {
    if (!setting.enabled || setting.adjusting) return
    val density = LocalDensity.current
    val (systemTop, systemBottom) = systemGestureDp()
    BoxWithConstraints(Modifier.matchParentSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        listOf(Triple(setting.top, true, systemTop), Triple(setting.bottom, false, systemBottom)).forEach { (strip, atTop, system) ->
            val rect = stripRect(strip, atTop, system, density, w, h)
            if (rect.height > 0f) {
                Box(
                    Modifier.place(rect, density).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent()
                        }
                    },
                )
            }
        }
    }
}

/**
 * Placing the strips, opened by a long press on the lock button and drawn over everything. Each strip shows in red:
 * dragging it moves it sideways, the round handles at its ends make it narrower or wider, and the one on its inner side
 * makes it taller or shorter. A strip always stays against its edge of the screen. The panel in the middle puts a strip
 * back to the system height or the full width.
 */
@Composable
internal fun BoxScope.EdgeGuardPanel(setting: EdgeGuardSetting) {
    if (!setting.adjusting) return
    val (systemTop, systemBottom) = systemGestureDp()
    BoxWithConstraints(Modifier.matchParentSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        StripEditor(setting.top, atTop = true, systemDp = systemTop, width = w, height = h)
        StripEditor(setting.bottom, atTop = false, systemDp = systemBottom, width = w, height = h)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.8f),
        contentColor = Color.White,
        modifier = Modifier.align(Alignment.Center).width(340.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Edge guard strips", style = MaterialTheme.typography.titleMedium)
            Text(
                "Drag a red strip to move it. Drag its round handles to resize it.",
                style = MaterialTheme.typography.bodySmall,
            )
            StripRow("Top", setting.top, systemTop)
            StripRow("Bottom", setting.bottom, systemBottom)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = setting::finishAdjusting) { Text("Done") }
            }
        }
    }
}

@Composable
private fun StripRow(label: String, strip: EdgeStripSetting, systemDp: Float) {
    val tall = edgeStripDp(strip.height, systemDp).roundToInt()
    val span = "${(strip.left * 100).roundToInt()}-${(strip.right * 100).roundToInt()}%"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$label: $tall dp${if (strip.height == AUTO_EDGE) " (Auto)" else ""}, $span",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { strip.height = AUTO_EDGE }, enabled = strip.height != AUTO_EDGE) { Text("Auto") }
        TextButton(onClick = strip::fullWidth, enabled = !strip.isFullWidth) { Text("Full") }
    }
}

@Composable
private fun StripEditor(strip: EdgeStripSetting, atTop: Boolean, systemDp: Float, width: Float, height: Float) {
    val density = LocalDensity.current
    val rect = stripRect(strip, atTop, systemDp, density, width, height)
    val handle = with(density) { HANDLE.toPx() }

    // The strip itself: dragging moves it sideways.
    Box(
        Modifier
            .place(rect, density)
            .background(Color.Red.copy(alpha = 0.4f))
            .border(1.dp, Color.Red)
            .pointerInput(width) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val (l, r) = moveSpan(strip.left, strip.right, drag.x / width)
                    strip.left = l
                    strip.right = r
                }
            },
    )

    // Handles stay on screen even when the strip is thin or gone, so it can always be brought back.
    val middleY = (if (atTop) rect.height / 2 else height - rect.height / 2).coerceIn(handle / 2, height - handle / 2)
    val leftX = rect.x.coerceIn(handle / 2, width - handle / 2)
    val rightX = (rect.x + rect.width).coerceIn(handle / 2, width - handle / 2)
    Handle(leftX, middleY) { dx, _ -> strip.left = stretchLeft(strip.left, strip.right, dx / width) }
    Handle(rightX, middleY) { dx, _ -> strip.right = stretchRight(strip.left, strip.right, dx / width) }

    val innerY = (if (atTop) rect.height else height - rect.height).coerceIn(handle / 2, height - handle / 2)
    Handle(rect.x + rect.width / 2, innerY) { _, dy ->
        val now = edgeStripDp(strip.height, systemDp)
        val grown = with(density) { (if (atTop) dy else -dy).toDp().value }
        strip.height = (now + grown).roundToInt().coerceIn(0, MAX_EDGE_DP)
    }
}

/** A round handle centred on ([x], [y]) in pixels, that reports how far it is dragged. */
@Composable
private fun Handle(x: Float, y: Float, onDrag: (Float, Float) -> Unit) {
    val density = LocalDensity.current
    val half = with(density) { (HANDLE / 2).toPx() }
    val drag by rememberUpdatedState(onDrag)
    Box(
        Modifier
            .offset { IntOffset((x - half).roundToInt(), (y - half).roundToInt()) }
            .size(HANDLE)
            .background(Color.White.copy(alpha = 0.9f), CircleShape)
            .border(2.dp, Color.Red, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    drag(amount.x, amount.y)
                }
            },
    )
}
