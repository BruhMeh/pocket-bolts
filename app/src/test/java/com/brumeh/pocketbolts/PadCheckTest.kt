package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.Backup
import com.brumeh.pocketbolts.controls.Bind
import com.brumeh.pocketbolts.controls.Pad
import com.brumeh.pocketbolts.controls.PadCheck
import com.brumeh.pocketbolts.controls.PadCheck.Feedback
import com.brumeh.pocketbolts.controls.PadCheck.Outcome
import com.brumeh.pocketbolts.controls.PadLayout
import com.brumeh.pocketbolts.controls.PadLayouts
import com.brumeh.pocketbolts.controls.PadMapping
import com.brumeh.pocketbolts.controls.Role
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PadCheckTest {
    private val ayaneo = Pad(7, "AYANEO Controller", 16385, 1064, leftStick = true, rightStick = true)
    private val pam = PadLayouts.all.single { it.model == "pocket_air_mini" }
    // A made-up second wiring of the same pad, as the Pocket S may have (top = 100).
    private val other = pam.copy(model = "pocket_s", confirmed = true, binds = pam.binds + (Role.NORTH to Bind.key(100)) + (Role.WEST to Bind.key(99)))

    @Test fun layoutsApplyToTheirModelAndPadOnly() {
        // Not confirmed (one unit read): release builds offer nothing.
        assertEquals(emptyList<PadLayout>(), PadLayouts.candidates("pocket_air_mini", ayaneo, withUnconfirmed = false))
        assertEquals(listOf(pam), PadLayouts.candidates("pocket_air_mini", ayaneo, withUnconfirmed = true))
        // Another model with the same pad ids, the Xbox 360 mode, no pad, an unknown model.
        assertEquals(emptyList<PadLayout>(), PadLayouts.candidates("pocket_s2_pro", ayaneo, withUnconfirmed = true))
        assertEquals(emptyList<PadLayout>(), PadLayouts.candidates("pocket_air_mini", ayaneo.copy(name = "Microsoft X-Box 360 pad", vendorId = 1118, productId = 654), withUnconfirmed = true))
        assertEquals(emptyList<PadLayout>(), PadLayouts.candidates("pocket_air_mini", null, withUnconfirmed = true))
        assertEquals(emptyList<PadLayout>(), PadLayouts.candidates(null, ayaneo, withUnconfirmed = true))
        assertEquals(listOf(other), PadLayouts.candidates("pocket_s", ayaneo, withUnconfirmed = false, from = listOf(pam, other)))
    }

    @Test fun bottomThenTopPicksTheLayout() {
        val c = PadCheck(listOf(pam, other.copy(model = "pocket_air_mini")))
        assertEquals(Feedback.NEXT, c.onKey(97))
        assertEquals(1, c.step)
        // The bottom button again counts once.
        assertEquals(Feedback.NONE, c.onKey(97))
        assertEquals(Feedback.DONE, c.onKey(100))
        assertEquals("pocket_air_mini", (c.outcome as Outcome.Matched).layout.model)
        assertEquals(Bind.key(100), (c.outcome as Outcome.Matched).layout.binds[Role.NORTH])
        // Ended: further presses do nothing.
        assertEquals(Feedback.NONE, c.onKey(108))
    }

    @Test fun wrongPressesStartAndOtherFaceButtons() {
        // D-pad, shoulder, Select are wrong; the third ends it as no match.
        PadCheck(listOf(pam)).run {
            assertEquals(Feedback.WRONG, onKey(19))
            assertEquals(Feedback.WRONG, onWrong())
            assertEquals(Feedback.NEXT, onKey(97))
            assertEquals(Feedback.DONE, onKey(109))
            assertEquals(Outcome.NoMatch, outcome)
        }
        // Start skips at any point.
        PadCheck(listOf(pam)).run { onKey(97); onKey(108); assertEquals(Outcome.Skipped, outcome) }
        // Two face buttons that are not this wiring's bottom and top: no match, nothing to write.
        PadCheck(listOf(pam)).run { onKey(96); onKey(99); assertEquals(Outcome.NoMatch, outcome) }
        PadCheck(listOf(pam)).run { timeOut(); assertEquals(Outcome.TimedOut, outcome); skip(); assertEquals(Outcome.TimedOut, outcome) }
    }

    @Test fun theWrittenProfileIsTaggedAndFitsTheSticks() {
        val m = pam.mapping(ayaneo.copy(rightStick = false))
        val cfg = m.autoconfig()
        assertTrue(cfg.startsWith(com.brumeh.pocketbolts.retroarch.Marks.MARK))
        assertEquals("pocket_air_mini", PadMapping.modelOf(cfg))
        assertTrue(PadMapping.isAuto(cfg))
        assertTrue("input_b_btn = \"97\"" in cfg && "input_x_btn = \"99\"" in cfg && "input_l2_axis = \"+8\"" in cfg)
        assertTrue("input_l_x_plus_axis = \"+0\"" in cfg)
        assertFalse("input_r_x_plus_axis" in cfg)
        assertEquals("16385", com.brumeh.pocketbolts.retroarch.RetroArchCfg.parse(cfg)["input_vendor_id"])
        // A profile saved in Controls: tagged with the model, not automatic.
        val saved = PadMapping("AYANEO Controller", 16385, 1064, pam.binds, true, true, model = "pocket_air_mini").autoconfig()
        assertFalse(PadMapping.isAuto(saved))
        assertNull(PadMapping.modelOf(PadMapping("x", 1, 2, emptyMap(), false, false).autoconfig()))
    }

    @Test fun restoreLeavesOutProfilesOfAnotherModel() {
        val here = pam.mapping(ayaneo).autoconfig()
        val pocketS = other.mapping(ayaneo).autoconfig()
        val old = "${com.brumeh.pocketbolts.retroarch.Marks.MARK}\ninput_device = \"AYANEO Controller\"\n"
        assertEquals(setOf("a.cfg", "old.cfg"), Backup.padsFor(mapOf("a.cfg" to here, "s.cfg" to pocketS, "old.cfg" to old), "pocket_air_mini").keys)
        val prefs = mapOf("controls_saved" to JsonPrimitive(true), PadLayouts.KEY_AUTO to JsonPrimitive("pocket_s"), "aspect" to JsonPrimitive("FIT"))
        // Every pad file left out: the controls prefs go too; the rest stays.
        assertEquals(setOf("aspect"), Backup.fitPrefs(prefs, "pocket_air_mini", padsLeft = false).keys)
        // A profile fits: "set by the check" only from this model.
        assertEquals(setOf("controls_saved", "aspect"), Backup.fitPrefs(prefs, "pocket_air_mini", padsLeft = true).keys)
        assertEquals(prefs.keys, Backup.fitPrefs(prefs, "pocket_s", padsLeft = true).keys)
    }

    @Test fun shortNamesDropTheBrand() {
        assertEquals("Pocket Air Mini", PadLayouts.shortName("AYANEO Pocket Air Mini"))
        assertEquals("Pocket Block", PadLayouts.shortName("Konkr Pocket Block"))
    }
}
