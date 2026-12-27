package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.FOCUS_BAND
import com.brumeh.pocketbolts.ui.FOCUS_MARGIN
import com.brumeh.pocketbolts.ui.FocusLook
import com.brumeh.pocketbolts.ui.bandBottom
import com.brumeh.pocketbolts.ui.focusScale
import com.brumeh.pocketbolts.ui.marginScroll
import com.brumeh.pocketbolts.ui.theme.Dimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusLookTest {
    @Test fun haloEndsTenOutAndStaysClearOfTheNextControl() {
        assertEquals(6f, FocusLook.HALO_CENTRE - FocusLook.HALO_STROKE / 2)
        assertEquals(10f, FocusLook.HALO_CENTRE + FocusLook.HALO_STROKE / 2)
        assertEquals(6f, FocusLook.RING_CENTRE + FocusLook.RING_STROKE / 2)
        assertEquals(12f, FocusLook.REACH)
        // 4 dp of card stays clear between the halo and the next ring control.
        assertEquals(4f, Dimens.focusGap.value - FocusLook.REACH)
    }

    @Test fun growthIsAtMostTwoDpASideAndFourPercent() {
        assertEquals(1f + 4f / 400f, focusScale(400f, 2f), 1e-6f)
        assertEquals(1.04f, focusScale(50f, 2f), 1e-6f)
        for (w in listOf(20f, 48f, 104f, 300f, 900f)) assertTrue((focusScale(w, 2f) - 1f) * w / 2 <= 2f + 1e-4f)
    }

    @Test fun theMarginKeepsContextAroundTheFocusedControl() {
        // A 480 px pane, 48 px controls, 64 px wanted on each side.
        assertEquals(0f, marginScroll(200f, 48f, 480f, 64f))
        // A block centred with a half-pixel margin (273 in 458): either whole pixel next to it is there, so nothing moves.
        assertEquals(0f, marginScroll(93f, 273f, 458f, 96f))
        assertEquals(0f, marginScroll(92f, 273f, 458f, 96f))
        assertEquals(-54f, marginScroll(10f, 48f, 480f, 64f))
        assertEquals(52f, marginScroll(420f, 48f, 480f, 64f))
        // Too tall for both margins: what fits, and its top first.
        assertEquals(-30f, marginScroll(10f, 400f, 480f, 64f))
        assertEquals(100f, marginScroll(100f, 600f, 480f, 64f))
    }

    @Test fun aConfirmOpensWholeOrFromItsFirstLine() {
        // MICRO 2 page about 330 dp: a 260 dp folders question whose first line sits 20 dp above the top comes down whole.
        val page = 330f
        assertEquals(-20f - (page - 260f) / 2, marginScroll(-20f, 260f, page, 64f))
        // Taller than the page (420 dp): its first line goes to the top, the rest is for Up and Down.
        assertEquals(-20f, marginScroll(-20f, 420f, page, 64f))
        assertEquals(90f, marginScroll(90f, 420f, page, 64f))
    }

    @Test fun theBandOnlyWhenTheControlIsNearItsText() {
        assertEquals(200f, bandBottom(200f, 240f))
        assertNull(bandBottom(241f, 240f))
        // The band and both margins fit a 400 dp pane.
        assertTrue(FOCUS_BAND.value + 2 * FOCUS_MARGIN.value <= 400f)
    }
}
