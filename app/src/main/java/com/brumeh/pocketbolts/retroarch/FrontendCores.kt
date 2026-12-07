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
        val block = "<alternativeEmulator>\n\t<label>${label.replace("&", "&amp;")}</label>\n</alternativeEmulator>"
        if (xml == null) return "<?xml version=\"1.0\"?>\n$block\n<gameList />\n"
        val old = Regex("""<alternativeEmulator>.*?</alternativeEmulator>""", RegexOption.DOT_MATCHES_ALL)
        if (old.containsMatchIn(xml)) return old.replace(xml, Regex.escapeReplacement(block))
        val decl = Regex("""^\s*<\?xml[^>]*\?>""").find(xml) ?: return "$block\n$xml"
        return xml.substring(0, decl.range.last + 1) + "\n" + block + xml.substring(decl.range.last + 1)
    }

    /** ES-DE data folders on these volumes: a folder holding gamelists/ and settings/. */
    fun esdeFolders(volumes: List<String>): List<File> =
        volumes.flatMap { v -> File(v).listFiles().orEmpty().toList() }
            .filter { it.isDirectory && File(it, "gamelists").isDirectory && File(it, "settings").isDirectory }
}
