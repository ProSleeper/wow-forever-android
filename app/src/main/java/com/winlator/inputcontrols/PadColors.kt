package com.winlator.inputcontrols

import android.content.Context

/**
 * Colours the on-screen controller's D-pad and face buttons apart, so the two sets are told apart at a glance: in WoW's
 * controller mode holding LT or RT brings up one action bar for the D-pad and one for A/B/X/Y, and which is which is
 * easy to mix up. The D-pad is sky blue and A/B/X/Y orange; while LT or RT is held both are drawn bolder and fully
 * opaque. A button being pressed keeps its usual pressed colour.
 *
 * Elements are recognised by what they're bound to, so it works for any profile and any layout. Off in the launcher
 * puts every button back to the profile's own colours (user request, 2026-12-04).
 */
object PadColors {
    private const val PREFS = "wow_forever"
    private const val KEY_ENABLED = "pad_colors"

    const val NONE = 0
    const val DPAD = 1
    const val FACE = 2

    private const val DPAD_RGB = 0x40C4FF
    private const val FACE_RGB = 0xFFA726

    /** How much bolder the outline is while LT or RT is held. */
    const val HIGHLIGHT_STROKE = 2f

    @JvmStatic
    @Volatile
    var enabled = true
        private set

    @JvmStatic
    fun load(context: Context) {
        enabled = prefs(context).getBoolean(KEY_ENABLED, true)
    }

    @JvmStatic
    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    /** Which set an element bound to [primary] (its first binding) of [type] belongs to: [NONE], [DPAD] or [FACE]. */
    @JvmStatic
    fun groupOf(type: ControlElement.Type, primary: Binding?): Int {
        if (!enabled || primary == null) return NONE
        return when {
            (type == ControlElement.Type.D_PAD || type == ControlElement.Type.BUTTON) && primary.isDpad() -> DPAD
            type == ControlElement.Type.BUTTON && primary.isFaceButton() -> FACE
            else -> NONE
        }
    }

    /** The colour of a set, with the alpha of [base] (the profile's opacity), or fully opaque when [highlighted]. */
    @JvmStatic
    fun color(group: Int, base: Int, highlighted: Boolean): Int {
        val rgb = if (group == DPAD) DPAD_RGB else FACE_RGB
        val alpha = if (highlighted) 0xFF else base ushr 24
        return (alpha shl 24) or rgb
    }

    private fun Binding.isDpad() =
        this == Binding.GAMEPAD_DPAD_UP || this == Binding.GAMEPAD_DPAD_RIGHT ||
            this == Binding.GAMEPAD_DPAD_DOWN || this == Binding.GAMEPAD_DPAD_LEFT

    private fun Binding.isFaceButton() =
        this == Binding.GAMEPAD_BUTTON_A || this == Binding.GAMEPAD_BUTTON_B ||
            this == Binding.GAMEPAD_BUTTON_X || this == Binding.GAMEPAD_BUTTON_Y

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
