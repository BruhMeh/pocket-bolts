package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.looks.ScreenFit
import com.brumeh.pocketbolts.retroarch.BaseProfile
import com.brumeh.pocketbolts.ui.stepsToRedo
import org.junit.Assert.assertEquals
import org.junit.Test

class SetupRedoTest {
    @Test fun tuningOnlyChangeRewritesTheProfileAndLooks() {
        // An update that only moves a core's tuning (PC Engine run-ahead off): the profile runs again,
        // and Looks after it with the saved choices.
        assertEquals(setOf("profile_applied", "looks_applied"), stepsToRedo(changed = true, powerChanged = false))
    }

    @Test fun powerChangeAlsoRedoesFilters() {
        assertEquals(setOf("profile_applied", "shaders_applied", "looks_applied"), stepsToRedo(true, powerChanged = true))
    }

    @Test fun nothingChangedKeepsEveryDoneStep() {
        assertEquals(emptySet<String>(), stepsToRedo(changed = false, powerChanged = true))
    }

    @Test fun profileLeavesLooksKeysAlone() {
        // A key in both would be overwritten by the profile at every redo (integer scale on with Fit).
        val looks = Aspect.entries.flatMap { it.cfg().keys } + MenuDriver.entries.flatMap { it.cfg(it.firstTheme).keys } + ScreenFit.KEY
        assertEquals(emptySet<String>(), BaseProfile.settings.keys intersect looks.toSet())
    }
}
