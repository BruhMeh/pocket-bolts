package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.ui.Confirm
import com.brumeh.pocketbolts.ui.confirmSideBySide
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

    /**
     * Setup's cards measure intrinsic heights: a confirm block with subcomposition inside crashed
     * the app the moment "Restore my config" opened it.
     */
    @Test fun confirmBlockHasNoSubcomposition() {
        val src = File("src/main/java/com/brumeh/pocketbolts/ui/Components.kt").readText()
        val body = src.substringAfter("fun ConfirmBlock(").substringBefore("fun confirmSideBySide(")
        for (bad in listOf("BoxWithConstraints", "ButtonGroup(", "LazyColumn", "LazyRow", "SubcomposeLayout")) {
            assertFalse("ConfirmBlock uses $bad", bad in body)
        }
    }

    @Test fun buttonsStackWhenALabelDoesNotFit() {
        assertTrue(confirmSideBySide(width = 339, need = 120, gap = 8))
        // A Setup card at 176 dp: 84 dp a half, "Restaurar" needs more.
        assertFalse(confirmSideBySide(width = 176, need = 104, gap = 8))
    }

    /** Restore removes every override Bolts wrote, screen files included, before the old cfg (and its folder) is back. */
    @Test fun restoreRemovesOurOverridesFirst() {
        val src = File("src/main/java/com/brumeh/pocketbolts/ui/SetupViewModel.kt").readText()
        val restore = src.substringAfter("fun restoreConfig()").substringBefore("fun ownOverrides()")
        val remove = restore.indexOf("removeOverrides(ownOverrides())")
        assertTrue("restore does not remove our overrides", remove >= 0)
        assertTrue("overrides are removed after the cfg is restored", remove < restore.indexOf("retroArch.restoreConfig()"))
        assertTrue(src.substringAfter("fun ownOverrides()").substringBefore("fun installShizuku").contains("ScreenFit.allPaths()"))
    }
}
