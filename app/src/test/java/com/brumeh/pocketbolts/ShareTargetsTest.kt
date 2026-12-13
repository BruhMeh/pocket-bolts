package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.device.DeviceReport
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareTargetsTest {
    private val bluetooth = "com.android.bluetooth" to "com.android.bluetooth.opp.BluetoothOppLauncherActivity"
    private val nearby = "com.google.android.gms" to "com.google.android.gms.nearby.sharing.send.SendActivity"
    private val via = "mark.via.gp" to "mark.via.Shell"

    @Test fun nearbyIsNotAListTarget() {
        // Micro Classic: Bluetooth and Nearby; the sheet shows Nearby as its Quick Share button and opens Bluetooth by itself.
        assertEquals(1, DeviceReport.listTargets(listOf(bluetooth, nearby)))
        // Pocket S: Bluetooth, Nearby and Via; the sheet lets the user choose.
        assertEquals(2, DeviceReport.listTargets(listOf(bluetooth, nearby, via)))
        assertEquals(0, DeviceReport.listTargets(listOf(nearby)))
        assertEquals(0, DeviceReport.listTargets(emptyList()))
        // Another Google Play services activity still counts.
        assertEquals(1, DeviceReport.listTargets(listOf("com.google.android.gms" to "com.google.android.gms.drive.Upload")))
    }
}
