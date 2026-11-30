package com.winlator.inputcontrols

import android.content.Context

/**
 * Turns a physical controller's D-pad into a four-way one: two directions are never passed on together.
 *
 * Some D-pads (the GameSir X5 Lite's, for one) rock onto a neighbouring direction when pressed hard, so pressing down
 * also reports left or right. WoW's controller mode uses the D-pad for menus and bindings, never for diagonals, so a
 * diagonal is almost always a slip. The direction already held wins; a diagonal that arrives all at once goes to the
 * vertical one, which WoW uses more. Directions are indexed as in [GamepadState.dpad]: up, right, down, left.
 */
object FourWayDpad {
    private const val PREFS = "wow_forever"
    private const val KEY_ENABLED = "four_way_dpad"
    private const val UP = 0
    private const val DOWN = 2

    /** On unless turned off in the launcher (user request, 2026-11-30). */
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

    /** What to pass on for the directions [pressed] on the controller, given what was passed on last time ([held]). */
    @JvmStatic
    fun filter(pressed: BooleanArray, held: BooleanArray): BooleanArray {
        if (!enabled || pressed.count { it } <= 1) return pressed.copyOf()
        val kept = (0 until 4).firstOrNull { held[it] && pressed[it] }
            ?: listOf(UP, DOWN).firstOrNull { pressed[it] }
            ?: pressed.indexOfFirst { it }
        return BooleanArray(4) { it == kept }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
