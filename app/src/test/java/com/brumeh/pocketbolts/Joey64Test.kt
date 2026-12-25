package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.ArmsxFolders
import com.brumeh.pocketbolts.emulators.Joey64
import com.brumeh.pocketbolts.emulators.RETROARCH
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.Tier
import com.brumeh.pocketbolts.shell.Github
import com.brumeh.pocketbolts.systems.Picks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class Joey64Test {
    private val time = 1_577_836_800_000L

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { buf ->
        ZipOutputStream(buf).use { z -> for ((n, t) in entries) { z.putNextEntry(ZipEntry(n).apply { this.time = time }); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private fun read(bytes: ByteArray): List<Triple<String, Long, String>> = buildList {
        ZipInputStream(bytes.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; add(Triple(e.name, e.time, z.readBytes().decodeToString())) } }
    }

    @Test fun optionalForN64AndNeverOurPick() {
        assertEquals(listOf(Standalone.JOEY64), Standalone.forSystem("n64"))
        for (tier in Tier.entries) {
            assertNull(Standalone.mainFor("n64", tier))
            assertEquals(RETROARCH, Picks(tier, object : com.brumeh.pocketbolts.systems.PickStore { override fun get(key: String): String? = null; override fun set(key: String, value: String?) {} }).ourEmulator("n64"))
        }
        assertEquals("Joey64-0.2.17.apk", Joey64.pickAsset(listOf("source.zip", "Joey64-0.2.17.apk")))
        assertEquals("cc93", Github.Asset("a", "u", "sha256:cc93").sha256)
        assertNull(Github.Asset("a", "u").sha256)
    }

    @Test fun settingsCopyKeepsItsEntriesAndSetsOnlyOurKeys() {
        val manifest = """{"made_at":1577836800000,"model":"AYANEO Pocket S"}"""
        val old = zip(
            "joey64-backup.json" to manifest,
            "files/controls/touch/all.json" to "{\n \"show\": \"Always\",\n \"opacity\": \"60\"\n}",
            "files/video/all.json" to "{\n \"resolution\": \"2\"\n}",
            "launcher.json" to "{}",
        )
        val out = read(Joey64.settingsZip(old)!!)
        assertEquals(listOf("joey64-backup.json", "files/controls/touch/all.json", "files/video/all.json", "launcher.json", "files/controls/connecting.json"), out.map { it.first })
        // Entry times as Joey64 wrote them (a zip stores them to the 2 s, in local time).
        assertEquals(setOf(read(old)[0].second), out.map { it.second }.toSet())
        assertEquals(manifest, out[0].third)
        assertEquals("""{"show":"Never","opacity":"60"}""", out[1].third)
        assertEquals("{\n \"resolution\": \"2\"\n}", out[2].third)
        assertEquals("""{"ask":"Never"}""", out[4].third)
        // Already set: nothing to write.
        assertNull(Joey64.settingsZip(Joey64.settingsZip(old)!!))
        // Not one Joey64 wrote.
        assertTrue(runCatching { Joey64.settingsZip(zip("files/video/all.json" to "{}")) }.exceptionOrNull() is NotSettingsFile)
    }

    @Test fun dataFolderFromJoey64sGrants() {
        assertEquals("/storage/emulated/0/Games/Joey", ArmsxFolders.pathOf("primary:Games/Joey"))
        assertEquals("/storage/5E6F-7A8B", ArmsxFolders.pathOf("5E6F-7A8B:"))
        assertNull(ArmsxFolders.pathOf("nocolon"))
        assertEquals(
            listOf("/storage/5E6F-7A8B/Joey64data/settings/Joey64 settings.zip", "/storage/emulated/0/Joey64/settings/Joey64 settings.zip"),
            Joey64.zipCandidates(listOf("5E6F-7A8B:Joey64data", "primary:Joey64")),
        )
    }

    @Test fun esdeGetsJoey64WithoutLosingTheUsersOwn() {
        val rules = Joey64.esdeRules(null)!!
        assertTrue("<entry>com.joeysretro.joey64/.MainActivity</entry>" in rules && rules.trimEnd().endsWith("</ruleList>"))
        assertNull(Joey64.esdeRules(rules))
        val theirs = "<?xml version=\"1.0\"?>\n<ruleList>\n    <emulator name=\"MINE\"></emulator>\n</ruleList>\n"
        val merged = Joey64.esdeRules(theirs)!!
        assertTrue("name=\"MINE\"" in merged && "name=\"JOEY64\"" in merged)

        val systems = Joey64.esdeSystems(null)!!
        // ES-DE's default (first command) stays RetroArch's Mupen64Plus-Next.
        assertTrue(Regex("<command label=\"([^\"]+)\"").findAll(systems).map { it.groupValues[1] }.toList().let { it.first() == "Mupen64Plus-Next" && "Joey64 (Standalone)" in it })
        assertNull(Joey64.esdeSystems(systems))
        // Their own n64 system gets the command after its last one; their other systems stay.
        val own = "<systemList>\n<system>\n<name>snes</name>\n<command label=\"X\">x</command>\n</system>\n<system>\n<name>n64</name>\n<command label=\"Mine\">m</command>\n<platform>n64</platform>\n</system>\n</systemList>"
        val withOwn = Joey64.esdeSystems(own)!!
        assertTrue(withOwn.indexOf("label=\"Mine\"") < withOwn.indexOf("Joey64 (Standalone)") && withOwn.indexOf("Joey64 (Standalone)") < withOwn.indexOf("<platform>"))
        assertEquals(1, Regex("%EMULATOR_JOEY64%").findAll(withOwn).count())
        assertTrue(withOwn.indexOf("<name>snes</name>") < withOwn.indexOf("<name>n64</name>"))
        assertEquals(-1, withOwn.substringBefore("<name>n64</name>").indexOf("JOEY64"))
        // No n64 system of theirs: ours is added.
        val other = Joey64.esdeSystems("<systemList>\n<system>\n<name>snes</name>\n</system>\n</systemList>")!!
        assertTrue("<name>snes</name>" in other && "<name>n64</name>" in other)
    }

    @Test fun theReportsQuestionOrTheQuietLibraryEndsTheWait() {
        val g = com.brumeh.pocketbolts.automation.Joey64Guide
        // Its question, over the library: answered, whatever else shows.
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.ANSWER, g.afterSkips(question = true, skip = false, library = true, quiet = 0))
        // The import page or RetroAchievements first.
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.SKIP, g.afterSkips(question = false, skip = true, library = false, quiet = 0))
        // The library alone: waited for a moment (the question comes over it), then no question (0.2.18.1).
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.WAIT, g.afterSkips(question = false, skip = false, library = true, quiet = g.QUIET - 1))
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.NO_QUESTION, g.afterSkips(question = false, skip = false, library = true, quiet = g.QUIET))
        // Nothing known on screen yet: wait.
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.WAIT, g.afterSkips(question = false, skip = false, library = false, quiet = 10))
        // The New controller card over the library (a built-in pad that reports external): Player 1 first, whatever else shows.
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.PLAYER_1, g.afterSkips(question = false, skip = false, library = false, quiet = 0, pad = true))
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.PLAYER_1, g.afterSkips(question = true, skip = true, library = true, quiet = g.QUIET, pad = true))
        // Joey64's own update question over the library (a release newer than the one installed): Later first, never
        // taken for a library with no question.
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.LATER, g.afterSkips(question = false, skip = false, library = true, quiet = g.QUIET, update = true))
        assertEquals(com.brumeh.pocketbolts.automation.Joey64Guide.After.LATER, g.afterSkips(question = true, skip = false, library = true, quiet = 0, pad = true, update = true))
        assertEquals("Update available" to "Later", g.TEXTS["update_available"] to g.TEXTS["update_later"])
    }
}
