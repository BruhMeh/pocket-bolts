package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.GpuDrivers
import com.brumeh.pocketbolts.emulators.Standalone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GpuDriversTest {
    private val table = GpuDrivers.parse(File("src/main/assets/gpu_drivers.json").readText())
    private fun key(soc: List<String>, renderer: String?) = table.match(soc, renderer)?.key

    @Test fun chipNamesComeBeforeTheRenderer() {
        // The G3x Gen 2's GL renderer says Adreno 740; its chip name decides.
        assertEquals("adreno-a32", key(listOf("SG8275", "kalama", "ayaneo"), "Adreno (TM) 740"))
        // A real Adreno 740 (SM8550): no entry, so no picks rather than the A32's.
        assertNull(key(listOf("SM8550", "kalama"), "Adreno (TM) 740"))
        // The MICRO 2's firmware says only "kona".
        assertEquals("adreno-650", key(listOf("kona", "kona"), null))
        assertEquals("adreno-750", key(listOf("SM8650"), "Adreno (TM) 750"))
        // Android 11 MediaTek: no SOC_MODEL, the hardware prop names the chip.
        assertEquals("mali-g76", key(listOf("k85v1_64", "mt6785"), null))
    }

    @Test fun unknownChipsFallBackToTheRenderer() {
        assertEquals("adreno-650", key(listOf("somephone"), "Adreno (TM) 650"))
        assertEquals("mali-g57", key(listOf("k6789"), "Mali-G57 MC2"))
        // Short chip names match only whole: a Pixel's "sunfish" is not the SM8750 ("sun").
        assertNull(key(listOf("sunfish", "sm7150"), "Adreno (TM) 618"))
        assertNull(key(emptyList(), null))
    }

    @Test fun picksFollowTheApprovedRules() {
        val known = Standalone.entries.map { it.name }.toSet()
        assertTrue(table.emulators.keys.all { it in known })
        assertTrue(table.noDownload.all { it in known })
        val blobs = listOf("k11mch1", "stevenmxz", "gamehub", "kimchi", "qualcomm")
        for (g in table.gpus) {
            assertTrue("${g.key}: picks only for emulators with a download", g.picks.keys.all { it in table.emulators })
            // Eden's picks are not measured; ARMSX1's list has neither of these drivers.
            for (e in listOf("EDEN", "ARMSX1")) assertTrue("${g.key}: $e", g.picks.containsKey(e) && g.picks[e] == null)
            for (e in listOf("ARMSX2", "ARMSX3")) assertTrue("${g.key}: $e", g.picks[e] != null)
            assertEquals(g.key, if (g.key.startsWith("mali")) "malisx2" else "Turnip", g.family)
            g.picks.values.filterNotNull().forEach { p -> assertTrue("${g.key}: $p", blobs.none { p.contains(it, ignoreCase = true) }) }
        }
        assertEquals(listOf("adreno-a32", "adreno-650", "adreno-730", "adreno-750", "adreno-830", "mali-g76", "mali-g57", "mali-g52", "mali-g77"), table.gpus.map { it.key })
    }

    @Test fun theVulkanLineNamesTheDriverSection() {
        // Both hide it unless their Graphics API is Vulkan.
        for (e in listOf("ARMSX2", "ARMSX3")) {
            val meta = table.emulators.getValue(e)
            assertEquals(e, "backend.gpuDriver.label", meta.section.key)
            assertEquals(e, "backend.graphicsApi.label", meta.api?.key)
        }
        assertNull(table.emulators.getValue("EDEN").api)
    }

    @Test fun theTileNamesADriverOnlyWhenAnInstalledEmulatorHasOne() {
        for (g in table.gpus) {
            assertTrue(g.key, !g.hasPick(listOf("ARMSX1", "EDEN", "PPSSPP")))
            assertTrue(g.key, !g.hasPick(emptyList()))
            assertTrue(g.key, g.hasPick(listOf("ARMSX1", "ARMSX2")))
        }
    }

    @Test fun readsEdensDriverFromItsConfig() {
        assertEquals("", GpuDrivers.edenDriver("[GpuDriver]\ndriver_path\\default=true\ndriver_path=\n"))
        assertEquals("turnip_T30", GpuDrivers.edenDriver("driver_path\\default=false\ndriver_path=/storage/emulated/0/Android/data/dev.eden.eden_emulator/files/gpu_drivers/turnip_T30.zip"))
        assertEquals("Turnip T19", GpuDrivers.edenDriver("driver_path = \"/x/gpu_drivers/Turnip T19.zip\""))
        assertNull(GpuDrivers.edenDriver("[Renderer]\nbackend=1\n"))
    }
}
