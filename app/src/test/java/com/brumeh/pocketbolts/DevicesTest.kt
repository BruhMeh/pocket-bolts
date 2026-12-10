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
