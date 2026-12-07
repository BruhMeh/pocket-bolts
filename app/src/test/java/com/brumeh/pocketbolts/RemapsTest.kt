package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.Remaps
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemapsTest {
    @Test fun dpadDrivesTheLeftStickWithoutOne() {
        val files = Remaps.files(leftStick = false, Tier.LOW)
        // Every installed N64 core: a frontend may launch either.
        assertEquals(setOf("Mupen64Plus-Next/n64.rmp", "ParaLLEl N64/n64.rmp", "PPSSPP/psp.rmp"), files.keys)
        val v = RetroArchCfg.parse(files.values.first()!!)
        // RARCH_ANALOG_LEFT_Y_MINUS = 19, LEFT_X_PLUS = 16
        assertEquals("19", v["input_player1_btn_up"])
        assertEquals("16", v["input_player1_btn_right"])
    }

    @Test fun withAStickOurRemapsGo() {
        Remaps.files(leftStick = true, Tier.HIGH).values.forEach { assertNull(it) }
    }
}
