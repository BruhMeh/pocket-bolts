package com.brumeh.retrosetup

import com.brumeh.retrosetup.device.DeviceTier
import com.brumeh.retrosetup.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceTierTest {
    @Test fun knownHandhelds() {
        assertEquals(Tier.HIGH, DeviceTier.of(listOf("SG8275", "kalama")))   // Pocket S / DMG / ACE
        assertEquals(Tier.MID, DeviceTier.of(listOf("", "kona", "kona")))    // Pocket MICRO 2
        assertEquals(Tier.MID, DeviceTier.of(listOf("MT6893")))              // Pocket AIR
        assertEquals(Tier.LOW, DeviceTier.of(listOf("MT6785", "mt6785")))    // Konkr Pocket Advance
        assertEquals(Tier.LOW, DeviceTier.of(listOf("MT8781")))              // Micro Classic
    }

    @Test fun shortNamesDoNotMatchInsideOthers() {
        // "sun" (SM8750) must not match a board merely containing those letters.
        assertEquals(Tier.LOW, DeviceTier.of(listOf("sunrise_board")))
    }
}
