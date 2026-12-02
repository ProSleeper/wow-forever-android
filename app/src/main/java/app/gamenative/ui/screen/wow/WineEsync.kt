package app.gamenative.ui.screen.wow

import android.content.Context

/**
 * "Wine sync: esync": lets the player try Wine's eventfd synchronisation.
 *
 * With esync off, every wait between the game's threads goes through wineserver, which costs CPU time. The original
 * launcher sets WINEESYNC=0 and doesn't say why (GameNative itself defaults to 1), so this stays off unless turned on
 * in the launcher (user request, 2026-12-02). It only helps where the CPU, not the GPU, holds the frame rate back,
 * e.g. in crowded cities. Takes effect on the next launch.
 */
internal object WineEsync {
    private const val PREFS = "wow_forever"
    private const val KEY_ENABLED = "wine_esync"

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun envValue(on: Boolean): String = if (on) "1" else "0"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
