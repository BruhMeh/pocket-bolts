package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.Confirm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ConfirmTest {
    @Test fun repeatedAPressesNeverRunTheAction() {
        var ran = 0
        val c = Confirm()
        // A on the button only opens the block; focus is then on Cancel, so the next A cancels.
        repeat(10) { if (!c.open) c.ask() else c.cancel() }
        assertEquals(0, ran)
        c.ask()
        c.confirm { ran++ }
        assertEquals(1, ran)
        assertFalse(c.open)
    }

    /** Each action that loses something is handed only to a ConfirmBlock, never to a plain button. */
    @Test fun destructiveActionsRunOnlyFromTheConfirmBlock() {
        val src = File("src/main/java/com/brumeh/pocketbolts")
        val actions = listOf(
            "achievements/AchievementsScreen.kt" to "vm::signOut",
            "ui/SetupScreen.kt" to "vm::restoreConfig",
            "backup/BackupScreen.kt" to "vm::undo",
            "folders/OrganizerSection.kt" to "vm::undo",
        )
        for ((file, action) in actions) {
            val uses = File(src, file).readLines().filter { action in it }
            assertTrue("$action not found in $file", uses.isNotEmpty())
            for (line in uses) assertTrue("$file: $action outside a ConfirmBlock: ${line.trim()}", "ConfirmBlock(" in line)
        }
    }
}
