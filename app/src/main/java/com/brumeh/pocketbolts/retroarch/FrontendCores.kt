package com.brumeh.pocketbolts.retroarch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Cores a frontend on this device was set to launch, read without changing anything. ES-DE keeps a
 * system's chosen emulator in `gamelists/<system>/gamelist.xml` (`<alternativeEmulator><label>`);
 * `assets/esde_cores.json` maps its labels to cores (from ES-DE's Android es_systems.xml).
 * Other frontends keep their choices in private data.
 */
object FrontendCores {
    private val label = Regex("""<alternativeEmulator>\s*<label>([^<]+)</label>""")

    /** ES-DE's chosen label per system, from its data folder [esde]. */
    fun esdeChoices(esde: File): Map<String, String> =
        File(esde, "gamelists").listFiles().orEmpty().mapNotNull { dir ->
            val xml = File(dir, "gamelist.xml").takeIf { it.isFile } ?: return@mapNotNull null
            label.find(xml.readText())?.let { dir.name to it.groupValues[1].replace("&amp;", "&").trim() }
        }.toMap()

    /** The cores behind [choices] (system → label) that are libretro cores; standalones give none. */
    fun cores(choices: Map<String, String>, labelsJson: String): Map<String, String> {
        val table = Json.parseToJsonElement(labelsJson).jsonObject
        return choices.mapNotNull { (system, l) ->
            table[system]?.jsonObject?.get(l)?.jsonPrimitive?.content?.let { system to it }
        }.toMap()
    }

    /** ES-DE's label for core [lib] in [system], null when ES-DE has none for it. */
    fun label(system: String, lib: String, labelsJson: String): String? =
        Json.parseToJsonElement(labelsJson).jsonObject[system]?.jsonObject?.entries?.firstOrNull { it.value.jsonPrimitive.content == lib }?.key

    /** ES-DE launches its first label when nothing was chosen. */
    fun isDefault(system: String, lib: String, labelsJson: String): Boolean =
        Json.parseToJsonElement(labelsJson).jsonObject[system]?.jsonObject?.values?.firstOrNull()?.jsonPrimitive?.content == lib

    /**
     * [xml] (a system's gamelist.xml, null when ES-DE has none yet) with [label] as its chosen
     * emulator, as ES-DE writes it: an `<alternativeEmulator>` block before the `<gameList>`.
     */
    fun withLabel(xml: String?, label: String): String {
        // In the file's own line ends, so taking the block out again gives every other byte back.
        val nl = if (xml != null && "\r\n" in xml) "\r\n" else "\n"
        val block = "<alternativeEmulator>$nl\t<label>${label.replace("&", "&amp;")}</label>$nl</alternativeEmulator>"
        if (xml == null) return "<?xml version=\"1.0\"?>\n$block\n<gameList />\n"
        val old = Regex("""<alternativeEmulator>.*?</alternativeEmulator>""", RegexOption.DOT_MATCHES_ALL)
        if (old.containsMatchIn(xml)) return old.replace(xml, Regex.escapeReplacement(block))
        val decl = Regex("""^\s*<\?xml[^>]*\?>""").find(xml) ?: return "$block$nl$xml"
        return xml.substring(0, decl.range.last + 1) + nl + block + xml.substring(decl.range.last + 1)
    }

    /**
     * Writes ES-DE's [file] (a gamelist.xml: favourites, play counts) as [change] makes it from its text (null: no file;
     * null back: leave it). One copy of the person's file is kept before Bolts' first change (`.before-pocketbolts`, never
     * replaced, also for a file with an earlier version's label), and the new text goes whole through a temp file. Nothing
     * is written unless the file and the new text both read as ES-DE reads them. False when it was left as it is for that.
     */
    fun writeGamelist(file: File, move: (File, File) -> Boolean = ::moveOver, change: (String?) -> String?): Boolean {
        val old = file.takeIf { it.isFile }?.readText()
        val new = change(old)?.takeIf { it != old } ?: return true
        if ((old != null && !esdeReadable(old)) || !esdeReadable(new)) {
            runCatching { android.util.Log.w("Bolts", "ES-DE ${file.path} left as it is: it would not read") }
            return false
        }
        if (old != null && Marks.copies(file).isEmpty() && !moveOrCopy(file, File(file.path + Marks.KEEP)) { _, _ -> false }) throw CantKeep(file)
        writeSafely(file, new.toByteArray(), theirs = false, move = move)
        return true
    }

    /** [xml] reads as ES-DE reads a gamelist.xml: elements side by side at the top (its chosen emulator beside the list). */
    fun esdeReadable(xml: String): Boolean = runCatching {
        val body = xml.removePrefix("\uFEFF").replaceFirst(Regex("""^\s*<\?xml[^>]*\?>"""), "")
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        factory.newDocumentBuilder().apply { setErrorHandler(null) }.parse(org.xml.sax.InputSource(java.io.StringReader("<r>$body</r>")))
    }.isSuccess

    /** [xml] without a chosen emulator: ES-DE goes back to its own default for the system. */
    fun withoutLabel(xml: String): String =
        Regex("""<alternativeEmulator>.*?</alternativeEmulator>\r?\n?""", RegexOption.DOT_MATCHES_ALL).replace(xml, "")

    /**
     * What to do with one system's ES-DE choice after a setup: [label] to write ("" clears the
     * choice, null leaves the file as it is), and what to remember: the label this app [written]
     * and the one that was there [before] its first write ("" for none).
     */
    data class EsdeChoice(val label: String?, val written: String?, val before: String?)

    /**
     * [current]: ES-DE's choice now. [written]/[before]: remembered from the last write. [wanted]:
     * the label of the core picked here, null when the system plays in a standalone or is skipped.
     * [userPick]: the user changed this system on the Systems page. A choice made in ES-DE stays
     * unless the user picked here; when the system leaves RetroArch, or comes back to ES-DE's own
     * default, the label that was there before this app is put back.
     */
    fun esdeChoice(current: String?, written: String?, before: String?, wanted: String?, wantedIsDefault: Boolean, userPick: Boolean): EsdeChoice {
        // Still the label this app wrote; otherwise the user changed it in ES-DE and it is theirs.
        val ours = written != null && current == written
        val was = if (ours) before else null
        if (wanted == null || (wantedIsDefault && ours && was == "")) {
            return if (ours) EsdeChoice(was ?: "", null, null) else EsdeChoice(null, null, null)
        }
        if (current == wanted) return EsdeChoice(null, written.takeIf { ours }, was)
        val theirs = current.takeIf { !ours }
        if (theirs != null && !userPick) return EsdeChoice(null, null, null)
        if (current == null && wantedIsDefault) return EsdeChoice(null, null, null)
        return EsdeChoice(wanted, wanted, was ?: current.orEmpty())
    }

    /** ES-DE data folders on these volumes: a folder holding gamelists/ and settings/. */
    fun esdeFolders(volumes: List<String>): List<File> =
        volumes.flatMap { v -> File(v).listFiles().orEmpty().toList() }
            .filter { it.isDirectory && File(it, "gamelists").isDirectory && File(it, "settings").isDirectory }

    /**
     * ES-DE's games folder for its data folder [dataDir]: a plain path in es_settings.xml's ROMDirectory,
     * else its Android default, `ROMs` beside the data folder. ES-DE for Android keeps the folder picked
     * at onboarding in its private data and writes no ROMDirectory key.
     * shortcut: a ROMs folder picked elsewhere at onboarding is not seen; Bolts' own ROMs folder is used then.
     */
    fun esdeRomDirectory(settingsXml: String?, dataDir: String): String =
        settingsXml?.let { Regex("""<string name="ROMDirectory" value="([^"]*)"""").find(it)?.groupValues?.get(1) }
            ?.replace("&amp;", "&")?.trimEnd('/')?.takeIf { it.startsWith("/") && '%' !in it }
            ?: (dataDir.trimEnd('/').substringBeforeLast('/') + "/ROMs")

    /** A BIOS folder beside the games folder [roms] (the layout ES-DE users and Bolts' Folders share), if there is one. */
    fun biosBeside(roms: String): String? =
        File(roms).parentFile?.let { File(it, "BIOS") }?.takeIf { it.isDirectory }?.path

    /** The games folder ES-DE on these volumes reads, when it exists. */
    fun esdeRoms(volumes: List<String>): String? =
        esdeFolders(volumes).firstNotNullOfOrNull { dir ->
            val xml = runCatching { File(dir, "settings/es_settings.xml").readText() }.getOrNull()
            esdeRomDirectory(xml, dir.path).takeIf { File(it).isDirectory }
        }
}
