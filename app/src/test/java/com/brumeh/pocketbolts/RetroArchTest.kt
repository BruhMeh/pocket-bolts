package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroArchTest {
    @Test fun putBackSetsTheOwnerOnlyOnANewCfg() {
        val cfg = "'${RetroArch.CFG}'"
        val cmd = RetroArch.putBack("'kept'")
        val (there, missing) = cmd.removePrefix("if [ -f $cfg ]; then ").split("; else ")
        assertEquals("cp 'kept' $cfg", there)
        assertTrue(missing.startsWith("cp 'kept' $cfg && { chown "))
        assertTrue(missing.endsWith("; fi"))
    }

    @Test fun latestStablePicksHighestVersionNumerically() {
        val html = """<a href="/stable/1.9.9/">1.9.9</a><a href="/stable/1.22.2/">x</a><a href="/stable/1.22.10/">y</a>"""
        assertEquals("1.22.10", RetroArch.latestStable(html))
    }

    @Test fun coreForTierUsesAlternatives() {
        val snes = Catalog.systems.first { it.id == "snes" }
        assertEquals("bsnes", snes.coreFor(Tier.HIGH).lib)
        assertEquals("snes9x", snes.coreFor(Tier.LOW).lib)
        val nes = Catalog.systems.first { it.id == "nes" }
        assertEquals("fceumm", nes.coreFor(Tier.LOW).lib)
        assertEquals("mesen", nes.coreFor(Tier.HIGH).lib)
    }
}
