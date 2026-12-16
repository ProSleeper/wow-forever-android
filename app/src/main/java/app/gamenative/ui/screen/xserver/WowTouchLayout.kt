package app.gamenative.ui.screen.xserver

import android.content.Context
import com.winlator.container.Container
import com.winlator.core.FileUtils
import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import com.winlator.inputcontrols.ControlsProfile
import com.winlator.inputcontrols.InputControlsManager
import com.winlator.inputcontrols.RadialMenu
import org.json.JSONArray
import org.json.JSONObject

/**
 * A second on-screen layout for WoW next to the user's own virtual-pad layout.
 *
 * It keeps everything that lives on the container (shooter mode: drag on one half to move,
 * on the other half to look) and the profile's physical-controller bindings, and swaps the
 * on-screen buttons for:
 * - 28 nearly invisible square buttons at the bottom right, laid over the PadGrid addon
 *   (a separate WoW addon), which redraws WoW's gamepad HUD bars as four flat rows and binds one
 *   key to each slot. Rows, bottom to top: base bar (D-pad slots only) 1-4, LT 5-0,-,=,
 *   RT F1-F8, LT+RT [ ] ; ' , . / \ . No modifier keys: WoW's self-cast modifier is Alt.
 *   Dragging from one of them still turns the camera (button look-through).
 * - A small A/B/X/Y diamond and LB/RB for WoW's own gamepad menus, which also keeps the
 *   profile a virtual gamepad so the shooter-mode stick reaches the game.
 * - A ring button that opens the radial menu (WoW's default window keys).
 *
 * The pad layout is never changed: switching only moves the container's "profileId" between
 * the two profiles and remembers which one was the pad one.
 */
internal object WowTouchLayout {
    const val PROFILE_NAME = "WoW Touch"
    private const val PROFILE_KEY = "profileId"
    private const val TOUCH_KEY = "wowTouchProfileId"
    private const val PAD_KEY = "wowPadProfileId"
    private const val VERSION_KEY = "wowTouchLayout"

    /** Bumped when the cells change; an older touch profile is then made again. 2 = PadGrid's 4 x 8 rows. */
    const val LAYOUT_VERSION = "2"

    /** Fold7 inner screen, used only when the view has no size yet. */
    private const val FALLBACK_ASPECT = 2184f / 1968f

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

    // Same numbers as PadGrid's Core.lua, so the cells sit on its slots without moving anything by hand.
    // Square buttons are 5% of the view width at scale 1 (ControlElement: snappingSize = width / 100).
    private const val CELL_SCALE = 1.12f
    const val CELL = 0.05f * CELL_SCALE
    private const val PITCH = 0.06f
    private const val ROW_PITCH = 0.07f
    private const val COLUMNS = 8
    private const val MARGIN = 0.02f
    private const val CELL_OPACITY = 0.15f

    /** A space hides the key label, so PadGrid's spell icon underneath stays readable. */
    private const val CELL_TEXT = " "

    data class Button(
        val x: Float,
        val y: Float,
        val shape: String,
        val scale: Float,
        val bindings: List<BindingCombo>,
        val text: String = "",
        val opacity: Float? = null,
    )

    fun isActive(container: Container): Boolean {
        val touchId = container.getExtra(TOUCH_KEY, "")
        return touchId.isNotEmpty() && container.getExtra(PROFILE_KEY, "0") == touchId
    }

    /**
     * Moves the container to the other layout and returns the profile now in use, or null if the
     * touch profile could not be made (then nothing changed).
     */
    fun switch(
        context: Context,
        container: Container,
        manager: InputControlsManager,
        viewWidth: Int,
        viewHeight: Int,
    ): ControlsProfile? {
        val current = container.getExtra(PROFILE_KEY, "0")
        val next = if (isActive(container)) {
            val padId = container.getExtra(PAD_KEY, "0")
            container.putExtra(PROFILE_KEY, padId)
            manager.getProfile(padId.toIntOrNull() ?: 0) ?: manager.getProfile(0)
        } else {
            val old = container.getExtra(TOUCH_KEY, "").toIntOrNull()?.let(manager::getProfile)
            val upToDate = container.getExtra(VERSION_KEY, "") == LAYOUT_VERSION
            val touch = old?.takeIf { upToDate }
                ?: create(context, manager, current.toIntOrNull() ?: 0, viewWidth, viewHeight)?.also {
                    old?.let(manager::removeProfile)
                }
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

    private fun create(
        context: Context,
        manager: InputControlsManager,
        padId: Int,
        viewWidth: Int,
        viewHeight: Int,
    ): ControlsProfile? {
        val source = manager.getProfile(padId) ?: manager.getProfile(0) ?: manager.getProfiles(false).firstOrNull()
        val data = source?.let {
            runCatching { JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, it.id))) }.getOrNull()
        } ?: JSONObject().put("cursorSpeed", 1.0)
        val korean = context.resources.configuration.locales[0].language == "ko"
        val aspect = if (viewWidth > 0 && viewHeight > 0) viewWidth.toFloat() / viewHeight else FALLBACK_ASPECT
        data.put("id", 0)
        data.put("name", PROFILE_NAME)
        data.remove("template")
        data.put("elements", elementsJson(aspect, korean))
        data.put("radialMenus", JSONArray().put(radialMenu(korean).toJSONObject()))
        return manager.importProfile(data)
    }

    /** All buttons, positions as fractions of the view (what ControlsProfile stores). */
    fun buttons(aspect: Float, korean: Boolean): List<Button> {
        val list = ArrayList<Button>()
        val half = CELL / 2
        val bottom = 1f - MARGIN - half * aspect
        ROW_KEYS.forEachIndexed { row, keys ->
            keys.forEachIndexed { col, key ->
                list += Button(
                    x = 1f - MARGIN - half - (COLUMNS - 1 - col) * PITCH,
                    y = bottom - row * ROW_PITCH * aspect,
                    shape = "SQUARE",
                    scale = CELL_SCALE,
                    bindings = listOf(BindingCombo.of(key), BindingCombo.none(), BindingCombo.none(), BindingCombo.none()),
                    text = CELL_TEXT,
                    opacity = CELL_OPACITY,
                )
            }
        }

        // A/B/X/Y diamond and LB/RB between the move side and the bars.
        val cx = 0.44f
        val cy = 0.74f
        val d = 0.035f
        fun pad(x: Float, y: Float, binding: Binding, text: String, shape: String = "CIRCLE", scale: Float = 0.55f) =
            Button(x, y, shape, scale, listOf(BindingCombo.of(binding)), text)
        list += pad(cx, cy + d * aspect, Binding.GAMEPAD_BUTTON_A, "A")
        list += pad(cx + d, cy, Binding.GAMEPAD_BUTTON_B, "B")
        list += pad(cx - d, cy, Binding.GAMEPAD_BUTTON_X, "X")
        list += pad(cx, cy - d * aspect, Binding.GAMEPAD_BUTTON_Y, "Y")
        list += pad(cx - d, cy - 0.11f, Binding.GAMEPAD_BUTTON_L1, "LB", "RECT", 0.45f)
        list += pad(cx + d, cy - 0.11f, Binding.GAMEPAD_BUTTON_R1, "RB", "RECT", 0.45f)

        list += Button(
            x = cx,
            y = 0.92f,
            shape = "CIRCLE",
            scale = 0.7f,
            bindings = listOf(BindingCombo.of(Binding.OPEN_RADIAL_MENU)),
            text = if (korean) "링" else "Ring",
        )
        return list
    }

    fun elementsJson(aspect: Float, korean: Boolean): JSONArray {
        val array = JSONArray()
        for (button in buttons(aspect, korean)) {
            val element = JSONObject()
                .put("type", "BUTTON")
                .put("shape", button.shape)
                .put("bindings", JSONArray().apply { button.bindings.forEach { put(it.toJsonValue()) } })
                .put("scale", button.scale.toDouble())
                .put("x", button.x.toDouble())
                .put("y", button.y.toDouble())
                .put("toggleSwitch", false)
                .put("text", button.text)
                .put("iconId", 0)
            button.opacity?.let { element.put("buttonOpacity", it.toDouble()) }
            array.put(element)
        }
        return array
    }

    /** WoW's default window keys, so the ring works before any key binding is changed. */
    fun radialMenu(korean: Boolean): RadialMenu {
        fun slot(ko: String, en: String, vararg keys: Binding) =
            RadialMenu.Slot(if (korean) ko else en, BindingCombo.fromBindings(keys.toList()))
        return RadialMenu().apply {
            name = if (korean) "와우" else "WoW"
            addSlot(slot("지도", "Map", Binding.KEY_M))
            addSlot(slot("가방", "Bags", Binding.KEY_B))
            addSlot(slot("캐릭터", "Character", Binding.KEY_C))
            addSlot(slot("주문책", "Spellbook", Binding.KEY_P))
            addSlot(slot("퀘스트", "Quests", Binding.KEY_L))
            addSlot(slot("전문 기술", "Professions", Binding.KEY_K))
            addSlot(slot("수집품", "Collections", Binding.KEY_SHIFT_L, Binding.KEY_P))
            addSlot(slot("게임 메뉴", "Game menu", Binding.KEY_ESC))
        }
    }
}
