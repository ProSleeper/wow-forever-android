package com.winlator.inputcontrols

import org.junit.Assert.assertEquals
import org.junit.Test

class PadColorsTest {
    @Test
    fun dpadAndFaceButtons_areRecognisedByTheirBinding() {
        assertEquals(PadColors.DPAD, PadColors.groupOf(ControlElement.Type.D_PAD, Binding.GAMEPAD_DPAD_UP))
        assertEquals(PadColors.DPAD, PadColors.groupOf(ControlElement.Type.BUTTON, Binding.GAMEPAD_DPAD_LEFT))
        assertEquals(PadColors.FACE, PadColors.groupOf(ControlElement.Type.BUTTON, Binding.GAMEPAD_BUTTON_Y))
    }

    @Test
    fun otherElements_keepTheirColours() {
        assertEquals(PadColors.NONE, PadColors.groupOf(ControlElement.Type.BUTTON, Binding.GAMEPAD_BUTTON_L2))
        assertEquals(PadColors.NONE, PadColors.groupOf(ControlElement.Type.STICK, Binding.GAMEPAD_LEFT_THUMB_UP))
        assertEquals(PadColors.NONE, PadColors.groupOf(ControlElement.Type.BUTTON, Binding.KEY_A))
        assertEquals(PadColors.NONE, PadColors.groupOf(ControlElement.Type.BUTTON, null))
    }

    @Test
    fun colour_keepsTheProfilesOpacity_unlessHighlighted() {
        val base = 0x80FFFFFF.toInt()
        assertEquals(0x80, PadColors.color(PadColors.DPAD, base, false) ushr 24)
        assertEquals(0xFF, PadColors.color(PadColors.FACE, base, true) ushr 24)
        assertEquals(0x40C4FF, PadColors.color(PadColors.DPAD, base, false) and 0xFFFFFF)
        assertEquals(0xFFA726, PadColors.color(PadColors.FACE, base, false) and 0xFFFFFF)
    }
}
