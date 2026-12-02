package app.gamenative.ui.screen.wow

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GpuDriverTest {
    private val root = Files.createTempDirectory("gpu-driver").toFile()
    private val drivers = File(root, "adrenotools")
    private val bundled = setOf("Turnip-V32-RP6sched")

    private fun zip(vararg files: Pair<String, String>): File {
        val zip = File(root, "driver-${System.nanoTime()}.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            files.forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
        return zip
    }

    private fun meta(name: String, library: String = "libvulkan_adreno.so") =
        """{"schemaVersion":1,"name":"$name","libraryName":"$library"}"""

    @Test
    fun flatZip_installsUnderItsName() {
        val name = GpuDriver.import(zip("meta.json" to meta("Qualcomm 842.6"), "libvulkan_adreno.so" to "lib"), drivers, bundled)
        assertEquals("Qualcomm 842.6", name)
        assertTrue(File(drivers, "Qualcomm 842.6/libvulkan_adreno.so").isFile)
        assertEquals(listOf("Qualcomm 842.6"), GpuDriver.imported(drivers, bundled))
    }

    @Test
    fun zipWithAFolder_takesTheFilesBesideMetaJson() {
        GpuDriver.import(
            zip("drv/meta.json" to meta("A8xx"), "drv/libvulkan_adreno.so" to "lib", "README.txt" to "x"),
            drivers,
            bundled,
        )
        assertTrue(File(drivers, "A8xx/libvulkan_adreno.so").isFile)
        assertFalse(File(drivers, "A8xx/README.txt").exists())
    }

    @Test
    fun sameName_replacesTheOldCopy() {
        GpuDriver.import(zip("meta.json" to meta("A8xx"), "libvulkan_adreno.so" to "old"), drivers, bundled)
        GpuDriver.import(zip("meta.json" to meta("A8xx"), "libvulkan_adreno.so" to "new"), drivers, bundled)
        assertEquals("new", File(drivers, "A8xx/libvulkan_adreno.so").readText())
    }

    @Test
    fun badZips_areRefused() {
        assertThrows(IOException::class.java) { GpuDriver.import(zip("readme.txt" to "x"), drivers, bundled) }
        assertThrows(IOException::class.java) {
            GpuDriver.import(zip("meta.json" to meta("A8xx")), drivers, bundled) // library missing
        }
        assertThrows(IOException::class.java) {
            GpuDriver.import(zip("meta.json" to meta("Turnip-V32-RP6sched"), "libvulkan_adreno.so" to "x"), drivers, bundled)
        }
        assertThrows(IOException::class.java) {
            GpuDriver.import(zip("meta.json" to meta("../evil"), "libvulkan_adreno.so" to "x"), drivers, bundled)
        }
    }
}
