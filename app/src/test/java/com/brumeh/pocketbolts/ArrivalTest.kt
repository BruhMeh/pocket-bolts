package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.inViewEnough
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivalTest {
    @Test fun halfAControlOr48dpOfATallOneIsEnough() {
        // A 72 px button in a 600 px view.
        assertTrue("whole", inViewEnough(400f, 72f, 600f, 48f))
        assertTrue("half shows at the bottom", inViewEnough(564f, 72f, 600f, 96f))
        assertFalse("one pixel shows", inViewEnough(599f, 72f, 600f, 48f))
        assertFalse("wholly below", inViewEnough(700f, 72f, 600f, 48f))
        // A 900 px card: 48 px of it is enough, 20 px is not.
        assertTrue(inViewEnough(552f, 900f, 600f, 48f))
        assertFalse(inViewEnough(580f, 900f, 600f, 48f))
        assertTrue("above, half shows", inViewEnough(-30f, 60f, 600f, 48f))
    }
}
