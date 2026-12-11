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

    @Test fun anEarlierIniUiSizeMovesTheMainScreenButtons() {
        // No ini, no key or 0: PPSSPP's default size.
        assertEquals(1f, PpssppLayout.uiScale(null))
        assertEquals(1f, PpssppLayout.uiScale("[General]\nFirstRun = False\n"))
        assertEquals(1f, PpssppLayout.uiScale("[General]\nUIScaleFactor = 0\n"))
        assertEquals(2f, PpssppLayout.uiScale("[Graphics]\nX = 1\n[General]\r\nUIScaleFactor = 8\r\n"))
        // The Pocket DS's ini: -1, 2^(-1/8). Exit moves up from y 683 to 626 (the old tap fell 13 px below it).
        val ds = PpssppLayout.uiScale("[General]\nUIScaleFactor = -1\n")!!
        assertEquals(0.917f, ds, 0.001f)
        assertEquals(Point(1683, 626), PpssppLayout.exit(1920, 1080, 360, ds))
        assertEquals(Point(358, 187), PpssppLayout.browse(360, ds))
        // PPSSPP writes its ini with a byte order mark before [General] (the MICRO 2's): still read.
        assertEquals(ds, PpssppLayout.uiScale("﻿[General]\nFirstRun = False\nUIScaleFactor = -1\n[Graphics]\n"))
        assertEquals(
            "﻿[General]\nUIScaleFactor = 0\n[Graphics]\nX = 1\n",
            com.brumeh.pocketbolts.emulators.Ini.merge("﻿[General]\nUIScaleFactor = -1\n[Graphics]\nX = 1\n", mapOf("General" to mapOf("UIScaleFactor" to "0"))),
        )
        // Anything PPSSPP would not take: the guide stops instead of tapping blind.
        assertEquals(null, PpssppLayout.uiScale("[General]\nUIScaleFactor = 9\n"))
        assertEquals(null, PpssppLayout.uiScale("[General]\nUIScaleFactor = big\n"))
    }

    @Test fun konkrPocketBlock() {
        // 960x720 at 280 dpi, positions QA confirmed by hand.
        assertEquals(Point(756, 138), PpssppLayout.welcomeOk(960, 280))
        assertEquals(Point(303, 159), PpssppLayout.browse(280))
        assertEquals(Point(759, 531), PpssppLayout.exit(960, 720, 280))
    }
}
