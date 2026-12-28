package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.folders.LibraryMove
import com.brumeh.pocketbolts.folders.MovePair
import com.brumeh.pocketbolts.folders.MoveRunner
import com.brumeh.pocketbolts.folders.oldFolders
import com.brumeh.pocketbolts.folders.spaceShort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Move my library's texts: the room message, the delete question's folders, and the section's name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MoveTextsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun roomSaysWhatIsMissingAndNeverZero() {
        val gb = 1_000_000_000L
        // 1.2 GB short.
        assertEquals("Not enough room on SD card: 1.2 GB short. It needs 4.2 GB and has 3.0 GB free. Untick something or free some space.",
            spaceShort(context, "SD card", 4_200_000_000, 3 * gb))
        // A few MB short: needed and free round to the same number, the missing amount still shows.
        val few = spaceShort(context, "SD card", 2 * gb + 5_000_000, 2 * gb)
        assertTrue(few, few.contains(": 5.0 MB short. It needs 2.0 GB and has 2.0 GB free."))
        // Under 1 MB short.
        val tiny = spaceShort(context, "SD card", 2 * gb + 300_000, 2 * gb)
        assertTrue(tiny, tiny.contains(": 300 kB short."))
        // One byte short is still not 0.
        assertFalse(spaceShort(context, "SD card", 2 * gb + 1, 2 * gb).contains(": 0 "))
    }

    private fun put(root: File, rel: String) = File(root, rel).apply { parentFile!!.mkdirs(); writeText(rel.repeat(20)) }

    /** A move of [pairs] copied, as before the delete's confirm: the delete's own list of old folders. */
    private fun copied(pairs: List<MovePair>): List<String> {
        val m = LibraryMove(File(tmp.root, "move.json"))
        m.start(pairs)
        m.copy(fat32 = false)
        return m.deleteFolders()
    }

    @Test fun deleteQuestionNamesTheFoldersOfOnePlace() {
        val old = tmp.newFolder("old")
        val new = tmp.newFolder("new")
        listOf("ROMs/gba/a.gba", "BIOS/scph.bin", "Saves/a.srm", "States/a.state").forEach { put(old, it) }
        val folders = copied(listOf("ROMs", "BIOS", "Saves", "States").map { MovePair("$old/$it", "$new/$it") })
        assertEquals("Folders: ROMs, BIOS, Saves and States", oldFolders(context, folders, mapOf(old.path to "Internal storage")))
    }

    @Test fun deleteQuestionNamesEachPlaceAndOnlyWhatTheDeleteTouches() {
        val a = tmp.newFolder("a")
        val b = tmp.newFolder("b")
        val new = tmp.newFolder("new")
        listOf("ROMs/gba/a.gba", "BIOS/scph.bin").forEach { put(a, it) }
        put(b, "Saves/a.srm")
        // An empty old folder: nothing of it is deleted, so it is not named.
        File(b, "States").mkdirs()
        val pairs = listOf(MovePair("$a/ROMs", "$new/ROMs"), MovePair("$a/BIOS", "$new/BIOS"), MovePair("$b/Saves", "$new/Saves"), MovePair("$b/States", "$new/States"))
        val folders = copied(pairs)
        assertEquals(listOf("$a/ROMs", "$a/BIOS", "$b/Saves"), folders)
        assertEquals("Internal storage: ROMs and BIOS; SD card · Old: Saves",
            oldFolders(context, folders, mapOf(a.path to "Internal storage", b.path to "SD card · Old")))
    }

    @Test fun pastFourNamesTheFirstThreeAndHowManyMore() {
        val names = listOf("ROMs", "BIOS", "Saves", "States", "Kept")
        assertEquals("Folders: ROMs, BIOS, Saves and 2 more", oldFolders(context, names.map { "/x/$it" }, emptyMap()))
        assertEquals("Internal storage: ROMs and BIOS; SD card: Saves and 2 more",
            oldFolders(context, listOf("/i/ROMs", "/i/BIOS", "/s/Saves", "/s/States", "/s/Kept"), mapOf("/i" to "Internal storage", "/s" to "SD card")))
    }

    @Test @Config(qualifiers = "pt-rBR") fun portugueseNamesTheSectionPastas() {
        for (id in listOf(R.string.ach_no_roms, R.string.emu_guided_need_folders)) {
            val s = context.getString(id)
            assertTrue(s, s.contains("(${context.getString(R.string.step_folders)})") && !s.contains("Folders"))
        }
        assertEquals("Pastas: ROMs, BIOS, Saves e mais 2", oldFolders(context, listOf("ROMs", "BIOS", "Saves", "States", "Kept").map { "/x/$it" }, emptyMap()))
    }

    @Test @Config(qualifiers = "es") fun spanishNamesTheSectionCarpetas() {
        for (id in listOf(R.string.ach_no_roms, R.string.emu_guided_need_folders)) {
            val s = context.getString(id)
            assertTrue(s, s.contains("(${context.getString(R.string.step_folders)})") && !s.contains("Folders"))
        }
    }

    // --- the runner ---

    private val mover get() = (RuntimeEnvironment.getApplication() as PocketBoltsApp).mover

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
    }

    @Test fun stopIsInTheStateAtOnce() {
        val r = mover
        Thread.sleep(200)
        r._state.value = MoveRunner.State(phase = MoveRunner.Phase.COPYING, file = "/x/ROMs/ps2/Big.iso")
        r.stop()
        assertTrue(r.state.value.stopping)
    }

    @Test fun cancelOnTheDeleteQuestionKeepsTheChosenTarget() {
        val r = mover
        Thread.sleep(200)
        val target = "/storage/1A2B-3C4D/Games"
        r._state.value = MoveRunner.State(phase = MoveRunner.Phase.CONFIRM_DELETE, target = target)
        // Cancel on the question closes it: the phase comes back from the disk.
        r.close()
        waitFor("the phase from the disk") { r.state.value.phase != MoveRunner.Phase.CONFIRM_DELETE }
        assertEquals(target, r.state.value.target)
    }

    @Test fun aCancelledMoveKeepsTheChosenTargetAndADeletedOldCopyForgetsIt() {
        val r = mover
        Thread.sleep(200)
        val target = "/storage/1A2B-3C4D/Games"
        val m = LibraryMove(File(tmp.root, "over.json"))
        r._state.value = MoveRunner.State(phase = MoveRunner.Phase.CANCELLING, target = target, kinds = setOf(MoveRunner.Kind.ROMS))
        r.show(m, com.brumeh.pocketbolts.folders.MoveSteps.Outcome.Over(emptyList()))
        assertEquals(target, r.state.value.target)
        assertEquals(setOf(MoveRunner.Kind.ROMS), r.state.value.kinds)
        // The library is there now: it is no place to move to.
        r._state.value = MoveRunner.State(phase = MoveRunner.Phase.DELETING_OLD, target = target)
        r.show(m, com.brumeh.pocketbolts.folders.MoveSteps.Outcome.Deleted(1, 1, emptyMap(), emptyList()))
        assertEquals(null, r.state.value.target)
    }
}
