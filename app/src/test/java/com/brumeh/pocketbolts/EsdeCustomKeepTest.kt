package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.AzaharRf
import com.brumeh.pocketbolts.emulators.Joey64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EsdeCustomKeepTest {
    private val root = kotlin.io.path.createTempDirectory().toFile()
    private val rules = "<?xml version=\"1.0\"?>\n<ruleList>\n    <emulator name=\"MINE\">\n        <rule type=\"androidpackage\"><entry>my.app/.Main</entry></rule>\n    </emulator>\n</ruleList>\n"
    private val systems = "<?xml version=\"1.0\"?>\n<systemList>\n    <system><name>mine</name><fullname>Mine</fullname><command>%EMULATOR_MINE% %ROM%</command></system>\n</systemList>\n"

    @After fun clean() { root.deleteRecursively() }

    private fun custom(name: String = "ES-DE", withFiles: Boolean = true) = File(root, "$name/custom_systems").apply {
        mkdirs()
        if (withFiles) { File(this, "es_find_rules.xml").writeText(rules); File(this, "es_systems.xml").writeText(systems) }
    }
    private fun File.files() = listFiles().orEmpty().filter { it.isFile }.associate { it.name to it.readText() }

    @Test fun thePersonsFilesAreKeptBeforeTheEntryGoesIn() {
        val dir = custom()
        Joey64.ESDE.addTo(dir)
        val f = dir.files()
        assertEquals(rules, f["es_find_rules.xml.before-pocketbolts"])
        assertEquals(systems, f["es_systems.xml.before-pocketbolts"])
        assertTrue("their rule stays", "name=\"MINE\"" in f.getValue("es_find_rules.xml"))
        assertTrue("their system stays", "<name>mine</name>" in f.getValue("es_systems.xml"))
        assertTrue("ours goes in", "Joey64" in f.getValue("es_find_rules.xml"))
    }

    @Test fun aSecondEntryKeepsTheFirstCopy() {
        val dir = custom()
        Joey64.ESDE.addTo(dir)
        AzaharRf.ESDE.addTo(dir)
        val f = dir.files()
        assertEquals("the oldest copy is never replaced", rules, f["es_find_rules.xml.before-pocketbolts"])
        assertTrue("the second write keeps a numbered copy", "es_find_rules.xml.before-pocketbolts-2" in f)
    }

    @Test fun anEntryAlreadyThereChangesNothing() {
        val dir = custom()
        Joey64.ESDE.addTo(dir)
        val before = dir.files()
        Joey64.ESDE.addTo(dir)
        assertEquals(before, dir.files())
    }

    @Test fun noFilesBeforeMakesOnlyTheTwoFiles() {
        val dir = custom(withFiles = false)
        Joey64.ESDE.addTo(dir)
        assertEquals(setOf("es_find_rules.xml", "es_systems.xml"), dir.files().keys)
    }

    @Test fun aFileWithoutItsClosingTagIsKeptBeforeItIsReplaced() {
        val dir = custom()
        val cut = "<?xml version=\"1.0\"?>\n<ruleList>\n    <emulator name=\"MINE\">\n"
        File(dir, "es_find_rules.xml").writeText(cut)
        File(dir, "es_systems.xml").writeText("")
        Joey64.ESDE.addTo(dir)
        val f = dir.files()
        assertEquals(cut, f["es_find_rules.xml.before-pocketbolts"])
        assertEquals("", f["es_systems.xml.before-pocketbolts"])
    }

    @Test fun eachEsdeFolderKeepsItsOwnCopy() {
        val a = custom("internal/ES-DE")
        val b = custom("card/ES-DE")
        Joey64.ESDE.addTo(a)
        Joey64.ESDE.addTo(b)
        assertEquals(rules, a.files()["es_find_rules.xml.before-pocketbolts"])
        assertEquals(rules, b.files()["es_find_rules.xml.before-pocketbolts"])
    }
}
