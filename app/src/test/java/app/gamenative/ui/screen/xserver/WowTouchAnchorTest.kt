package app.gamenative.ui.screen.xserver

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.winlator.core.FileUtils
import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import com.winlator.inputcontrols.ControlElement
import com.winlator.inputcontrols.ControlsProfile
import com.winlator.widget.InputControlsView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The WoW touch cells as the real editor classes load them: pinned to PadGrid's slots on the game
 * picture whatever size the controls view has when the profile loads (the Fold7 showed them about
 * 14 px high and 11-17 px left, as if loaded in a 2163 x 1932 view).
 */
@RunWith(RobolectricTestRunner::class)
class WowTouchAnchorTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun view(width: Int, height: Int) = InputControlsView(context).apply {
        measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, width, height)
    }

    /** Writes [json] as profile [id] and loads its elements into [icView], like the game screen does. */
    private fun load(json: JSONObject, id: Int, icView: InputControlsView): List<ControlElement> {
        val file = ControlsProfile.getProfileFile(context, id)
        file.parentFile?.mkdirs()
        FileUtils.writeString(file, json.put("id", id).toString())
        val profile = ControlsProfile(context, id)
        profile.loadElements(icView)
        return profile.elements
    }

    private fun cell(elements: List<ControlElement>, key: Binding) =
        elements.single { it.getBindingComboAt(0) == BindingCombo.of(key) }

    // Centers from PadGrid's docs/DEVELOPMENT.md section 4 (Fold7, game aspect 2184 / 1968); bottom row on the right since layout 5.
    private val table = mapOf(
        Binding.KEY_1 to (0.7720f to 0.9489f),
        Binding.KEY_4 to (0.9520f to 0.9489f),
        Binding.KEY_9 to (0.7720f to 0.8712f),
        Binding.KEY_F8 to (0.9520f to 0.7936f),
        Binding.KEY_BRACKET_LEFT to (0.5320f to 0.7159f),
        Binding.KEY_BACKSLASH to (0.9520f to 0.7159f),
    )

    @Test
    fun cells_landOnPadGridsSlots_whateverSizeTheViewHadWhenTheProfileWasMade() {
        val gameAspect = 2184f / 1968f
        // Made while the view looked smaller (or before it had a size), loaded at the real size.
        for ((madeWidth, madeHeight) in listOf(2184 to 1968, 2163 to 1932, 0 to 0)) {
            val json = WowTouchLayout.profileJson(null, madeWidth, madeHeight, gameAspect)
            val icView = view(2184, 1968)
            val elements = load(json, 9001, icView)
            assertEquals(28, elements.size)
            for ((key, center) in table) {
                val c = cell(elements, key)
                assertEquals("x of $key (made at ${madeWidth}x$madeHeight)", center.first * 2184, c.x.toFloat(), 1.5f)
                assertEquals("y of $key (made at ${madeWidth}x$madeHeight)", center.second * 1968, c.y.toFloat(), 1.5f)
            }
            // The editor's own grid: int(21 x 2.5) = 52 px at scale 1; 0.056 x 2184 = 122.3 px wide.
            val box = cell(elements, Binding.KEY_1).boundingBox
            assertEquals(122f, box.width().toFloat(), 1f)
            assertEquals(0.98f * 1968, box.bottom.toFloat(), 1.5f)
        }
    }

    @Test
    fun cells_followTheView_whenItLoadsAtAnotherSize() {
        // Whatever size the view has when it loads, the cells sit on the same fractions of it.
        val json = WowTouchLayout.profileJson(null, 2184, 1968, 2184f / 1968f)
        val small = load(json, 9002, view(2163, 1932))
        val key1 = cell(small, Binding.KEY_1)
        assertEquals(0.7720f * 2163, key1.x.toFloat(), 1.5f)
        assertEquals(0.9489f * 1932, key1.y.toFloat(), 1.5f)
    }

    @Test
    fun padButtons_keepTheirSavedSpot_andHaveNoAnchor() {
        val a = JSONObject().put("type", "BUTTON").put("shape", "CIRCLE").put("x", 0.8).put("y", 0.6).put("scale", 1.0)
            .put("bindings", JSONArray().put(BindingCombo.of(Binding.GAMEPAD_BUTTON_A).toJsonValue()))
            .put("toggleSwitch", false).put("text", "A").put("iconId", 0)
        val pad = JSONObject().put("name", "pad").put("elements", JSONArray().put(a))
        val icView = view(2184, 1968)
        val elements = load(WowTouchLayout.profileJson(pad, 2184, 1968), 9003, icView)
        val button = elements.first()
        assertFalse(button.hasAnchor())
        assertEquals((0.8 * icView.maxWidth).toInt(), button.x.toInt())
        assertEquals((0.6 * icView.maxHeight).toInt(), button.y.toInt())
    }

    @Test
    fun savingInTheEditor_keepsTheAnchor_untilTheCellIsMovedByHand() {
        val icView = view(2184, 1968)
        val elements = load(WowTouchLayout.profileJson(null, 2184, 1968), 9004, icView)
        val c = cell(elements, Binding.KEY_5)
        val saved = c.toJSONObject()
        assertEquals(0.532, saved.getDouble("anchorX"), 0.001)
        assertTrue(saved.has("anchorY"))
        assertEquals(0.056, saved.getDouble("anchorWidth"), 0.0001)

        // A scale set in the element editor wins over the anchored width; the spot stays pinned.
        c.setScale(1.5f)
        assertFalse(c.toJSONObject().has("anchorWidth"))
        assertTrue(c.toJSONObject().has("anchorX"))

        c.clearAnchor()
        assertFalse(c.hasAnchor())
        assertFalse(c.toJSONObject().has("anchorX"))
    }

    @Test
    fun gameFrame_isTheWholeView_withoutAGameView() {
        val frame = view(2184, 1968).gameFrame
        assertEquals(0f, frame.left)
        assertEquals(0f, frame.top)
        assertEquals(2184f, frame.right)
        assertEquals(1968f, frame.bottom)
    }

    @Test
    fun uiReset_onThePad_putsTheShippedDefaultBack_andLeavesTheTouchLayout() {
        val manager = com.winlator.inputcontrols.InputControlsManager(context).apply { getProfiles(false) }
        val shipped = JSONObject(context.assets.open(WowTouchLayout.DEFAULT_PAD_ASSET).bufferedReader().use { it.readText() })

        // The user's pad layout: a copy of the default with a button deleted and one moved.
        val mine = JSONObject(shipped.toString()).put("name", "WoW Forever - Controls")
        val elements = mine.getJSONArray("elements")
        elements.remove(0)
        elements.getJSONObject(0).put("x", 0.1).put("y", 0.1)
        mine.put("radialMenus", JSONArray().put(JSONObject().put("name", "mine")))
        val pad = manager.importProfile(mine)!!

        val container = com.winlator.container.Container("test").apply {
            rootDir = java.io.File(context.cacheDir, "container-test").apply { mkdirs() }
            putExtra("profileId", pad.id.toString())
        }

        val reset = WowTouchLayout.resetPad(context, container, manager)!!
        assertEquals(pad.id, reset.id)
        val saved = JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, pad.id)))
        assertEquals("WoW Forever - Controls", saved.getString("name"))
        assertEquals(pad.id, saved.getInt("id"))
        assertEquals(shipped.getJSONArray("elements").toString(), saved.getJSONArray("elements").toString())
        assertFalse(saved.has("radialMenus"))
        // The pad stays the layout in use.
        assertEquals(pad.id.toString(), container.getExtra("profileId", ""))
        assertFalse(WowTouchLayout.isActive(container))
        val icView = view(2184, 1968)
        reset.loadElements(icView)
        assertEquals(shipped.getJSONArray("elements").length(), reset.elements.size)
    }

    @Test
    fun uiReset_onThePad_doesNothing_whileThePcStyleUiIsOn() {
        val manager = com.winlator.inputcontrols.InputControlsManager(context).apply { getProfiles(false) }
        val pad = manager.importProfile(JSONObject().put("id", 0).put("name", "pad").put("elements", JSONArray()))!!
        val container = com.winlator.container.Container("test2").apply {
            rootDir = java.io.File(context.cacheDir, "container-test2").apply { mkdirs() }
            putExtra("profileId", pad.id.toString())
        }
        assertTrue(WowTouchLayout.switch(context, container, manager, 2184, 1968) != null)
        assertTrue(WowTouchLayout.isActive(container))
        // While the touch layout is on, "UI reset" means the touch layout, never the pad.
        assertEquals(null, WowTouchLayout.resetPad(context, container, manager))
        assertEquals(0, JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, pad.id))).getJSONArray("elements").length())
    }

    @Test
    fun defaultPadJson_keepsIdAndName_only() {
        val asset = JSONObject().put("id", 0).put("name", "Physical Controller Default").put("template", true).put("cursorSpeed", 1)
        val json = WowTouchLayout.defaultPadJson(asset, 7, "WoW Forever - Controls")
        assertEquals(7, json.getInt("id"))
        assertEquals("WoW Forever - Controls", json.getString("name"))
        assertFalse(json.has("template"))
        assertEquals(0, asset.getInt("id"))
    }

    // --- 28-cell reset --------------------------------------------------------------------------------------

    /** A pad with a D-pad the player placed and a square button of their own on key 1 (not a cell: it has a label). */
    private fun playersPad(): JSONObject {
        val dpad = JSONObject().put("type", "D_PAD").put("shape", "CIRCLE").put("x", 0.123).put("y", 0.456).put("scale", 1.3)
            .put("toggleSwitch", false).put("text", "").put("iconId", 0)
            .put("bindings", JSONArray().apply {
                listOf(Binding.GAMEPAD_DPAD_UP, Binding.GAMEPAD_DPAD_RIGHT, Binding.GAMEPAD_DPAD_DOWN, Binding.GAMEPAD_DPAD_LEFT)
                    .forEach { put(BindingCombo.of(it).toJsonValue()) }
            })
        val own = JSONObject().put("type", "BUTTON").put("shape", "SQUARE").put("text", "1").put("x", 0.3).put("y", 0.3)
            .put("scale", 1.0).put("toggleSwitch", false).put("iconId", 0)
            .put("bindings", JSONArray().apply {
                put(BindingCombo.of(Binding.KEY_1).toJsonValue())
                repeat(3) { put(BindingCombo.none().toJsonValue()) }
            })
        return JSONObject().put("id", 0).put("name", "pad").put("cursorSpeed", 1.0).put("elements", JSONArray().put(dpad).put(own))
    }

    @Test
    fun withFreshCells_remakesOnlyTheCells_andKeepsThePlayersButtonsWhereTheyAre() {
        val gameAspect = 2184f / 1968f
        val touch = WowTouchLayout.profileJson(playersPad(), 2184, 1968, gameAspect)
        val elements = touch.getJSONArray("elements")
        assertEquals(30, elements.length())
        // The player moves the D-pad (kept), drags a cell off its slot (loses its pin) and deletes another.
        elements.getJSONObject(0).put("x", 0.2).put("y", 0.6)
        val moved = elements.getJSONObject(2)
        moved.put("x", moved.getDouble("x") - 0.004)
        moved.remove("anchorX")
        moved.remove("anchorY")
        elements.remove(5)

        val fresh = WowTouchLayout.withFreshCells(touch, 2184, 1968, gameAspect)
        val out = fresh.getJSONArray("elements")
        assertEquals(30, out.length())
        assertEquals(0.2, out.getJSONObject(0).getDouble("x"), 1e-9)
        assertEquals(0.6, out.getJSONObject(0).getDouble("y"), 1e-9)
        assertEquals(1.3, out.getJSONObject(0).getDouble("scale"), 1e-9)
        assertEquals("1", out.getJSONObject(1).getString("text"))
        val expected = WowTouchLayout.elementsJson(2184, 1968, gameAspect)
        for (i in 0 until 28) assertEquals(expected.getJSONObject(i).toString(), out.getJSONObject(2 + i).toString())
        // Everything else in the profile stays as well.
        assertEquals(touch.getString("name"), fresh.getString("name"))
    }

    @Test
    fun isCell_onlyForTheBlankSquaresOnTheCellKeys() {
        val cells = WowTouchLayout.elementsJson(2184, 1968)
        for (i in 0 until cells.length()) assertTrue(WowTouchLayout.isCell(cells.getJSONObject(i)))
        val pad = playersPad().getJSONArray("elements")
        assertFalse(WowTouchLayout.isCell(pad.getJSONObject(0)))
        assertFalse(WowTouchLayout.isCell(pad.getJSONObject(1)))
        val blankOnA = JSONObject(cells.getJSONObject(0).toString())
            .put("bindings", JSONArray().put(BindingCombo.of(Binding.GAMEPAD_BUTTON_A).toJsonValue()))
        assertFalse(WowTouchLayout.isCell(blankOnA))
    }

    @Test
    fun resetCells_rewritesTheTouchProfile_cellsPinnedAgain_padButtonsKept() {
        val manager = com.winlator.inputcontrols.InputControlsManager(context).apply { getProfiles(false) }
        val pad = manager.importProfile(playersPad())!!
        val container = com.winlator.container.Container("cells").apply {
            rootDir = java.io.File(context.cacheDir, "container-cells").apply { mkdirs() }
            putExtra("profileId", pad.id.toString())
        }
        val gameAspect = 2184f / 1968f
        val touch = WowTouchLayout.switch(context, container, manager, 2184, 1968, gameAspect)!!
        val file = ControlsProfile.getProfileFile(context, touch.id)
        // In the PC-style UI the player moves the D-pad and drags the "1" cell away.
        val json = JSONObject(FileUtils.readString(file))
        val elements = json.getJSONArray("elements")
        elements.getJSONObject(0).put("x", 0.25)
        elements.getJSONObject(2).put("x", 0.1).remove("anchorX")
        FileUtils.writeString(file, json.toString())

        val again = WowTouchLayout.resetCells(context, container, manager, 2184, 1968, gameAspect)!!
        assertEquals(touch.id, again.id)
        assertTrue(WowTouchLayout.isActive(container))
        val icView = view(2184, 1968)
        again.loadElements(icView)
        assertEquals(30, again.elements.size)
        val saved = JSONObject(FileUtils.readString(file)).getJSONArray("elements")
        assertEquals(0.25, saved.getJSONObject(0).getDouble("x"), 1e-9)
        val one = again.elements.single { it.getBindingComboAt(0) == BindingCombo.of(Binding.KEY_1) && it.text == " " }
        assertEquals(0.7720f * 2184, one.x.toFloat(), 1.5f)
        assertEquals(0.9489f * 1968, one.y.toFloat(), 1.5f)
        // The pad layout itself is untouched.
        assertEquals(0.123, JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, pad.id)))
            .getJSONArray("elements").getJSONObject(0).getDouble("x"), 1e-9)
    }

    @Test
    fun resetCells_withoutATouchLayout_doesNothing() {
        val manager = com.winlator.inputcontrols.InputControlsManager(context).apply { getProfiles(false) }
        val container = com.winlator.container.Container("nocells").apply {
            rootDir = java.io.File(context.cacheDir, "container-nocells").apply { mkdirs() }
        }
        assertEquals(null, WowTouchLayout.resetCells(context, container, manager, 2184, 1968))
    }

    // --- layout 5: bottom row on the right; older layouts get only their cells made again ---------------------

    @Test
    fun anOlderTouchLayout_getsNewCells_butKeepsThePlayersButtons() {
        val manager = com.winlator.inputcontrols.InputControlsManager(context).apply { getProfiles(false) }
        val pad = manager.importProfile(playersPad())!!
        val container = com.winlator.container.Container("upgrade").apply {
            rootDir = java.io.File(context.cacheDir, "container-upgrade").apply { mkdirs() }
            putExtra("profileId", pad.id.toString())
        }
        val gameAspect = 2184f / 1968f
        val touch = WowTouchLayout.switch(context, container, manager, 2184, 1968, gameAspect)!!
        val file = ControlsProfile.getProfileFile(context, touch.id)
        // As layout 4 left it: the player moved the D-pad, the "1" cell sat on the left.
        val json = JSONObject(FileUtils.readString(file))
        json.getJSONArray("elements").getJSONObject(0).put("x", 0.25)
        json.getJSONArray("elements").getJSONObject(2).put("anchorX", 0.532)
        FileUtils.writeString(file, json.toString())
        container.putExtra("wowTouchLayout", "4")

        WowTouchLayout.upgradeIfOld(context, container, manager, gameAspect)
        val saved = JSONObject(FileUtils.readString(file)).getJSONArray("elements")
        assertEquals(30, saved.length())
        assertEquals(0.25, saved.getJSONObject(0).getDouble("x"), 1e-9)
        val one = (0 until saved.length()).map { saved.getJSONObject(it) }
            .single { WowTouchLayout.isCell(it) && BindingCombo.fromJsonValue(it.getJSONArray("bindings").get(0)) == BindingCombo.of(Binding.KEY_1) }
        assertEquals(0.772, one.getDouble("anchorX"), 0.001)
        assertEquals(WowTouchLayout.LAYOUT_VERSION, container.getExtra("wowTouchLayout", ""))

        // Switching to the pad and back on an old version also keeps them.
        WowTouchLayout.switch(context, container, manager, 2184, 1968, gameAspect)
        container.putExtra("wowTouchLayout", "4")
        val back = WowTouchLayout.switch(context, container, manager, 2184, 1968, gameAspect)!!
        assertEquals(touch.id, back.id)
        assertEquals(0.25, JSONObject(FileUtils.readString(file)).getJSONArray("elements").getJSONObject(0).getDouble("x"), 1e-9)
    }

    // --- radial menu drag pad ----------------------------------------------------------------------------------

    /** The PC-style UI in a 2184 x 1968 view with the player's pad, a START button and a touchpad. */
    private fun touchView(): Pair<InputControlsView, ControlsProfile> {
        val icView = view(2184, 1968)
        icView.setTouchpadView(io.mockk.mockk<com.winlator.widget.TouchpadView>(relaxed = true))
        val padJson = playersPad()
        val start = JSONObject().put("type", "BUTTON").put("shape", "ROUND_RECT").put("x", 0.539).put("y", 0.911)
            .put("scale", 1.0).put("toggleSwitch", false).put("text", "").put("iconId", 15)
            .put("bindings", JSONArray().apply {
                put(BindingCombo.of(Binding.GAMEPAD_BUTTON_START).toJsonValue())
                repeat(3) { put(BindingCombo.none().toJsonValue()) }
            })
        // The right stick and R3 where the shipped pad has them: in the middle of the cells.
        val stick = JSONObject().put("type", "STICK").put("shape", "CIRCLE").put("x", 0.784).put("y", 0.733)
            .put("scale", 1.0).put("toggleSwitch", false).put("text", "").put("iconId", 0)
            .put("bindings", JSONArray().apply {
                listOf(Binding.GAMEPAD_RIGHT_THUMB_UP, Binding.GAMEPAD_RIGHT_THUMB_RIGHT, Binding.GAMEPAD_RIGHT_THUMB_DOWN, Binding.GAMEPAD_RIGHT_THUMB_LEFT)
                    .forEach { put(BindingCombo.of(it).toJsonValue()) }
            })
        padJson.getJSONArray("elements").put(start).put(stick)
        val json = WowTouchLayout.profileJson(padJson, 2184, 1968, 2184f / 1968f)
        val file = ControlsProfile.getProfileFile(context, 9100)
        file.parentFile?.mkdirs()
        FileUtils.writeString(file, json.put("id", 9100).toString())
        val profile = ControlsProfile(context, 9100)
        icView.setProfile(profile)
        profile.loadElements(icView)
        return icView to profile
    }

    private fun touch(view: InputControlsView, action: Int, x: Float, y: Float) {
        val event = android.view.MotionEvent.obtain(0L, 0L, action, x, y, 0)
        view.onTouchEvent(event)
        event.recycle()
    }

    @Test
    fun start_putsThePadOverTheCells_aDragIsTheRightStick_andLettingGoHidesIt() {
        val (icView, profile) = touchView()
        val pad = icView.radialStickPad
        assertFalse(pad.shown)
        icView.handleInputEvent(Binding.GAMEPAD_BUTTON_START, true)
        icView.handleInputEvent(Binding.GAMEPAD_BUTTON_START, false)
        assertTrue(pad.shown)
        // Over the 28 cells: left edge of the 8-cell rows, bottom of the bottom row.
        assertEquals((0.532f - 0.028f) * 2184, pad.region.left, 3f)
        assertEquals(0.98f * 1968, pad.region.bottom, 3f)

        val x = 0.70f * 2184
        val y = 0.85f * 1968
        touch(icView, android.view.MotionEvent.ACTION_DOWN, x, y)
        assertTrue(pad.owns(0))
        touch(icView, android.view.MotionEvent.ACTION_MOVE, x + 300f, y)
        assertEquals(1f, profile.gamepadState.thumbRX, 0.01f)
        assertEquals(0f, profile.gamepadState.thumbRY, 0.01f)
        touch(icView, android.view.MotionEvent.ACTION_UP, x + 300f, y)
        assertEquals(0f, profile.gamepadState.thumbRX, 0.001f)
        assertFalse(pad.shown)
    }

    @Test
    fun b_hidesThePad_andOtherButtonsUnderItStillWork() {
        val (icView, _) = touchView()
        val pad = icView.radialStickPad
        icView.handleInputEvent(Binding.GAMEPAD_BUTTON_START, true)
        assertTrue(pad.shown)
        // START itself sits inside the cells' bounds (under the LT row's left half): not taken.
        touch(icView, android.view.MotionEvent.ACTION_DOWN, 0.539f * icView.maxWidth, 0.911f * icView.maxHeight)
        assertFalse(pad.owns(0))
        touch(icView, android.view.MotionEvent.ACTION_UP, 0.539f * icView.maxWidth, 0.911f * icView.maxHeight)
        assertTrue(pad.shown)
        icView.handleInputEvent(Binding.GAMEPAD_BUTTON_B, true)
        assertFalse(pad.shown)
    }

    @Test
    fun withoutCells_startShowsNothing() {
        val icView = view(2184, 1968)
        val file = ControlsProfile.getProfileFile(context, 9101)
        file.parentFile?.mkdirs()
        FileUtils.writeString(file, playersPad().put("id", 9101).toString())
        val profile = ControlsProfile(context, 9101)
        icView.setProfile(profile)
        profile.loadElements(icView)
        icView.handleInputEvent(Binding.GAMEPAD_BUTTON_START, true)
        assertFalse(icView.radialStickPad.shown)
    }

    @Test
    fun thePad_liesOverTheRightStick_inTheMiddleOfTheCells() {
        val (icView, profile) = touchView()
        val pad = icView.radialStickPad
        icView.handleInputEvent(Binding.GAMEPAD_BUTTON_START, true)
        val x = 0.784f * icView.maxWidth
        val y = 0.733f * icView.maxHeight
        touch(icView, android.view.MotionEvent.ACTION_DOWN, x, y)
        assertTrue(pad.owns(0))
        touch(icView, android.view.MotionEvent.ACTION_MOVE, x, y - 300f)
        assertEquals(0f, profile.gamepadState.thumbRX, 0.01f)
        assertEquals(-1f, profile.gamepadState.thumbRY, 0.01f)
        touch(icView, android.view.MotionEvent.ACTION_UP, x, y - 300f)
        assertEquals(0f, profile.gamepadState.thumbRY, 0.001f)
        assertFalse(pad.shown)
    }
}
