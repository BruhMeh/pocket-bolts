package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.device.DeviceCatalog
import com.brumeh.pocketbolts.device.DeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class DevicesTest {
    private val catalog = DeviceCatalog.parse(File("src/main/assets/devices.json").readText())

    @Test fun kpaAndAirMiniByFirmware() {
        val kpa = catalog.find(DeviceInfo("GT78_VN", "GT78-VN", "GT78-VN", "BW03_V1.2"))
        assertEquals("konkr_pocket_advance", kpa?.id)
        assertEquals("the KPA has no analog sticks", 0, kpa?.sticks)
        assertEquals("pocket_air_mini", catalog.find(DeviceInfo("GT78_VN", "GT78-VN", "GT78-VN", "MP40AY2-1.0"))?.id)
    }

    @Test fun pocketSAndUnknown() {
        assertEquals(2, catalog.find(DeviceInfo("Pocket S", "PocketS", "AYANEO_PocketS", "x"))?.sticks)
        assertNull(catalog.find(DeviceInfo("Pixel", "panther", "panther", "x")))
    }

    @Test fun pocketS2AndS2ProAreToldApart() {
        // Each name alone, too: device and product must both tell them apart.
        listOf("PocketS2" to "AYANEO_PocketS2", "PocketS2" to "x", "x" to "AYANEO_PocketS2").forEach { (device, product) ->
            assertEquals("pocket_s2", catalog.find(DeviceInfo("Pocket S2", device, product, "01.00_20250805_private_user"))?.id)
        }
        listOf("PocketS2Pro" to "AYANEO_PocketS2_Pro", "PocketS2Pro" to "x", "x" to "AYANEO_PocketS2_Pro").forEach { (device, product) ->
            assertEquals("pocket_s2_pro", catalog.find(DeviceInfo("Pocket S2 Pro", device, product, "x"))?.id)
        }
        val s2 = catalog.profiles.single { it.id == "pocket_s2" }
        assertTrue(s2.landscape)
        assertNull("no source gives its stick count", s2.sticks)
    }

    @Test fun pocketMicroIsNotTakenForItsSiblings() {
        assertEquals("pocket_micro", catalog.find(DeviceInfo("Pocket Micro", "Pocket_Micro", "Pocket_Micro", "x"))?.id)
        assertEquals("pocket_micro_classic", catalog.find(DeviceInfo("Pocket Micro Classic", "Pocket_Micro_Classic", "Pocket_Micro_Classic", "x"))?.id)
        assertEquals("pocket_micro2", catalog.find(DeviceInfo("AYANEO Pocket MICRO 2", "kona", "kona", "x"))?.id)
        val micro = catalog.profiles.single { it.id == "pocket_micro" }
        assertEquals(2, micro.sticks)
        assertTrue(micro.landscape)
    }

    @Test fun sidewaysBodiesOpenInLandscape() {
        fun landscape(id: String) = catalog.profiles.single { it.id == id }.landscape
        listOf("pocket_micro2", "pocket_micro_classic", "pocket_s", "pocket_ds", "konkr_pocket_advance").forEach { assertTrue(it, landscape(it)) }
        listOf("pocket_vert", "pocket_dmg", "konkr_pocket_block").forEach { assertFalse(it, landscape(it)) }
    }

    @Test fun settingsFileNamesTheKnownDeviceElseTheBuildValues() {
        val pam = catalog.find(DeviceInfo("GT78_VN", "GT78-VN", "GT78-VN", "MP40AY2-1.0"))
        assertEquals("AYANEO Pocket Air Mini", com.brumeh.pocketbolts.backup.Backup.deviceName(pam, "ARBOR", "GT78_VN"))
        assertEquals("ARBOR GT78_VN", com.brumeh.pocketbolts.backup.Backup.deviceName(null, "ARBOR", "GT78_VN"))
    }
}
