package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.PpssppLayout
import com.brumeh.pocketbolts.automation.PpssppLayout.Point
import org.junit.Assert.assertEquals
import org.junit.Test

class PpssppLayoutTest {
    @Test fun matchesTheButtonsOnThe1240x1080Screen() {
        // Pocket DMG, 360 dpi (1.5 px per PPSSPP dp): the centres of the buttons in its screenshots.
        assertEquals(Point(977, 177), PpssppLayout.welcomeOk(1240, 360))
        assertEquals(Point(977, 210), PpssppLayout.memstickOk(1240, 360))
        assertEquals(Point(390, 204), PpssppLayout.browse(360))
        assertEquals(Point(982, 683), PpssppLayout.exit(1240, 1080, 360))
    }

    @Test fun rightColumnFollowsTheRightEdgeAndEverythingScalesWithDensity() {
        // 1920x1080 at 360 dpi (Pocket S): same heights, the column moved right with the edge.
        assertEquals(Point(1657, 177), PpssppLayout.welcomeOk(1920, 360))
        assertEquals(Point(1662, 683), PpssppLayout.exit(1920, 1080, 360))
        // 1280x960 at 320 dpi: 1.33 px per dp.
        assertEquals(Point(1047, 157), PpssppLayout.welcomeOk(1280, 320))
        assertEquals(Point(347, 181), PpssppLayout.browse(320))
        assertEquals(Point(1051, 607), PpssppLayout.exit(1280, 960, 320))
    }

    @Test fun exitOutOfViewOnAShortScreen() {
        // 720 px tall at 480 dpi is 360 dp: Exit's row (455 dp) is scrolled out of view.
        assertEquals(null, PpssppLayout.exit(1280, 720, 480))
    }
}
