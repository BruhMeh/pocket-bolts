package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.device.DeviceReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLDecoder

class IssueLinkTest {
    // DeviceReport.build's layout at its longest: two pads with every stick, trigger and hat axis,
    // a card besides internal storage, and a last error at its 300-character cap.
    private val longReport = """
        # Pocket Bolts device report v1 (app 0.9.5)
        == identity ==
        manufacturer=AYANEO model=Pocket DS device=PocketDS product=AYANEO_PocketDS
        build=AYANEO_PocketDS_20251220_V1.0.12_user_release android=13 (sdk 33)
        soc=QTI SG8275 board=kalama hardware=qcom
        gpu=Adreno (TM) 740 driver_picks=adreno-740
        tier=HIGH power_chosen=none known_as=pocket_ds
        screen=1920x1080 density=320
        == pads ==
        AYANEO Pocket DS Controller vendor=10007 product=5 axes=X,Y,Z,RZ,LTRIGGER,RTRIGGER,HAT_X,HAT_Y,GAS,BRAKE
        Xbox Wireless Controller vendor=1118 product=2835 axes=X,Y,Z,RZ,LTRIGGER,RTRIGGER,HAT_X,HAT_Y,GAS,BRAKE
        == storage ==
        Internal shared storage removable=false
        SanDisk SD card removable=true
        == retroarch ==
        version=1.20.0 play_store=false sideload=true
        == last error ==
        2026-12-22T14:05:31 Emulators java.lang.IllegalStateException: ${"cat: /storage/1A2B-3C4D/ROMs/n3ds/Some Game (USA) (En,Fr,Es).3ds: No such file or directory; ".repeat(3).take(300)}
        == end ==
    """.trimIndent()

    private fun params(url: String) = url.substringAfter('?').split('&').associate {
        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    @Test fun aLongReportFitsInTheLink() {
        val url = DeviceReport.issueUrl("AYANEO Pocket DS", "AYANEO Pocket DS", "0.9.5", longReport)
        println("report ${longReport.length} chars, link ${url.length} chars (limit ${DeviceReport.MAX_ISSUE_URL})")
        assertTrue(url.length <= DeviceReport.MAX_ISSUE_URL)
        val p = params(url)
        assertEquals("bug_report.yml", p["template"])
        assertEquals("Problem on AYANEO Pocket DS", p["title"])
        assertEquals("0.9.5", p["version"])
        // Every character comes back as it was: & # + and new lines do not cut the report short.
        assertEquals("```\n$longReport\n```", p["report"])
        assertFalse(url.contains(' ') || url.contains('\n') || url.contains('+'))
    }

    @Test fun tooLongForTheLinkLeavesTheReportOut() {
        val url = DeviceReport.issueUrl(null, "AYANEO Pocket DS", "0.9.5", longReport.repeat(3))
        assertFalse("&report=" in url)
        val p = params(url)
        assertEquals("device_report.yml", p["template"])
        assertEquals("Device report: AYANEO Pocket DS", p["title"])
        assertEquals("AYANEO Pocket DS", p["model"])
    }

    @Test fun aKnownDeviceGoesByTheListsNameAnUnknownOneByItsBuildName() {
        val kpa = params(DeviceReport.issueUrl("Konkr Pocket Advance", "ARBOR GT78-VN", "0.9.6", "manufacturer=ARBOR model=GT78-VN"))
        assertEquals("Problem on Konkr Pocket Advance", kpa["title"])
        assertEquals("Konkr Pocket Advance", kpa["model"])
        assertEquals("```\nmanufacturer=ARBOR model=GT78-VN\n```", kpa["report"])
        val unknown = params(DeviceReport.issueUrl(null, "ARBOR GT78-VN", "0.9.6", "short"))
        assertEquals("Device report: ARBOR GT78-VN", unknown["title"])
        assertEquals("ARBOR GT78-VN", unknown["model"])
    }

    @Test fun everyFilledFieldIsInItsForm() {
        for (known in listOf(true, false)) {
            val p = params(DeviceReport.issueUrl("AYANEO Pocket S".takeIf { known }, "AYANEO Pocket S", "0.9.5", "short"))
            val form = File("../.github/ISSUE_TEMPLATE/${p.getValue("template")}").readText()
            val ids = Regex("""(?m)^\s+id:\s*(\S+)""").findAll(form).map { it.groupValues[1] }.toSet()
            // title and template are GitHub's own parameters; the rest must name a field of the form.
            assertEquals(setOf("model", "version", "report"), p.keys - setOf("template", "title"))
            assertTrue("$ids", ids.containsAll(p.keys - setOf("template", "title")))
        }
    }
}
