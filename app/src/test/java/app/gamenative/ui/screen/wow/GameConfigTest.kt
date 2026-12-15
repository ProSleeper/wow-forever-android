package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameConfigTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun configWtf(root: File) = File(root, "${WowClientDownloader.FLAVOR_DIR}/WTF/Config.wtf")

    private fun portals(root: File) = configWtf(root).readLines().filter { it.startsWith("SET portal ") }

    private fun install(branch: String, config: String? = null): File {
        val root = tempFolder.newFolder()
        File(root, WowClientDownloader.BUILD_INFO).writeText(
            "Branch!STRING:0|Product!STRING:0\n$branch|${WowClientDownloader.TARGET_PRODUCT}\n",
        )
        config?.let { configWtf(root).apply { parentFile?.mkdirs() }.writeText(it) }
        return root
    }

    @Test
    fun noRegionPicked_newConfig_usesInstallRegion() {
        val root = install("eu")
        ensureGameConfig(root, "1920x1080", null)
        assertEquals(listOf("SET portal \"EU\""), portals(root))
    }

    @Test
    fun noRegionPicked_keepsExistingPortal() {
        val root = install("us", "SET portal \"EU\"\n")
        ensureGameConfig(root, "1920x1080", null)
        assertEquals(listOf("SET portal \"EU\""), portals(root))
    }

    @Test
    fun pickedRegion_replacesExistingPortal() {
        val root = install("us", "SET portal \"US\"\nSET gxApi \"D3D11\"\n")
        ensureGameConfig(root, "1920x1080", GameRegion.EU)
        assertEquals(listOf("SET portal \"EU\""), portals(root))
    }

    @Test
    fun resolution_alwaysMatchesContainer() {
        val root = install("us", "SET gxFullscreenResolution \"1280x720\"\nSET gxWindowedResolution \"953x720\"\n")
        ensureGameConfig(root, "1920x1080", null)
        assertEquals(
            listOf("SET gxFullscreenResolution \"1920x1080\"", "SET gxWindowedResolution \"1920x1080\""),
            configWtf(root).readLines().filter { it.contains("Resolution ") },
        )
    }

    @Test
    fun accountList_isLeftAsWoWWroteIt() {
        // The game account now goes through browser login's GAME_ACCOUNT, so Config.wtf's list is WoW's own.
        val root = install("kr", "SET accountList \"!WoW1|WoW2|\"\n")
        ensureGameConfig(root, "1920x1080", null)
        assertEquals(
            listOf("SET accountList \"!WoW1|WoW2|\""),
            configWtf(root).readLines().filter { it.startsWith("SET accountList ") },
        )
    }

    @Test
    fun typedName_thatTheHelperWouldRefuse_isRefused() {
        assertEquals("bbb", GameAccount.cleanName("  bbb "))
        assertEquals(null, GameAccount.cleanName("   "))
        assertEquals(null, GameAccount.cleanName("a|b"))
        assertEquals(null, GameAccount.cleanName("a\"b"))
        assertEquals("bbb", GameAccount.cleanName("!bbb"))
    }

    @Test
    fun browserLoginHelper_getsThePickedAccountAsOneLine() {
        assertEquals("WoW2\n", String(GameAccount.requestLine("WoW2"), Charsets.UTF_8))
        assertEquals("bbb\n", String(GameAccount.requestLine(" bbb "), Charsets.UTF_8))
        assertEquals(0, GameAccount.requestLine(null as String?).size)
        assertEquals(0, GameAccount.requestLine("a|b").size)
        assertEquals(0, GameAccount.requestLine("a".repeat(65)).size)
        assertEquals(65, GameAccount.requestLine("a".repeat(64)).size)
    }
}
