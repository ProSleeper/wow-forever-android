package app.gamenative.ui.screen.wow

import android.content.Context

/**
 * "GPU: Fast (test)": lets Adreno 8xx devices try the GPU's own tiled rendering (GMEM).
 *
 * The launcher starts Adreno 8xx devices with TU_DEBUG=sysmem, which makes the Turnip driver draw straight into
 * main memory instead of the GPU's fast on-chip tile memory. That was the safe choice when the 8xx driver was new,
 * but it costs GPU time, and on a Fold7 the GPU, not the CPU, is what runs out in the field (user's HUD, 2026-12-02).
 * Turning this on drops the sysmem override so the driver picks per pass again. It may glitch the screen, so it
 * stays off unless turned on in the launcher. Takes effect on the next launch.
 */
internal object GpuTiling {
    private const val PREFS = "wow_forever"
    private const val KEY_ENABLED = "gpu_tiling"
    private const val SYSMEM = "sysmem"

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    /** Whether the launcher holds this GPU to sysmem, i.e. whether the switch means anything here. */
    fun appliesTo(tuDebug: String): Boolean = flags(tuDebug).contains(SYSMEM)

    /** The TU_DEBUG flags to launch with: [base] without the sysmem override while tiling is on. */
    fun tuDebug(base: String, tiling: Boolean): String =
        if (!tiling) base else flags(base).filter { it != SYSMEM }.joinToString(",")

    private fun flags(tuDebug: String) = tuDebug.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
