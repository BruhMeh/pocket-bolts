package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.THIRD_PARTY
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoticeTest {
    @Test fun everyLicenceInAboutIsInTheNoticeFile() {
        val notice = File("../NOTICE").readText()
        for ((name, _) in THIRD_PARTY) assertTrue("$name missing from NOTICE", name in notice)
        assertTrue(File("../LICENSE").readText().contains("GNU GENERAL PUBLIC LICENSE") && "Version 3" in File("../LICENSE").readText())
    }
}
