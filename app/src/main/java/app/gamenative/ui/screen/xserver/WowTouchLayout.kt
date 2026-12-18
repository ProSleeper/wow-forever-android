package app.gamenative.ui.screen.xserver

import android.content.Context
import com.winlator.container.Container
import com.winlator.core.FileUtils
import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import com.winlator.inputcontrols.ControlsProfile
import com.winlator.inputcontrols.InputControlsManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * A second on-screen layout for WoW next to the user's own virtual-pad layout.
 *
 * It is a copy of the user's pad profile (every element where it was, shooter mode and the
 * physical-controller bindings untouched) plus 28 nearly invisible square buttons at the bottom
 * right, laid over the PadGrid addon (a separate WoW addon), which redraws WoW's gamepad HUD bars
 * as four flat rows and binds one key to each slot. Rows, bottom to top: base bar (D-pad slots
 * only, on the right half since version 5) 1-4, LT 5-0,-,=, RT F1-F8, LT+RT [ ] ; ' , . / \ .
 * No modifier keys: WoW's self-cast
 * modifier is Alt. Dragging from a cell still turns the camera (button look-through).
 *
 * The copy is its own profile, so the user can move its buttons in the editor; it is only made
 * again when [LAYOUT_VERSION] changes. The pad layout is never changed: switching only moves the
 * container's "profileId" between the two profiles and remembers which one was the pad one.
 */
internal object WowTouchLayout {
    const val PROFILE_NAME = "WoW Touch"
    private const val PROFILE_KEY = "profileId"
    private const val TOUCH_KEY = "wowTouchProfileId"
    private const val PAD_KEY = "wowPadProfileId"
    private const val VERSION_KEY = "wowTouchLayout"

    /**
     * Bumped when the cells change; an older touch profile is then made again.
     * 2 = PadGrid's 4 x 8 rows. 3 = the user's own pad buttons kept, cells corrected for the
     * editor's snapping. 4 = cells pinned to the game picture (anchorX/anchorY/anchorWidth, placed
     * from the live view at every load): version 3 still sat about 14 px high and 11-17 px left on
     * the Fold7, matching a view about 2163 x 1932 when the elements were loaded. 5 = the bottom
     * row's 4 cells on the right half, under the right thumb (2026-12-18, PadGrid moved its slots
     * the same way); from 5 on an older layout gets only its cells made again ([withFreshCells]),
     * so buttons the player placed in it stay.
     */
    const val LAYOUT_VERSION = "5"

    /** Fold7 inner screen, used only when the view has no size yet. */
    private const val FALLBACK_WIDTH = 2184
    private const val FALLBACK_HEIGHT = 1968

    /** PadGrid's keys, bottom row first; columns are D-pad left, up, right, down, then X, Y, B, A. */
    val ROW_KEYS = listOf(
        listOf(Binding.KEY_1, Binding.KEY_2, Binding.KEY_3, Binding.KEY_4),
        listOf(
            Binding.KEY_5, Binding.KEY_6, Binding.KEY_7, Binding.KEY_8,
            Binding.KEY_9, Binding.KEY_0, Binding.KEY_MINUS, Binding.KEY_EQUAL,
        ),
        listOf(
            Binding.KEY_F1, Binding.KEY_F2, Binding.KEY_F3, Binding.KEY_F4,
            Binding.KEY_F5, Binding.KEY_F6, Binding.KEY_F7, Binding.KEY_F8,
        ),
        listOf(
            Binding.KEY_BRACKET_LEFT, Binding.KEY_BRACKET_RIGHT, Binding.KEY_SEMICOLON, Binding.KEY_APOSTROPHE,
            Binding.KEY_COMMA, Binding.KEY_PERIOD, Binding.KEY_SLASH, Binding.KEY_BACKSLASH,
        ),
    )

    // Same numbers as PadGrid's Core.lua, as fractions of the real screen (width for x and sizes,
    // height for y), so the cells sit on its slots without moving anything by hand.
    const val CELL = 0.056f
    private const val PITCH = 0.06f
    private const val ROW_PITCH = 0.07f
    private const val MARGIN = 0.02f
    private const val CELL_OPACITY = 0.15f

    /** A space hides the key label, so PadGrid's spell icon underneath stays readable. */
    internal const val CELL_TEXT = " "

    /** Every key a cell can have. */
    val cellKeys: Set<Binding> by lazy { ROW_KEYS.flatten().toSet() }

    /** A cell's key and where its center should be, as fractions of the real view. */
    data class Cell(val key: Binding, val x: Float, val y: Float)

    /**
     * The editor's grid. InputControlsView snaps to `width / 100` whole pixels and stores element
     * positions as fractions of its size rounded *down* to that step (getMaxWidth/getMaxHeight), so
     * on the Fold7 a stored y of 1.0 is 1953 px, not 1968. Square buttons are `int(snap * 2.5)`
     * pixels from the center at scale 1, times the scale (ControlElement.computeBoundingBox).
     */
    data class Grid(val width: Int, val height: Int) {
        val snap = width / 100
        val maxWidth = width / snap * snap
        val maxHeight = height / snap * snap
        val squareHalf = (snap * 2.5f).toInt()

        companion object {
            fun of(width: Int, height: Int) =
                if (width >= 100 && height >= 100) Grid(width, height) else Grid(FALLBACK_WIDTH, FALLBACK_HEIGHT)
        }
    }

    /** True when the container has a touch layout made before (to offer a reset). */
    fun exists(container: Container): Boolean = container.getExtra(TOUCH_KEY, "").isNotEmpty()

    fun isActive(container: Container): Boolean {
        val touchId = container.getExtra(TOUCH_KEY, "")
        return touchId.isNotEmpty() && container.getExtra(PROFILE_KEY, "0") == touchId
    }

    /**
     * Moves the container to the other layout and returns the profile now in use, or null if the
     * touch profile could not be made (then nothing changed). [viewWidth] and [viewHeight] are the
     * input-controls view's real size in pixels (not its snapped max size); [gameAspect] is the game
     * screen's width over height (the X screen, which is PadGrid's UIParent), 0 if not known.
     */
    fun switch(
        context: Context,
        container: Container,
        manager: InputControlsManager,
        viewWidth: Int,
        viewHeight: Int,
        gameAspect: Float = 0f,
    ): ControlsProfile? {
        val current = container.getExtra(PROFILE_KEY, "0")
        val next = if (isActive(container)) {
            val padId = container.getExtra(PAD_KEY, "0")
            container.putExtra(PROFILE_KEY, padId)
            manager.getProfile(padId.toIntOrNull() ?: 0) ?: manager.getProfile(0)
        } else {
            val old = container.getExtra(TOUCH_KEY, "").toIntOrNull()?.let(manager::getProfile)
            val upToDate = container.getExtra(VERSION_KEY, "") == LAYOUT_VERSION
            // An older layout keeps the player's buttons; only its cells are made again.
            if (old != null && !upToDate) rewriteCells(context, old, viewWidth, viewHeight, gameAspect)
            val touch = old
                ?: create(context, manager, current.toIntOrNull() ?: 0, viewWidth, viewHeight, gameAspect)
                ?: return null
            container.putExtra(VERSION_KEY, LAYOUT_VERSION)
            container.putExtra(PAD_KEY, current)
            container.putExtra(TOUCH_KEY, touch.id.toString())
            container.putExtra(PROFILE_KEY, touch.id.toString())
            touch
        }
        container.saveData()
        return next
    }

    /**
     * Makes the touch layout again from the pad layout (the one to go back to, or the current one
     * when the pad is in use), so buttons deleted or moved in the touch layout come back. Keeps
     * whichever layout is in use: returns the profile now in use, or null if nothing changed.
     */
    fun reset(
        context: Context,
        container: Container,
        manager: InputControlsManager,
        viewWidth: Int,
        viewHeight: Int,
        gameAspect: Float = 0f,
    ): ControlsProfile? {
        val active = isActive(container)
        val padId = if (active) container.getExtra(PAD_KEY, "0") else container.getExtra(PROFILE_KEY, "0")
        val old = container.getExtra(TOUCH_KEY, "").toIntOrNull()?.let(manager::getProfile)
        val touch = create(context, manager, padId.toIntOrNull() ?: 0, viewWidth, viewHeight, gameAspect) ?: return null
        old?.let(manager::removeProfile)
        container.putExtra(VERSION_KEY, LAYOUT_VERSION)
        container.putExtra(PAD_KEY, padId)
        container.putExtra(TOUCH_KEY, touch.id.toString())
        if (active) container.putExtra(PROFILE_KEY, touch.id.toString())
        container.saveData()
        return if (active) touch else manager.getProfile(padId.toIntOrNull() ?: 0) ?: manager.getProfile(0)
    }

    /**
     * "Reset 28 cells": the touch layout keeps every other button as it is (a D-pad or ABXY the
     * player placed stays put) and only its 28 cells are taken out and made again, pinned to
     * PadGrid's slots, so cells moved or deleted in the editor come back (2026-12-18, the player
     * found two cells a few pixels off and didn't want "UI reset" to undo the pad buttons). Works on
     * the touch profile whether or not it is in use; returns it, or null when there is none or it
     * could not be written (then nothing changed). The caller reloads its elements if it is in use.
     */
    fun resetCells(
        context: Context,
        container: Container,
        manager: InputControlsManager,
        viewWidth: Int,
        viewHeight: Int,
        gameAspect: Float = 0f,
    ): ControlsProfile? {
        val touchId = container.getExtra(TOUCH_KEY, "").toIntOrNull() ?: return null
        val touch = manager.getProfile(touchId) ?: return null
        if (!rewriteCells(context, touch, viewWidth, viewHeight, gameAspect)) return null
        container.putExtra(VERSION_KEY, LAYOUT_VERSION)
        container.saveData()
        return touch
    }

    /** Writes [touch]'s profile file again with fresh cells ([withFreshCells]); false if it could not. */
    private fun rewriteCells(context: Context, touch: ControlsProfile, viewWidth: Int, viewHeight: Int, gameAspect: Float): Boolean {
        val file = ControlsProfile.getProfileFile(context, touch.id)
        val data = runCatching { JSONObject(FileUtils.readString(file)) }.getOrNull() ?: return false
        return FileUtils.writeString(file, withFreshCells(data, viewWidth, viewHeight, gameAspect).toString())
    }

    /** Whether [element] (as in a profile file) is one of the 28 cells: a blank square button on one of their keys. */
    fun isCell(element: JSONObject): Boolean {
        if (element.optString("type") != "BUTTON" || element.optString("shape") != "SQUARE") return false
        if (element.optString("text") != CELL_TEXT) return false
        val first = element.optJSONArray("bindings")?.opt(0) ?: return false
        val bound = runCatching { BindingCombo.fromJsonValue(first).toJsonValue().toString() }.getOrNull() ?: return false
        return cellKeyValues.contains(bound)
    }

    private val cellKeyValues: Set<String> by lazy {
        ROW_KEYS.flatten().map { BindingCombo.of(it).toJsonValue().toString() }.toSet()
    }

    /** [touch] (a touch profile's JSON) with its cells taken out and the 28 made again; everything else as it was. */
    fun withFreshCells(touch: JSONObject, viewWidth: Int, viewHeight: Int, gameAspect: Float = 0f): JSONObject {
        val data = JSONObject(touch.toString())
        val old = data.optJSONArray("elements") ?: JSONArray()
        val elements = JSONArray()
        for (i in 0 until old.length()) {
            val element = old.optJSONObject(i) ?: continue
            if (!isCell(element)) elements.put(element)
        }
        val cells = elementsJson(viewWidth, viewHeight, gameAspect)
        for (i in 0 until cells.length()) elements.put(cells.getJSONObject(i))
        data.put("elements", elements)
        return data
    }

    /** The pad layout WFA ships ("Physical Controller Default"), what "UI reset" puts back in the pad layout. */
    const val DEFAULT_PAD_ASSET = "inputcontrols/profiles/controls-0.icp"

    /**
     * "UI reset" while the pad layout is in use: rewrites that profile (same id and name) from
     * [DEFAULT_PAD_ASSET], elements, physical-controller bindings and radial menus included, and
     * reloads what the profile keeps in memory. The touch layout is not touched. Returns the pad
     * profile, or null if it could not be done (then nothing changed).
     */
    fun resetPad(context: Context, container: Container, manager: InputControlsManager): ControlsProfile? {
        if (isActive(container)) return null
        val padId = container.getExtra(PROFILE_KEY, "0").toIntOrNull() ?: 0
        val pad = manager.getProfile(padId) ?: return null
        val asset = runCatching {
            JSONObject(context.assets.open(DEFAULT_PAD_ASSET).bufferedReader().use { it.readText() })
        }.getOrNull() ?: return null
        val data = defaultPadJson(asset, pad.id, pad.name)
        if (!FileUtils.writeString(ControlsProfile.getProfileFile(context, pad.id), data.toString())) return null
        pad.setCursorSpeed(data.optDouble("cursorSpeed", 1.0).toFloat())
        pad.loadControllers()
        pad.loadRadialMenus()
        return pad
    }

    /** [asset] (the shipped default) as the profile [id] named [name]. */
    fun defaultPadJson(asset: JSONObject, id: Int, name: String): JSONObject {
        val data = JSONObject(asset.toString())
        data.put("id", id)
        data.put("name", name)
        data.remove("template")
        return data
    }

    /**
     * At game start: when the touch layout was made by an older [LAYOUT_VERSION], makes its cells
     * again (see [resetCells]: the player's other buttons stay) so the change reaches the phone
     * without switching back and forth.
     */
    fun upgradeIfOld(context: Context, container: Container, manager: InputControlsManager, gameAspect: Float) {
        if (!exists(container) || container.getExtra(VERSION_KEY, "") == LAYOUT_VERSION) return
        resetCells(context, container, manager, 0, 0, gameAspect)
    }

    /** Width over height of a "WxH" screen size, or 0. */
    fun aspectOf(screenSize: String?): Float {
        val parts = screenSize?.split("x")?.mapNotNull { it.trim().toIntOrNull() } ?: return 0f
        return if (parts.size == 2 && parts[0] > 0 && parts[1] > 0) parts[0].toFloat() / parts[1] else 0f
    }

    private fun create(
        context: Context,
        manager: InputControlsManager,
        padId: Int,
        viewWidth: Int,
        viewHeight: Int,
        gameAspect: Float = 0f,
    ): ControlsProfile? {
        val source = manager.getProfile(padId) ?: manager.getProfile(0) ?: manager.getProfiles(false).firstOrNull()
        val pad = source?.let {
            runCatching { JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, it.id))) }.getOrNull()
        }
        return manager.importProfile(profileJson(pad, viewWidth, viewHeight, gameAspect))
    }

    /** The pad profile [pad] (all of it) with the 28 cells added after its own elements. */
    fun profileJson(pad: JSONObject?, viewWidth: Int, viewHeight: Int, gameAspect: Float = 0f): JSONObject {
        val data = pad?.let { JSONObject(it.toString()) } ?: JSONObject().put("cursorSpeed", 1.0)
        data.put("id", 0)
        data.put("name", PROFILE_NAME)
        data.remove("template")
        val elements = data.optJSONArray("elements") ?: JSONArray()
        val cells = elementsJson(viewWidth, viewHeight, gameAspect)
        for (i in 0 until cells.length()) elements.put(cells.getJSONObject(i))
        data.put("elements", elements)
        return data
    }

    /**
     * PadGrid's slots, bottom row first, as fractions of a screen [aspect] (width over height) wide.
     * Every row ends at the right edge, so the bottom row's 4 cells sit under the right half.
     */
    fun cells(aspect: Float): List<Cell> {
        val half = CELL / 2
        val bottom = 1f - MARGIN - half * aspect
        return ROW_KEYS.flatMapIndexed { row, keys ->
            keys.mapIndexed { col, key ->
                Cell(key, x = 1f - MARGIN - half - (keys.size - 1 - col) * PITCH, y = bottom - row * ROW_PITCH * aspect)
            }
        }
    }

    /**
     * The cells as profile elements. Each is pinned to its slot on the game picture (anchorX,
     * anchorY, anchorWidth: read by ControlsProfile.loadElements, placed from the live view at
     * every load), worked out for [gameAspect] (the view's own when 0). x, y and scale are the same
     * spot for a [viewWidth] x [viewHeight] view and the editor's grid, for anything that reads the
     * profile without the anchors.
     */
    fun elementsJson(viewWidth: Int, viewHeight: Int, gameAspect: Float = 0f): JSONArray {
        val grid = Grid.of(viewWidth, viewHeight)
        val scale = CELL * grid.width / 2 / grid.squareHalf
        val viewCells = cells(grid.width.toFloat() / grid.height)
        val gameCells = if (gameAspect > 0f) cells(gameAspect) else viewCells
        val array = JSONArray()
        for ((cell, pin) in viewCells.zip(gameCells)) {
            val bindings = listOf(BindingCombo.of(cell.key), BindingCombo.none(), BindingCombo.none(), BindingCombo.none())
            array.put(
                JSONObject()
                    .put("type", "BUTTON")
                    .put("shape", "SQUARE")
                    .put("bindings", JSONArray().apply { bindings.forEach { put(it.toJsonValue()) } })
                    .put("scale", scale.toDouble())
                    .put("x", (cell.x * grid.width / grid.maxWidth).toDouble())
                    .put("y", (cell.y * grid.height / grid.maxHeight).toDouble())
                    .put("toggleSwitch", false)
                    .put("text", CELL_TEXT)
                    .put("iconId", 0)
                    .put("buttonOpacity", CELL_OPACITY.toDouble())
                    .put("anchorX", pin.x.toDouble())
                    .put("anchorY", pin.y.toDouble())
                    .put("anchorWidth", CELL.toDouble()),
            )
        }
        return array
    }
}
