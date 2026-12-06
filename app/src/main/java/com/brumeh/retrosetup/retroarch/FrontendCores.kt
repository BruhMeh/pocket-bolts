package com.brumeh.retrosetup.retroarch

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

    /** ES-DE data folders on these volumes: a folder holding gamelists/ and settings/. */
    fun esdeFolders(volumes: List<String>): List<File> =
        volumes.flatMap { v -> File(v).listFiles().orEmpty().toList() }
            .filter { it.isDirectory && File(it, "gamelists").isDirectory && File(it, "settings").isDirectory }
}
