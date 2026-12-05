package com.brumeh.retrosetup

import com.brumeh.retrosetup.emulators.Armsx1
import com.brumeh.retrosetup.emulators.Standalone
import com.brumeh.retrosetup.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Test

class StandaloneTest {
    @Test fun armsx1IsThePs1MainPick() {
        assertEquals(listOf(Standalone.ARMSX1, Standalone.DUCKSTATION), Standalone.forSystem("psx"))
        assertEquals(listOf("psx"), Standalone.systems)
    }

    @Test fun settingsChangeOnlyTheirLines() {
        val toml = """
            [video]
                vsync = true
                gpu_backend = "software"
                renderer = "software"
                internal_scale = 1
                pgxp = false
        """.trimIndent()
        val out = Armsx1.apply(toml, Armsx1.recommended(Tier.HIGH))
        assertEquals(
            """
            [video]
                vsync = true
                gpu_backend = "vulkan"
                renderer = "hardware"
                internal_scale = 4
                pgxp = true
            """.trimIndent(),
            out,
        )
    }
}
