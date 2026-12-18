package app.gamenative.ui.screen.xserver

import android.graphics.RectF
import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.ControlElement
import kotlin.math.sqrt

/**
 * A see-through pad over the 28 cells that drives the right stick while WoW's gamepad radial menu
 * (the ≡ / START button's menu, `Blizzard_Gamepad/UI/Radials/GamepadRadial.lua`) is open, so a
 * touch player can pick its segments by dragging (2026-12-18 user request).
 *
 * The game picks with the right stick only (`AddAxisBinding(GAMEPAD_STICK_RIGHT, ProcessInput)`):
 * pushed past 0.5 it highlights the segment in that direction, back under 0.2 it triggers it and
 * the menu closes (a page segment such as emotes keeps it open). B (`GAMEPAD_FACE_RIGHT`) closes the
 * main page, START toggles it. WFA can't see the menu, so the pad follows those inputs:
 * - START down shows it (never hides it: shown by mistake costs little, see below; hidden by
 *   mistake would leave the menu without a way to pick).
 * - A drag that went past the game's threshold, then let go, hides it (the menu took the pick).
 * - B down hides it.
 * - A tap without a drag hides it and goes to the button under the finger as a normal tap: when
 *   the pad is up but the menu is not, the cells still work (on release instead of on press).
 *
 * The pad lies over every button in its area (cells, and the right stick or R3 when the player's
 * layout puts them there: on the phone they took the drags, 2026-12-18) except the ones the menu
 * itself reads ([isRadialMenuButton]: START, B, LB/RB, the D-pad). Pure logic: the view feeds it
 * touches and sends what it returns.
 */
class RadialStickPad {
    enum class Release { NONE, TAP, PICK, CANCEL }

    var shown = false
        private set
    val region = RectF()
    var pointerId = NO_POINTER
        private set
    var startX = 0f
        private set
    var startY = 0f
        private set
    var currentX = 0f
        private set
    var currentY = 0f
        private set
    var dragging = false
        private set
    private var peak = 0f
    private var radius = 1f

    /** Shows the pad over [cells] (the cells' bounds), [radiusPx] being a full stick push. False if there are no cells. */
    fun show(cells: RectF, radiusPx: Float): Boolean {
        if (cells.isEmpty) return false
        if (!shown) cancelTouch()
        region.set(cells)
        radius = radiusPx.coerceAtLeast(1f)
        shown = true
        return true
    }

    fun hide() {
        shown = false
        pointerId = NO_POINTER
        dragging = false
        peak = 0f
    }

    fun owns(pointer: Int) = pointerId != NO_POINTER && pointer == pointerId

    /** The touch was cancelled: lets the finger go and stays up. */
    fun cancelTouch() {
        pointerId = NO_POINTER
        dragging = false
        peak = 0f
    }

    /** Takes the touch if the pad is up, free and the point is on it and not on [onOtherButton]. */
    fun down(pointer: Int, x: Float, y: Float, onOtherButton: Boolean): Boolean {
        if (!shown || pointerId != NO_POINTER || onOtherButton || !region.contains(x, y)) return false
        pointerId = pointer
        startX = x
        startY = y
        currentX = x
        currentY = y
        dragging = false
        peak = 0f
        return true
    }

    /** The stick (x right, y down, each -1..1) for this move, or null while it is still a tap. */
    fun move(pointer: Int, x: Float, y: Float): FloatArray? {
        if (!owns(pointer)) return null
        currentX = x
        currentY = y
        var dx = (x - startX) / radius
        var dy = (y - startY) / radius
        val length = sqrt(dx * dx + dy * dy)
        if (!dragging && length * radius < radius * SLOP) return null
        dragging = true
        if (length > 1f) {
            dx /= length
            dy /= length
        }
        peak = maxOf(peak, minOf(length, 1f))
        return floatArrayOf(dx, dy)
    }

    /** The finger is up: what it was. The pad hides itself on [Release.TAP] and [Release.PICK]. */
    fun up(pointer: Int): Release {
        if (!owns(pointer)) return Release.NONE
        val result = when {
            !dragging -> Release.TAP
            peak >= PICK -> Release.PICK
            else -> Release.CANCEL
        }
        pointerId = NO_POINTER
        dragging = false
        peak = 0f
        if (result != Release.CANCEL) shown = false
        return result
    }

    companion object {
        const val NO_POINTER = -1

        /** A full push is this much of the view's width (about 150 px on the Fold7). */
        const val RADIUS_OF_WIDTH = 0.07f

        /** Moving less than this much of a full push is still a tap. */
        const val SLOP = 0.15f

        /** The game starts picking above 0.5 (`thresholdSq = 0.25`). */
        const val PICK = 0.5f

        /** Buttons the radial menu reads (`GamepadRadialMixin:OnLoad`): START, B, LB/RB, the D-pad. */
        private val menuButtons = setOf(
            Binding.GAMEPAD_BUTTON_START, Binding.GAMEPAD_BUTTON_B, Binding.GAMEPAD_BUTTON_L1, Binding.GAMEPAD_BUTTON_R1,
            Binding.GAMEPAD_DPAD_UP, Binding.GAMEPAD_DPAD_RIGHT, Binding.GAMEPAD_DPAD_DOWN, Binding.GAMEPAD_DPAD_LEFT,
        )

        /** Whether a touch on [element] should reach it while the pad is up (one of its bindings is a [menuButtons]). */
        @JvmStatic
        fun isRadialMenuButton(element: ControlElement): Boolean {
            if (isCell(element)) return false
            for (i in 0 until 4) {
                val combo = element.getBindingComboAt(i) ?: continue
                if (menuButtons.any { combo.contains(it) }) return true
            }
            return false
        }

        /** Whether [element] is one of the 28 cells (see [WowTouchLayout.isCell] for the file form). */
        @JvmStatic
        fun isCell(element: ControlElement): Boolean {
            if (element.type != ControlElement.Type.BUTTON || element.shape != ControlElement.Shape.SQUARE) return false
            if (element.text != WowTouchLayout.CELL_TEXT) return false
            val combo = element.getBindingComboAt(0) ?: return false
            return combo.isSingleBinding && WowTouchLayout.cellKeys.contains(combo.primaryBinding)
        }
    }
}
