package app.gamenative.ui.screen.xserver

import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WowTouchLayoutTest {
    private val fold7 = 2184 to 1968
    private val screens = listOf(fold7, 2400 to 1080, 2340 to 1080, 1920 to 1200)

    /** A cell as the editor draws it: ControlsProfile.loadElements + ControlElement.computeBoundingBox. */
    private data class Drawn(val key: BindingCombo, val x: Int, val y: Int, val half: Int, val json: JSONObject)

    private fun drawn(screen: Pair<Int, Int> = fold7): List<Drawn> {
        val grid = WowTouchLayout.Grid.of(screen.first, screen.second)
        val elements = WowTouchLayout.elementsJson(screen.first, screen.second)
        return (0 until elements.length()).map { i ->
            val e = elements.getJSONObject(i)
            Drawn(
                key = BindingCombo.fromJsonValue(e.getJSONArray("bindings").get(0)),
                x = (e.getDouble("x") * grid.maxWidth).toInt(),
                y = (e.getDouble("y") * grid.maxHeight).toInt(),
                half = (grid.squareHalf * e.getDouble("scale").toFloat()).toInt(),
                json = e,
            )
        }
    }

    private fun drawnFor(key: Binding) = drawn().single { it.key == BindingCombo.of(key) }

    @Test
    fun fold7Grid_roundsTheHeightDown_likeTheEditor() {
        val grid = WowTouchLayout.Grid.of(2184, 1968)
        assertEquals(21, grid.snap)
        assertEquals(2184, grid.maxWidth)
        assertEquals(1953, grid.maxHeight)
        assertEquals(52, grid.squareHalf)
        // No size yet: the Fold7 inner screen.
        assertEquals(grid, WowTouchLayout.Grid.of(0, 0))
    }

    @Test
    fun cells_landOnPadGridsTable_toThePixel_onTheFold7() {
        // Centers from PadGrid's docs/DEVELOPMENT.md section 4 (Fold7 inner screen), as screen fractions.
        val expected = mapOf(
            Binding.KEY_1 to (0.7720f to 0.9489f),
            Binding.KEY_4 to (0.9520f to 0.9489f),
            Binding.KEY_5 to (0.5320f to 0.8712f),
            Binding.KEY_9 to (0.7720f to 0.8712f),
            Binding.KEY_EQUAL to (0.9520f to 0.8712f),
            Binding.KEY_F1 to (0.5320f to 0.7936f),
            Binding.KEY_F8 to (0.9520f to 0.7936f),
            Binding.KEY_BRACKET_LEFT to (0.5320f to 0.7159f),
            Binding.KEY_BACKSLASH to (0.9520f to 0.7159f),
        )
        for ((key, center) in expected) {
            val cell = drawnFor(key)
            // The table has 4 decimals: 0.00005 x 2184 px is about 0.1 px, plus 1 px for the editor's int.
            assertEquals("x of $key", center.first * 2184, cell.x.toFloat(), 1.5f)
            assertEquals("y of $key", center.second * 1968, cell.y.toFloat(), 1.5f)
        }
        // 0.056 x 2184 = 122.3 px wide, the same as PadGrid's slot (was 116 px before the scale fix).
        assertEquals(0.056f * 2184 / 2, drawnFor(Binding.KEY_1).half.toFloat(), 1f)
        // Bottom edge 0.98 of the screen, like PadGrid (it was about 14 px higher before version 3).
        val bottom = drawnFor(Binding.KEY_1).let { it.y + it.half }
        assertEquals(0.98f * 1968, bottom.toFloat(), 1.5f)
    }

    @Test
    fun cells_areTwentyEight_onTheLookSide_insideTheScreen_andApart() {
        for ((w, h) in screens) {
            val cells = drawn(w to h)
            assertEquals(28, cells.size)
            for (c in cells) {
                assertTrue("left edge ${c.x - c.half} on ${w}x$h must be past the move/look split", c.x - c.half > w / 2)
                assertTrue(c.x + c.half <= w)
                assertTrue(c.y - c.half >= 0)
                assertTrue(c.y + c.half <= h)
            }
            for (i in cells.indices) for (j in i + 1 until cells.size) {
                val a = cells[i]
                val b = cells[j]
                val apart = kotlin.math.abs(a.x - b.x) >= a.half * 2 || kotlin.math.abs(a.y - b.y) >= a.half * 2
                assertTrue("cells $i and $j overlap on ${w}x$h", apart)
            }
        }
    }

    @Test
    fun rows_sendPadGridsKeys_withoutModifiers() {
        val keys = drawn().map { it.key }
        assertEquals(WowTouchLayout.ROW_KEYS.flatten().map { BindingCombo.of(it) }, keys)
        assertEquals(listOf(4, 8, 8, 8), WowTouchLayout.ROW_KEYS.map { it.size })
        // Alt is WoW's self-cast modifier, so no cell may hold it (or any other modifier).
        val modifiers = setOf(Binding.KEY_ALT_L, Binding.KEY_ALT_R, Binding.KEY_SHIFT_L, Binding.KEY_SHIFT_R, Binding.KEY_CTRL_L, Binding.KEY_CTRL_R)
        assertFalse(drawn().any { cell -> modifiers.any { cell.key.contains(it) } })
        // Base row is the lowest, LT+RT the highest.
        assertTrue(drawnFor(Binding.KEY_1).y > drawnFor(Binding.KEY_5).y)
        assertTrue(drawnFor(Binding.KEY_F1).y > drawnFor(Binding.KEY_BRACKET_LEFT).y)
    }

    @Test
    fun cells_hideTheKeyLabel() {
        for (cell in drawn()) {
            assertEquals("SQUARE", cell.json.getString("shape"))
            assertEquals(0.15, cell.json.getDouble("buttonOpacity"), 0.001)
            // A blank label: ControlElement draws the key name when the text is empty, which would cover the icon.
            assertEquals(" ", cell.json.getString("text"))
        }
    }

    @Test
    fun touchProfile_keepsEveryPadButtonAndSetting_andAddsTheCells() {
        val stick = JSONObject().put("type", "STICK").put("x", 0.2).put("y", 0.7).put("scale", 1.3)
            .put("bindings", JSONArray().put("GAMEPAD_LEFT_THUMB_UP"))
        val a = JSONObject().put("type", "BUTTON").put("shape", "CIRCLE").put("x", 0.8).put("y", 0.6).put("scale", 1.0)
            .put("bindings", JSONArray().put("GAMEPAD_BUTTON_A")).put("text", "A")
        val radial = JSONObject().put("name", "mine")
        val pad = JSONObject()
            .put("id", 3).put("name", "My pad").put("template", true).put("cursorSpeed", 1.7)
            .put("elements", JSONArray().put(stick).put(a))
            .put("radialMenus", JSONArray().put(radial))
            .put("controllers", JSONArray().put(JSONObject().put("id", "pad1")))

        val touch = WowTouchLayout.profileJson(pad, 2184, 1968)

        assertEquals(WowTouchLayout.PROFILE_NAME, touch.getString("name"))
        assertEquals(0, touch.getInt("id"))
        assertFalse(touch.has("template"))
        assertEquals(1.7, touch.getDouble("cursorSpeed"), 0.0)
        assertEquals("mine", touch.getJSONArray("radialMenus").getJSONObject(0).getString("name"))
        assertEquals("pad1", touch.getJSONArray("controllers").getJSONObject(0).getString("id"))

        val elements = touch.getJSONArray("elements")
        assertEquals(2 + 28, elements.length())
        // The pad's own buttons first, exactly where and as big as they were.
        assertEquals(stick.toString(), elements.getJSONObject(0).toString())
        assertEquals(a.toString(), elements.getJSONObject(1).toString())
        // No extra A/B/X/Y, LB/RB or ring buttons any more.
        val texts = (2 until elements.length()).map { elements.getJSONObject(it).getString("text") }.toSet()
        assertEquals(setOf(" "), texts)

        // The pad profile itself is not changed.
        assertEquals(2, pad.getJSONArray("elements").length())
        assertEquals("My pad", pad.getString("name"))
    }

    @Test
    fun touchProfile_withoutAPad_isJustTheCells() {
        val touch = WowTouchLayout.profileJson(null, 2184, 1968)
        assertEquals(28, touch.getJSONArray("elements").length())
        assertEquals(1.0, touch.getDouble("cursorSpeed"), 0.0)
    }

    @Test
    fun anchors_useTheGameScreensShape_notTheViews() {
        // Made in a view that looked 2163 x 1932: the anchors still follow the game (X screen) shape.
        val elements = WowTouchLayout.elementsJson(2163, 1932, gameAspect = 1012f / 912f)
        val bottomLeft = elements.getJSONObject(0)
        assertEquals(0.7720, bottomLeft.getDouble("anchorX"), 0.0006)
        assertEquals(0.9489, bottomLeft.getDouble("anchorY"), 0.0006)
        val topLeft = elements.getJSONObject(20)
        assertEquals(BindingCombo.of(Binding.KEY_BRACKET_LEFT), BindingCombo.fromJsonValue(topLeft.getJSONArray("bindings").get(0)))
        assertEquals(0.7159, topLeft.getDouble("anchorY"), 0.0006)
        assertEquals(0.056, topLeft.getDouble("anchorWidth"), 0.0001)
    }

    @Test
    fun aspectOf_readsAScreenSize() {
        assertEquals(1012f / 912f, WowTouchLayout.aspectOf("1012x912"), 0.0001f)
        assertEquals(0f, WowTouchLayout.aspectOf("bad"), 0f)
        assertEquals(0f, WowTouchLayout.aspectOf(null), 0f)
        assertEquals(0f, WowTouchLayout.aspectOf("0x900"), 0f)
    }
}
