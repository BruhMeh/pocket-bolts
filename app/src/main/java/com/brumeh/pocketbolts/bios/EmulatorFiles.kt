package com.brumeh.pocketbolts.bios

import androidx.annotation.StringRes
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.emulators.Standalone
import java.io.File
import java.util.zip.ZipFile

/** Files standalone emulators need besides games, and where each emulator reads them. */
enum class EmuFileKind(@StringRes val label: Int, val emulators: List<Standalone>) {
    PS1_BIOS(R.string.emufile_ps1_bios, listOf(Standalone.ARMSX1, Standalone.DUCKSTATION)),
    WIIU_KEYS(R.string.emufile_wiiu_keys, listOf(Standalone.CEMU)),
    SWITCH_PROD_KEYS(R.string.emufile_prod_keys, listOf(Standalone.EDEN)),
    SWITCH_TITLE_KEYS(R.string.emufile_title_keys, listOf(Standalone.EDEN)),
    SWITCH_FIRMWARE(R.string.emufile_switch_fw, listOf(Standalone.EDEN)),
    PS3_FIRMWARE(R.string.emufile_ps3_fw, listOf(Standalone.ARMSX3)),
}

enum class EmuFileState { PLACED, READY, OPEN_FIRST, NOT_INSTALLED, MISSING, STEPS }

data class EmuFile(val kind: EmuFileKind, val emulator: Standalone, val state: EmuFileState, val source: String? = null, val target: String? = null)

object EmulatorFiles {
    const val INTERNAL = "/storage/emulated/0"

    fun dataDir(e: Standalone) = "$INTERNAL/Android/data/${e.pkg}/files"

    /** Where [e] reads the file [name] of [kind]; ARMSX3 picks the PUP itself from internal storage. */
    fun target(kind: EmuFileKind, e: Standalone, name: String): String = when (kind) {
        EmuFileKind.PS1_BIOS -> "${dataDir(e)}/bios/$name"
        EmuFileKind.WIIU_KEYS -> "${dataDir(e)}/keys.txt"
        EmuFileKind.SWITCH_PROD_KEYS -> "${dataDir(e)}/keys/prod.keys"
        EmuFileKind.SWITCH_TITLE_KEYS -> "${dataDir(e)}/keys/title.keys"
        EmuFileKind.SWITCH_FIRMWARE -> "${dataDir(e)}/nand/system"
        EmuFileKind.PS3_FIRMWARE -> "$INTERNAL/PS3UPDAT.PUP"
    }

    private val wiiuKey = Regex("""^\s*[0-9a-fA-F]{32}\b""", RegexOption.MULTILINE)

    fun isWiiUKeys(text: String) = wiiuKey.containsMatchIn(text)

    /** Cemu's keys.txt with the keys of [add] it lacks appended (one key per line, comments after #). */
    fun mergeKeys(existing: String, add: String): String {
        fun key(line: String) = line.trim().substringBefore(' ').substringBefore('#').lowercase()
        val have = existing.lines().map(::key).filter { it.length == 32 }.toSet()
        val missing = add.lines().filter { key(it).length == 32 && key(it) !in have }
        if (missing.isEmpty()) return existing
        return existing.trimEnd('\n') + (if (existing.isBlank()) "" else "\n") + missing.joinToString("\n", postfix = "\n")
    }

    /**
     * Copies of each kind under [roots] ([depth] folders deep, and [biosDepth] inside a folder named
     * BIOS, where people keep them in subfolders: BIOS/switch/keys), by name: keys and the PS3
     * firmware have fixed names; a Switch firmware is a zip named "firmware" holding .nca files.
     */
    fun find(roots: List<String>, depth: Int = 3, biosDepth: Int = 6): Map<EmuFileKind, String> {
        val out = linkedMapOf<EmuFileKind, String>()
        roots.distinct().map(::File).filter { it.isDirectory }.forEach { root ->
            fun parts(f: File) = f.relativeTo(root).invariantSeparatorsPath.split('/')
            // Inside a BIOS folder: one of the folders above it (not the file itself) is named so.
            fun inBios(f: File) = parts(f).dropLast(1).any { it.equals("bios", ignoreCase = true) }
            root.walkTopDown().maxDepth(biosDepth)
                .onEnter { d ->
                    d == root || !(d.name.startsWith(".") || (d.parentFile == root && d.name == "Android")) &&
                        (parts(d).size < depth || inBios(d) || d.name.equals("bios", ignoreCase = true))
                }
                .filter { it.isFile && (parts(it).size <= depth || inBios(it)) }
                .forEach { f ->
                    val n = f.name.lowercase()
                    val kind = when {
                        n == "keys.txt" && f.length() < 1_000_000 && isWiiUKeys(f.readText()) -> EmuFileKind.WIIU_KEYS
                        n == "prod.keys" -> EmuFileKind.SWITCH_PROD_KEYS
                        n == "title.keys" -> EmuFileKind.SWITCH_TITLE_KEYS
                        n == "ps3updat.pup" -> EmuFileKind.PS3_FIRMWARE
                        n.endsWith(".zip") && "firmware" in n && hasNca(f) -> EmuFileKind.SWITCH_FIRMWARE
                        else -> null
                    }
                    // The copy on internal storage wins for the PUP: ARMSX3 only browses there.
                    if (kind != null && (kind !in out || (kind == EmuFileKind.PS3_FIRMWARE && f.path.startsWith(INTERNAL)))) out[kind] = f.path
                }
        }
        return out
    }

    private fun hasNca(f: File) = runCatching { ZipFile(f).use { z -> z.entries().asSequence().any { it.name.endsWith(".nca", true) } } }.getOrDefault(false)
}
