package app.gamenative.ui.screen.xserver

import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WowTouchLayoutTest {
    private val fold7 = 2184f / 1968f
    private val cellHalf = WowTouchLayout.CELL / 2

    private fun cells(aspect: Float = fold7) =
        WowTouchLayout.buttons(aspect, korean = true).filter { it.shape == "SQUARE" }

    private fun cellFor(key: Binding, aspect: Float = fold7) = cells(aspect).single { it.bindings[0] == BindingCombo.of(key) }

    @Test
    fun cells_arePadGridsTwentyEightSlots_onTheLookSide_andInsideTheScreen() {
        for (aspect in listOf(fold7, 16f / 9f, 20f / 9f)) {
            val cells = cells(aspect)
            assertEquals(28, cells.size)
            for (cell in cells) {
                assertTrue("left edge ${cell.x - cellHalf} must be past the move/look split", cell.x - cellHalf > 0.5f)
                assertTrue(cell.x + cellHalf <= 1f)
                assertTrue("top ${cell.y - cellHalf * aspect} on aspect $aspect", cell.y - cellHalf * aspect >= 0f)
                assertTrue(cell.y + cellHalf * aspect <= 1f)
            }
        }
    }

    @Test
    fun cells_matchPadGridsTable_onTheFold7() {
        // Centers from PadGrid's docs/DEVELOPMENT.md section 4 (Fold7 inner screen).
        val expected = mapOf(
            Binding.KEY_1 to (0.5320f to 0.9489f),
            Binding.KEY_4 to (0.7120f to 0.9489f),
            Binding.KEY_5 to (0.5320f to 0.8712f),
            Binding.KEY_9 to (0.7720f to 0.8712f),
            Binding.KEY_EQUAL to (0.9520f to 0.8712f),
            Binding.KEY_F1 to (0.5320f to 0.7936f),
            Binding.KEY_F8 to (0.9520f to 0.7936f),
            Binding.KEY_BRACKET_LEFT to (0.5320f to 0.7159f),
            Binding.KEY_BACKSLASH to (0.9520f to 0.7159f),
        )
        for ((key, center) in expected) {
            val cell = cellFor(key)
            assertEquals("x of $key", center.first, cell.x, 0.0006f)
            assertEquals("y of $key", center.second, cell.y, 0.0006f)
        }
        assertEquals(0.056f, WowTouchLayout.CELL, 0.0001f)
    }

    @Test
    fun rows_sendPadGridsKeys_withoutModifiers() {
        val keys = cells().map { it.bindings[0] }
        assertEquals(WowTouchLayout.ROW_KEYS.flatten().map { BindingCombo.of(it) }, keys)
        assertEquals(listOf(4, 8, 8, 8), WowTouchLayout.ROW_KEYS.map { it.size })
        // Alt is WoW's self-cast modifier, so no cell may hold it (or any other modifier).
        val modifiers = setOf(Binding.KEY_ALT_L, Binding.KEY_ALT_R, Binding.KEY_SHIFT_L, Binding.KEY_SHIFT_R, Binding.KEY_CTRL_L, Binding.KEY_CTRL_R)
        assertFalse(cells().any { cell -> modifiers.any { cell.bindings[0].contains(it) } })
        // Base row is the lowest, LT+RT the highest.
        assertTrue(cellFor(Binding.KEY_1).y > cellFor(Binding.KEY_5).y)
        assertTrue(cellFor(Binding.KEY_F1).y > cellFor(Binding.KEY_BRACKET_LEFT).y)
    }

    @Test
    fun cells_doNotOverlap_eachOther_orThePadButtons() {
        val all = WowTouchLayout.buttons(fold7, korean = true)
        val cells = all.filter { it.shape == "SQUARE" }
        for (i in cells.indices) for (j in i + 1 until cells.size) {
            val a = cells[i]
            val b = cells[j]
            val apartX = kotlin.math.abs(a.x - b.x) >= cellHalf * 2
            val apartY = kotlin.math.abs(a.y - b.y) >= cellHalf * 2 * fold7
            assertTrue("cells $i and $j overlap", apartX || apartY)
        }
        val leftmostCellEdge = cells.minOf { it.x } - cellHalf
        for (other in all.filter { it.shape != "SQUARE" }) {
            // CIRCLE half-width is 3 snaps, RECT 4 snaps; a snap is 1% of the width.
            val halfWidth = (if (other.shape == "RECT") 0.04f else 0.03f) * other.scale
            assertTrue("${other.text} reaches the cells", other.x + halfWidth < leftmostCellEdge)
        }
    }

    @Test
    fun savedElements_hideTheKeyLabel_andStayAVirtualGamepad() {
        val elements = WowTouchLayout.elementsJson(fold7, korean = false)
        assertEquals(WowTouchLayout.buttons(fold7, false).size, elements.length())

        val first = elements.getJSONObject(0)
        assertEquals(BindingCombo.of(Binding.KEY_1), BindingCombo.fromJsonValue(first.getJSONArray("bindings").get(0)))
        assertEquals(0.15, first.getDouble("buttonOpacity"), 0.001)
        // A blank label: ControlElement draws the key name when the text is empty, which would cover the icon.
        assertEquals(" ", first.getString("text"))

        // ControlsProfile.loadElements marks the profile a virtual gamepad only if some element's
        // bindings are all gamepad bindings; without that the shooter-mode stick never reaches WoW.
        val anyGamepadOnly = (0 until elements.length()).any { i ->
            val bindings = elements.getJSONObject(i).getJSONArray("bindings")
            (0 until bindings.length()).all { BindingCombo.fromJsonValue(bindings.get(it)).isGamepadOnly }
        }
        assertTrue(anyGamepadOnly)
    }

    @Test
    fun ringButton_opensTheRadialMenu_whichUsesWoWDefaultKeys() {
        val ring = WowTouchLayout.buttons(fold7, korean = true).single { it.bindings[0].contains(Binding.OPEN_RADIAL_MENU) }
        assertEquals("링", ring.text)

        val menu = WowTouchLayout.radialMenu(korean = true)
        assertEquals(8, menu.slots.size)
        assertEquals("지도", menu.slots[0].label)
        assertEquals(BindingCombo.fromBindings(listOf(Binding.KEY_SHIFT_L, Binding.KEY_P)), menu.slots[6].bindingCombo)
        assertEquals("Map", WowTouchLayout.radialMenu(korean = false).slots[0].label)
    }
}
