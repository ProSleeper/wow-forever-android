package app.gamenative.ui.screen.xserver

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val PREFS = "wow_forever"
private const val KEY_ENABLED = "edge_guard_enabled"
private const val KEY_TOP = "edge_guard_top_dp"
private const val KEY_BOTTOM = "edge_guard_bottom_dp"

// The button takes over the place of the screen lock button it replaced, so it stays where it was dragged to.
private const val KEY_BUTTON_X = "lock_button_x"
private const val KEY_BUTTON_Y = "lock_button_y"
private val BUTTON_PLACE = Offset(0.54f, 0.02f)

// In automatic size the strips are never thinner than this, for devices that report no gesture area at an edge
// (three-button navigation).
private const val MIN_EDGE_DP = 20f

/** The largest strip the player can set, in dp. 0 means no strip at that edge. */
internal const val MAX_EDGE_DP = 150

/** Stored in place of a size: the strip follows the system's gesture area at that edge. */
internal const val AUTO_EDGE = -1

/** How tall a strip is, in dp: the size the player set, or in [AUTO_EDGE] the system gesture area but at least 20 dp. */
internal fun edgeStripDp(setting: Int, systemGestureDp: Float): Float =
    if (setting == AUTO_EDGE) maxOf(systemGestureDp, MIN_EDGE_DP) else setting.coerceIn(0, MAX_EDGE_DP).toFloat()

/** Whether the edge guard is on and how tall its strips are. It starts on, in automatic size, remembered across launches. */
@Stable
internal class EdgeGuardSetting(private val prefs: SharedPreferences) {
    var enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, true))
        private set

    /** The top strip's size in dp, or [AUTO_EDGE]. */
    var top by mutableIntStateOf(prefs.getInt(KEY_TOP, AUTO_EDGE))
        private set

    /** The bottom strip's size in dp, or [AUTO_EDGE]. */
    var bottom by mutableIntStateOf(prefs.getInt(KEY_BOTTOM, AUTO_EDGE))
        private set

    /** While the size panel is open; the strips are then tinted so they can be seen. Not remembered. */
    var adjusting by mutableStateOf(false)

    fun toggle() {
        enabled = !enabled
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun updateTop(dp: Int) {
        top = dp
        prefs.edit().putInt(KEY_TOP, dp).apply()
    }

    fun updateBottom(dp: Int) {
        bottom = dp
        prefs.edit().putInt(KEY_BOTTOM, dp).apply()
    }
}

@Composable
internal fun rememberEdgeGuardSetting(): EdgeGuardSetting {
    val context = LocalContext.current
    return remember { EdgeGuardSetting(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)) }
}

/**
 * Turns the edge guard on and off, shown with the on-screen controls. A closed lock means it's on. A long press opens
 * the panel that sizes the strips. It can be dragged like the keyboard button, for an on-screen control at the edge
 * that the guard would otherwise cover.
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
        onLongClick = { setting.adjusting = true },
    )
}

/** The system's gesture area at the top and at the bottom, in dp. */
@Composable
private fun systemGestureDp(): Pair<Float, Float> {
    val density = LocalDensity.current
    val gestures = WindowInsets.systemGestures
    return with(density) { gestures.getTop(density).toDp().value to gestures.getBottom(density).toDp().value }
}

/**
 * While the guard is on, keeps a touch that starts at the top or bottom edge of the screen from reaching the game.
 * Those are the swipes that pull down the status bar or go home, and Android only takes one over once it has begun, so
 * until then the game would read it as a drag and turn the camera. A touch that starts anywhere else works as before.
 *
 * Each strip is as tall as the player set it, or by default as the system's gesture area at that edge. Being hit is
 * enough: Compose gives a touch to the first sibling under it that takes pointer input and keeps the whole gesture
 * there, so nothing below the strip sees it. While the size panel is open the strips are tinted, even with the guard
 * off, so the player sees what they are sizing.
 */
@Composable
internal fun BoxScope.EdgeSwipeGuard(setting: EdgeGuardSetting) {
    if (!setting.enabled && !setting.adjusting) return
    val (systemTop, systemBottom) = systemGestureDp()
    val top = edgeStripDp(setting.top, systemTop).dp
    val bottom = edgeStripDp(setting.bottom, systemBottom).dp
    val tint = if (setting.adjusting) Color.Red.copy(alpha = 0.35f) else Color.Transparent
    if (top > 0.dp) EdgeStrip(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top), tint)
    if (bottom > 0.dp) EdgeStrip(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom), tint)
}

@Composable
private fun EdgeStrip(modifier: Modifier, tint: Color) {
    Box(
        modifier
            .background(tint)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            },
    )
}

/** The panel a long press on the lock button opens: a slider for each strip, and Auto to go back to the system size. */
@Composable
internal fun BoxScope.EdgeGuardPanel(setting: EdgeGuardSetting) {
    if (!setting.adjusting) return
    val (systemTop, systemBottom) = systemGestureDp()
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.8f),
        contentColor = Color.White,
        modifier = Modifier.align(Alignment.Center).width(360.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Edge guard size", style = MaterialTheme.typography.titleMedium)
            EdgeSizeRow("Top", setting.top, systemTop, setting::updateTop)
            EdgeSizeRow("Bottom", setting.bottom, systemBottom, setting::updateBottom)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { setting.adjusting = false }) { Text("Done") }
            }
        }
    }
}

@Composable
private fun EdgeSizeRow(label: String, value: Int, systemDp: Float, onChange: (Int) -> Unit) {
    val shown = edgeStripDp(value, systemDp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (value == AUTO_EDGE) "$label: Auto (${shown.roundToInt()} dp)" else "$label: $value dp",
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onChange(AUTO_EDGE) }, enabled = value != AUTO_EDGE) { Text("Auto") }
    }
    Slider(
        value = shown.coerceAtMost(MAX_EDGE_DP.toFloat()),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = 0f..MAX_EDGE_DP.toFloat(),
    )
}
