package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.Backup
import com.brumeh.pocketbolts.controls.Pad
import com.brumeh.pocketbolts.retroarch.PadReservation
import com.brumeh.pocketbolts.retroarch.PadReservation.DEVICE
import com.brumeh.pocketbolts.retroarch.PadReservation.TYPE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Player 1's reservation for the built-in pad, written with the profile. */
class PadReservationTest {
    private val ayaneo = Pad(7, "AYANEO Controller", 0x4001, 0x0428, true, true)
    private val xboxMode = Pad(7, "Microsoft X-Box 360 pad", 0x045e, 0x028e, true, true)
    private val external = Pad(9, "8BitDo Ultimate", 0x2dc8, 0x3106, true, true)
    private val externalXbox = Pad(9, "Microsoft X-Box 360 pad", 0x045e, 0x028e, true, true)

    @Test fun theBuiltInPadOnAKnownHandheld() {
        assertEquals(ayaneo, PadReservation.builtIn(true, listOf(ayaneo)))
        // An external pad beside it: the AYANEO one is still the built-in one.
        assertEquals(ayaneo, PadReservation.builtIn(true, listOf(external, ayaneo)))
        assertEquals(ayaneo, PadReservation.builtIn(true, listOf(externalXbox, ayaneo)))
        // Xbox mode (and the KPA's pad): only when it is the one pad there.
        assertEquals(xboxMode, PadReservation.builtIn(true, listOf(xboxMode)))
    }

    @Test fun noBuiltInPadOrNotSureWhichWritesNothing() {
        // Not a handheld Bolts knows.
        assertNull(PadReservation.builtIn(false, listOf(ayaneo)))
        assertNull(PadReservation.builtIn(true, emptyList()))
        // Only an external pad.
        assertNull(PadReservation.builtIn(true, listOf(external)))
        // Xbox mode with another pad beside it: which one is built in can't be told.
        assertNull(PadReservation.builtIn(true, listOf(xboxMode, external)))
        assertNull(PadReservation.builtIn(true, listOf(xboxMode, externalXbox)))
        // Two pads named AYANEO: not sure either.
        assertNull(PadReservation.builtIn(true, listOf(ayaneo, ayaneo.copy(id = 8))))
        assertEquals(emptyMap<String, String>(), PadReservation.values(null, emptyMap(), emptyMap()))
    }

    @Test fun firstSetupReservesItPreferred() {
        assertEquals(mapOf(TYPE to "1", DEVICE to "4001:0428 AYANEO Controller"), PadReservation.values(ayaneo, emptyMap(), emptyMap()))
        // RetroArch's own defaults are nobody's reservation.
        assertEquals(mapOf(TYPE to "1", DEVICE to "4001:0428 AYANEO Controller"), PadReservation.values(ayaneo, mapOf(TYPE to "0", DEVICE to ""), emptyMap()))
    }

    @Test fun thePersonsOwnReservationStays() {
        for (cfg in listOf(mapOf(TYPE to "2", DEVICE to "4001:0428 AYANEO Controller"), mapOf(TYPE to "1", DEVICE to "2dc8:3106 8BitDo Ultimate"), mapOf(TYPE to "0", DEVICE to "2dc8:3106 8BitDo Ultimate"), mapOf(TYPE to "2"))) {
            assertEquals("$cfg", emptyMap<String, String>(), PadReservation.values(ayaneo, cfg, emptyMap()))
            // Bolts wrote another value before: the one there now is the person's.
            assertEquals("$cfg", emptyMap<String, String>(), PadReservation.values(ayaneo, cfg, mapOf(TYPE to "1", DEVICE to "045e:028e Microsoft X-Box 360 pad")))
        }
    }

    @Test fun boltsOwnReservationFollowsTheModeInUse() {
        val ours = mapOf(TYPE to "1", DEVICE to "4001:0428 AYANEO Controller")
        assertEquals(mapOf(TYPE to "1", DEVICE to "045e:028e Microsoft X-Box 360 pad"), PadReservation.values(xboxMode, ours, ours))
        // A second Apply: the same values, nothing changes.
        assertEquals(ours, PadReservation.values(ayaneo, ours, ours))
    }

    @Test fun aBackupNeverCarriesIt() {
        val cfg = "$TYPE = \"1\"\n$DEVICE = \"4001:0428 AYANEO Controller\"\nvideo_driver = \"vulkan\"\n"
        assertEquals("video_driver = \"vulkan\"\n", Backup.exportCfg(cfg, signIns = true))
        assertEquals(mapOf("video_driver" to "vulkan"), Backup.importValues(cfg, com.brumeh.pocketbolts.backup.Section.entries.toSet(), null))
    }
}
