package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.stepsToRedo
import org.junit.Assert.assertEquals
import org.junit.Test

class SetupRedoTest {
    @Test fun tuningOnlyChangeRewritesTheProfile() {
        // An update that only moves a core's tuning (PC Engine run-ahead off): the profile runs again.
        assertEquals(setOf("profile_applied"), stepsToRedo(changed = true, powerChanged = false, oldAspect = false))
    }

    @Test fun powerChangeAlsoRedoesFiltersAndLooks() {
        assertEquals(setOf("profile_applied", "shaders_applied", "looks_applied"), stepsToRedo(true, powerChanged = true, oldAspect = false))
        assertEquals(setOf("profile_applied", "looks_applied"), stepsToRedo(true, powerChanged = false, oldAspect = true))
    }

    @Test fun nothingChangedKeepsEveryDoneStep() {
        assertEquals(emptySet<String>(), stepsToRedo(changed = false, powerChanged = true, oldAspect = true))
    }
}
