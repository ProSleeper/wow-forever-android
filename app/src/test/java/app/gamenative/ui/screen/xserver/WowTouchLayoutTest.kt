package app.gamenative.ui.screen.xserver

import com.winlator.inputcontrols.Binding
import com.winlator.inputcontrols.BindingCombo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WowTouchLayoutTest {
    private val fold7 = 2184f / 1968f
    private val cellHalf = 0.05f * 1.4f / 2

    private fun cells(aspect: Float = fold7) =
        WowTouchLayout.buttons(aspect, korean = true).filter { it.shape == "SQUARE" }

    @Test
    fun barCells_areTwoBarsOfTwelve_onTheLookSide_andInsideTheScreen() {
        for (aspect in listOf(fold7, 16f / 9f, 20f / 9f)) {
            val cells = cells(aspect)
            assertEquals(24, cells.size)
            for (cell in cells) {
                assertTrue("left edge ${cell.x - cellHalf} must be past the move/look split", cell.x - cellHalf > 0.5f)
                assertTrue(cell.x + cellHalf <= 1f)
                assertTrue("top ${cell.y - cellHalf * aspect} on aspect $aspect", cell.y - cellHalf * aspect >= 0f)
                assertTrue(cell.y + cellHalf * aspect <= 1f)
            }
        }
    }

    @Test
    fun barCells_doNotOverlap() {
        val cells = cells()
        for (i in cells.indices) for (j in i + 1 until cells.size) {
            val a = cells[i]
            val b = cells[j]
            val apartX = kotlin.math.abs(a.x - b.x) >= cellHalf * 2
            val apartY = kotlin.math.abs(a.y - b.y) >= cellHalf * 2 * fold7
            assertTrue("cells $i and $j overlap", apartX || apartY)
        }
    }

    @Test
    fun bar1SendsNumberRow_bar2SendsAltNumberRow() {
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "MINUS", "EQUAL")
        val cells = cells()
        val bar2 = cells.take(12).map { it.bindings[0] }
        val bar1 = cells.drop(12).map { it.bindings[0] }
        keys.forEachIndexed { i, key ->
            assertEquals(BindingCombo.of(Binding.valueOf("KEY_$key")), bar1[i])
            assertEquals(BindingCombo.fromBindings(listOf(Binding.KEY_ALT_L, Binding.valueOf("KEY_$key"))), bar2[i])
        }
        // Bar 1 is the lower one.
        assertTrue(cells.drop(12).minOf { it.y } > cells.take(12).maxOf { it.y })
    }

    @Test
    fun savedElements_keepTheAltCombo_andStayAVirtualGamepad() {
        val elements = WowTouchLayout.elementsJson(fold7, korean = false)
        assertEquals(WowTouchLayout.buttons(fold7, false).size, elements.length())

        val firstBar2 = BindingCombo.fromJsonValue(elements.getJSONObject(0).getJSONArray("bindings").get(0))
        assertEquals(BindingCombo.fromBindings(listOf(Binding.KEY_ALT_L, Binding.KEY_1)), firstBar2)

        // ControlsProfile.loadElements marks the profile a virtual gamepad only if some element's
        // bindings are all gamepad bindings; without that the shooter-mode stick never reaches WoW.
        val anyGamepadOnly = (0 until elements.length()).any { i ->
            val bindings = elements.getJSONObject(i).getJSONArray("bindings")
            (0 until bindings.length()).all { BindingCombo.fromJsonValue(bindings.get(it)).isGamepadOnly }
        }
        assertTrue(anyGamepadOnly)
        assertEquals(0.15, elements.getJSONObject(0).getDouble("buttonOpacity"), 0.001)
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
