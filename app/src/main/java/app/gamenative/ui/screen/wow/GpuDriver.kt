package app.gamenative.ui.screen.wow

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import org.json.JSONObject

/**
 * Lets the player import a graphics driver zip and launch with it instead of the launcher's own Turnip build.
 *
 * Added so drivers we can't ship can still be tried (user request, 2026-12-02): Qualcomm's own Adreno drivers
 * (842.x, extracted from other devices and not ours to redistribute) and newer Turnip builds. A driver zip is an
 * AdrenoTools package: a meta.json naming the driver and its library, next to the library itself. It goes into the
 * same folder as the bundled drivers, where the container's "Wrapper" driver loads it by that name.
 * Takes effect on the next launch; "Default" goes back to the launcher's driver.
 */
internal object GpuDriver {
    private const val PREFS = "wow_forever"
    private const val KEY_SELECTED = "gpu_driver"
    private const val META = "meta.json"

    fun driversDir(context: Context) = File(context.filesDir, "contents/adrenotools")

    /** Imported drivers, i.e. installed ones other than the launcher's own [bundled] drivers. */
    fun imported(context: Context, bundled: Set<String>): List<String> = imported(driversDir(context), bundled)

    internal fun imported(dir: File, bundled: Set<String>): List<String> =
        dir.listFiles { f -> f.isDirectory && File(f, META).isFile && f.name !in bundled && f.name != "tmp" }
            ?.map { it.name }?.sorted().orEmpty()

    /** The driver to launch with: the imported one picked in the launcher if it is still there, else [default]. */
    fun selected(context: Context, default: String, bundled: Set<String>): String =
        prefs(context).getString(KEY_SELECTED, null)?.takeIf { it in imported(context, bundled) } ?: default

    /** Picks an imported driver, or the launcher's own with null. */
    fun select(context: Context, driver: String?) {
        prefs(context).edit().putString(KEY_SELECTED, driver).apply()
    }

    /**
     * Installs the driver in [zip] into [dir] and returns its name. The files are taken from wherever meta.json sits
     * in the zip, by file name only, so a zip with the files in a folder works too. A driver of the same name is
     * replaced, except the launcher's own.
     */
    internal fun import(zip: File, dir: File, bundled: Set<String>): String {
        ZipFile(zip).use { archive ->
            val entries = archive.entries().toList().filterNot { it.isDirectory }
            val meta = entries.firstOrNull { it.name.substringAfterLast('/') == META }
                ?: throw IOException("Not a driver zip: no $META in it")
            val folder = meta.name.substringBeforeLast('/', "")
            val files = entries.filter { it.name.substringBeforeLast('/', "") == folder }
            val json = JSONObject(archive.getInputStream(meta).bufferedReader().readText())
            val name = json.optString("name").trim()
            if (name.isEmpty() || name.contains('/') || name.contains('\\') || name.startsWith(".")) {
                throw IOException("The driver's $META has no usable name")
            }
            if (name in bundled) throw IOException("\"$name\" is the launcher's own driver")
            val library = json.optString("libraryName").trim()
            if (library.isEmpty() || files.none { it.name.substringAfterLast('/') == library }) {
                throw IOException("The driver's library ($library) isn't in the zip")
            }

            dir.mkdirs()
            val staging = File(dir, ".import-$name").apply { deleteRecursively(); mkdirs() }
            try {
                files.forEach { entry ->
                    val out = File(staging, entry.name.substringAfterLast('/'))
                    archive.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
                val target = File(dir, name)
                target.deleteRecursively()
                if (!staging.renameTo(target)) throw IOException("Couldn't install the driver")
            } finally {
                staging.deleteRecursively()
            }
            return name
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
