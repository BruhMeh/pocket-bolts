package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.FolderPicker
import org.junit.Assert.assertEquals
import org.junit.Test

class PickerRootsTest {
    @Test fun storageRowsAreTriedFirstAndSdCardsNever() {
        // The KPA's drawer (Android 12): internal storage shows as "Pocket Advance", the SD card by its label.
        val rows = listOf(
            listOf("Recent"),
            listOf("Downloads"),
            listOf("Pocket Advance", "21.4 GB free"),
            listOf("SanDisk", "190 GB free", "Eject"),
        )
        assertEquals(listOf("Pocket Advance", "Recent", "Downloads"), FolderPicker.probeOrder(rows, skip = listOf("SanDisk")))
    }

    @Test fun withoutSizesTheDrawerOrderStays() {
        val rows = listOf(listOf("Recent"), listOf("Downloads"), listOf("Pocket Advance"), listOf("Downloads"))
        assertEquals(listOf("Recent", "Downloads", "Pocket Advance"), FolderPicker.probeOrder(rows, skip = emptyList()))
    }
}
