package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.device.DeviceTier
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceTierTest {
    @Test fun knownHandhelds() {
        assertEquals(Tier.HIGH, DeviceTier.of(listOf("SG8275", "kalama")))   // Pocket S / DMG / ACE
        assertEquals(Tier.MID, DeviceTier.of(listOf("", "kona", "kona")))    // Pocket MICRO 2
        assertEquals(Tier.MID, DeviceTier.of(listOf("MT6893")))              // Pocket AIR
        assertEquals(Tier.LOW, DeviceTier.of(listOf("MT6785", "mt6785")))    // Konkr Pocket Advance
        assertEquals(Tier.LOW, DeviceTier.of(listOf("MT8781")))              // Micro Classic
        assertEquals(Tier.LOW, DeviceTier.of(listOf("MT8781", "mt6789", "Pocket_Micro"))) // Pocket Micro (same G99)
    }

    @Test fun chipsAddedToTheTable() {
        assertEquals(Tier.MID, DeviceTier.of(listOf("msmnile")))           // SD 855
        assertEquals(Tier.MID, DeviceTier.of(listOf("SM8475", "cape")))    // 8+ Gen 1
        assertEquals(Tier.HIGH, DeviceTier.of(listOf("SM8635", "cliffs"))) // 8s Gen 3
        assertEquals(Tier.HIGH, DeviceTier.of(listOf("MT6985")))           // Dimensity 9200
        assertEquals(Tier.MAX, DeviceTier.of(listOf("MT6993")))            // Dimensity 9500
    }

    @Test fun newestChipsAreMax() {
        assertEquals(Tier.MAX, DeviceTier.of(listOf("SM8650", "pineapple"))) // Pocket S2 Pro
        assertEquals(Tier.MAX, DeviceTier.of(listOf("sun")))                 // 8 Elite (Konkr Pocket FIT Elite)
        assertEquals(Tier.MAX, DeviceTier.of(listOf("MT6991")))
        // Standalone emulators read MAX as HIGH until they get values of their own.
        assertEquals(Tier.HIGH, Tier.MAX.standalone)
        assertEquals(Tier.MID, Tier.MID.standalone)
    }

    @Test fun shortNamesDoNotMatchInsideOthers() {
        // "sun" (SM8750) must not match a board merely containing those letters.
        assertEquals(Tier.LOW, DeviceTier.of(listOf("sunrise_board")))
    }
}
