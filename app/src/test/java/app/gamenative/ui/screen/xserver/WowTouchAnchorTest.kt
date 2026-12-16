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

    // Centers from PadGrid's docs/DEVELOPMENT.md section 4 (Fold7, game aspect 2184 / 1968).
    private val table = mapOf(
        Binding.KEY_1 to (0.5320f to 0.9489f),
        Binding.KEY_4 to (0.7120f to 0.9489f),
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
        assertEquals(0.5320f * 2163, key1.x.toFloat(), 1.5f)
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
    fun cells_areOneGroup_thatSurvivesSaving_andOlderCellsJoinIt() {
        val icView = view(2184, 1968)
        val json = WowTouchLayout.profileJson(null, 2184, 1968)
        val elements = load(json, 9005, icView)
        assertTrue(elements.all { it.group == WowTouchLayout.CELL_GROUP })
        assertEquals(WowTouchLayout.CELL_GROUP, elements.first().toJSONObject().getString("group"))

        // Version 4 cells were saved before groups: the anchor alone marks them.
        val cells = json.getJSONArray("elements")
        for (i in 0 until cells.length()) cells.getJSONObject(i).remove("group")
        assertTrue(load(json, 9006, icView).all { it.group == WowTouchLayout.CELL_GROUP })

        // A pad button (no anchor, no group) is never in the group.
        val a = JSONObject().put("type", "BUTTON").put("shape", "CIRCLE").put("x", 0.8).put("y", 0.6).put("scale", 1.0)
            .put("bindings", JSONArray().put(BindingCombo.of(Binding.GAMEPAD_BUTTON_A).toJsonValue()))
            .put("toggleSwitch", false).put("text", "A").put("iconId", 0)
        val withPad = load(WowTouchLayout.profileJson(JSONObject().put("elements", JSONArray().put(a)), 2184, 1968), 9007, icView)
        assertEquals(null, withPad.first().group)
        assertFalse(withPad.first().toJSONObject().has("group"))
    }

    @Test
    fun groupHidden_isRememberedByTheView() {
        val icView = view(2184, 1968)
        assertFalse(icView.isGroupHidden(WowTouchLayout.CELL_GROUP))
        icView.setGroupHidden(WowTouchLayout.CELL_GROUP, true)
        assertTrue(icView.isGroupHidden(WowTouchLayout.CELL_GROUP))
        icView.setGroupHidden(WowTouchLayout.CELL_GROUP, false)
        assertFalse(icView.isGroupHidden(WowTouchLayout.CELL_GROUP))
    }
}
