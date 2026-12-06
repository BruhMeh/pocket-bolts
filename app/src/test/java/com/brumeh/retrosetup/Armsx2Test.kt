package com.brumeh.retrosetup

import com.brumeh.retrosetup.emulators.Armsx2
import com.brumeh.retrosetup.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Test

class Armsx2Test {
    @Test fun mirrorHoldsOurGlobalSettings() {
        // ConfigStore.reconcileReusedFolder restores root.global into config.global.
        assertEquals("""{"global":{"renderer":"vulkan","upscaleFloat":2}}""", Armsx2.mirror(Armsx2.recommended(Tier.HIGH)))
    }
}
