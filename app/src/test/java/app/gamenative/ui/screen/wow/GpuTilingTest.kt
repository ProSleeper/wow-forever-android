package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuTilingTest {
    @Test
    fun tilingOn_dropsOnlyTheSysmemOverride() {
        assertEquals("noconform", GpuTiling.tuDebug("noconform,sysmem", tiling = true))
    }

    @Test
    fun tilingOff_keepsTheFlagsAsTheyAre() {
        assertEquals("noconform,sysmem", GpuTiling.tuDebug("noconform,sysmem", tiling = false))
    }

    @Test
    fun tilingOn_withoutSysmem_changesNothing() {
        assertEquals("noconform", GpuTiling.tuDebug("noconform", tiling = true))
    }

    @Test
    fun appliesOnlyWhereTheLauncherForcesSysmem() {
        assertTrue(GpuTiling.appliesTo("noconform,sysmem"))
        assertFalse(GpuTiling.appliesTo("noconform"))
    }
}
