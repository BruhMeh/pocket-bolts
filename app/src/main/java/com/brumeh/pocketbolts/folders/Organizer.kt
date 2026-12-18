package com.brumeh.pocketbolts.folders

/**
 * A game found outside the ROMs folder: one file, a set that travels together (cue + bins, gdi +
 * tracks, m3u + discs) or a game folder (Wii U, PS3, Xbox). [system] is null when the extension is
 * shared by several consoles and nothing on the path says which: the user picks from [candidates].
 */
data class Found(
    val path: String,
    val parts: List<String> = emptyList(),
    val system: String?,
    val candidates: List<String> = emptyList(),
    val size: Long = 0,
)

data class Step(val from: String, val to: String)

/** Moves to make and m3u playlists to write (path → lines). */
data class Plan(val steps: List<Step>, val playlists: Map<String, List<String>>)

/** Which console a file belongs to, and where it goes under ROMs/<system> (ES-DE names). */
object Organizer {
    /** Extensions only one console uses. */
    val UNIQUE = mapOf(
        "nes" to "nes", "fds" to "nes", "unf" to "nes",
        "sfc" to "snes", "smc" to "snes",
        "gb" to "gb", "gbc" to "gbc", "gba" to "gba",
        "gen" to "megadrive", "smd" to "megadrive", // not "md": Markdown files
        "sms" to "mastersystem", "gg" to "gamegear", "32x" to "sega32x", "pce" to "pcengine",
        "n64" to "n64", "z64" to "n64", "v64" to "n64", "nds" to "nds",
        "3ds" to "n3ds", "cci" to "n3ds", "cia" to "n3ds", "cxi" to "n3ds",
        "nsp" to "switch", "xci" to "switch", "nsz" to "switch", "xcz" to "switch",
        "wux" to "wiiu", "wud" to "wiiu", "wua" to "wiiu", "wbfs" to "wii",
        "gdi" to "dreamcast", "cdi" to "dreamcast",
        "a26" to "atari2600", "lnx" to "atarilynx", "ngp" to "ngp", "ngc" to "ngp",
        "ws" to "wonderswan", "wsc" to "wonderswan", "vb" to "virtualboy",
        "dosz" to "dos",
    )

    /** Disc images several consoles use: the folder names decide, or the user. */
    val SHARED = mapOf(
        "iso" to listOf("ps2", "psp", "gc", "wii", "psx", "ps3", "xbox", "xbox360"),
        "chd" to listOf("psx", "ps2", "dreamcast", "segacd", "pcengine", "psp"),
        "cue" to listOf("psx", "segacd", "pcengine"),
        "rvz" to listOf("gc", "wii"), "gcz" to listOf("gc", "wii"), "ciso" to listOf("gc", "wii"),
        "cso" to listOf("psp", "ps2"), "pbp" to listOf("psp", "psx"),
    )

    /** Too common to list when nothing says which console: only counted inside a console's folder. */
    private val HINT_ONLY = setOf("bin", "7z", "zip")
    private val ZIP_EXTRAS = setOf("txt", "nfo", "diz", "jpg", "png", "pdf")

    /** Extensions whose console only the file's header tells (Markdown also ends in .md). */
    private val BY_HEADER = setOf("md", "bin")

    /** Inside a game zip, ".md" is a Mega Drive ROM: a zip holding one Markdown file is not a game set. */
    private val ZIPPED = mapOf("md" to "megadrive")

    /** A zip holding one of these, and nothing of another console, is a DOS game (its data files can be of any kind). */
    private val DOS_PROGRAMS = setOf("exe", "com", "bat")

    /** How many bytes of a file [headerSystem] reads. */
    const val HEAD = 0x200

    /**
     * The console a cartridge or disc image names in its header: Mega Drive and 32X carts say
     * "SEGA …" at 0x100 ("SEGA MEGA DRIVE", "SEGA GENESIS", "SEGA 32X"), Sega CD data tracks start
     * with "SEGADISCSYSTEM" (at 0, or 0x10 in a raw 2352-byte sector). Null for anything else.
     */
    fun headerSystem(head: ByteArray): String? {
        fun text(at: Int, len: Int) = if (head.size >= at + len) String(head, at, len, Charsets.ISO_8859_1) else ""
        if (text(0, 14) == "SEGADISCSYSTEM" || text(0x10, 14) == "SEGADISCSYSTEM") return "segacd"
        val system = text(0x100, 16).trimStart()
        return when {
            system.startsWith("SEGA 32X") -> "sega32x"
            system.startsWith("SEGA") -> "megadrive"
            else -> null
        }
    }

    /** Folder names per console, as people name them. */
    private val ALIASES = mapOf(
        "nes" to listOf("nes", "famicom", "nintendo entertainment system"),
        "snes" to listOf("snes", "super nintendo", "super famicom", "sfc"),
        "gb" to listOf("gb", "game boy", "gameboy"),
        "gbc" to listOf("gbc", "game boy color", "gameboy color"),
        "gba" to listOf("gba", "game boy advance", "gameboy advance"),
        "megadrive" to listOf("megadrive", "mega drive", "genesis", "md"),
        "mastersystem" to listOf("mastersystem", "master system", "sms"),
        "gamegear" to listOf("gamegear", "game gear", "gg"),
        "segacd" to listOf("segacd", "sega cd", "megacd", "mega cd"),
        "sega32x" to listOf("sega32x", "32x"),
        "pcengine" to listOf("pcengine", "pc engine", "pce", "turbografx", "turbografx 16", "tg16", "pc engine cd"),
        "psx" to listOf("psx", "ps1", "psone", "playstation", "playstation 1"),
        "n64" to listOf("n64", "nintendo 64"),
        "nds" to listOf("nds", "nintendo ds"),
        "arcade" to listOf("arcade", "mame", "fbneo", "fba", "neogeo", "neo geo"),
        "dreamcast" to listOf("dreamcast", "dc"),
        "psp" to listOf("psp"),
        "atari2600" to listOf("atari2600", "atari 2600", "a2600"),
        "atarilynx" to listOf("atarilynx", "lynx", "atari lynx"),
        "ngp" to listOf("ngp", "ngpc", "neo geo pocket", "neogeo pocket"),
        "wonderswan" to listOf("wonderswan", "ws", "wsc"),
        "virtualboy" to listOf("virtualboy", "virtual boy", "vb"),
        "dos" to listOf("dos", "ms dos", "msdos", "pc dos", "dosbox", "dos games"),
        "scummvm" to listOf("scummvm", "scumm"),
        "ps2" to listOf("ps2", "playstation 2"),
        "gc" to listOf("gc", "gamecube", "ngc"),
        "wii" to listOf("wii"),
        "wiiu" to listOf("wiiu", "wii u"),
        "n3ds" to listOf("n3ds", "3ds", "nintendo 3ds"),
        "switch" to listOf("switch", "nsw", "nintendo switch"),
        "ps3" to listOf("ps3", "playstation 3"),
        "xbox" to listOf("xbox"),
        "xbox360" to listOf("xbox360", "xbox 360", "x360"),
    )

    /** Consoles whose emulators read m3u playlists for multi-disc games. */
    private val M3U_SYSTEMS = setOf("psx", "segacd", "pcengine", "dreamcast")
    private val DISC_EXT = setOf("cue", "chd", "iso", "pbp", "gdi", "cdi")
    private val discTag = Regex("""^(.*?)\s*[(\[]\s*(?:disc|disk|cd)\s*(\d+)(?:\s*of\s*\d+)?\s*[)\]]\s*(.*)$""", RegexOption.IGNORE_CASE)

    /** BIOS files that look like games (syscard3.pce): the BIOS screen handles them. */
    private val BIOS_NAMES = com.brumeh.pocketbolts.bios.Bios.needs.flatMap { it.names }.map { it.substringAfterLast('/').lowercase() }.toSet()

    /** "dos" is a word in Portuguese and Spanish ("Jogos dos anos 90"): it names DOS only as a folder's whole name. */
    private val WHOLE_NAME_ONLY = setOf("dos")

    private fun tokens(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** The console a folder is named after (longest name wins: "Playstation 2" is ps2, not psx). */
    fun systemOf(folderName: String): String? {
        val t = tokens(folderName)
        val compact = t.joinToString("")
        var best: Pair<String, Int>? = null
        for ((system, names) in ALIASES) for (alias in names) {
            val a = tokens(alias)
            val hit = compact == a.joinToString("") || (alias !in WHOLE_NAME_ONLY && t.windowed(a.size).any { it == a })
            if (hit && a.size > (best?.second ?: 0)) best = system to a.size
        }
        return best?.first
    }

    /** The console of the nearest folder on [dir] named after one. */
    fun hint(dir: String): String? = dir.split('/').asReversed().firstNotNullOfOrNull { if (it.isEmpty()) null else systemOf(it) }

    /** A folder that is one game, by what it holds: Wii U (code, content, meta), PS3, Xbox, Xbox 360, ScummVM (a .scummvm file). */
    fun gameFolder(names: Collection<String>): String? {
        val n = names.map { it.lowercase() }.toSet()
        return when {
            n.containsAll(listOf("code", "content", "meta")) -> "wiiu"
            "ps3_game" in n || ("param.sfo" in n && "usrdir" in n) -> "ps3"
            "default.xbe" in n -> "xbox"
            "default.xex" in n -> "xbox360"
            n.any { it.endsWith(".scummvm") } -> "scummvm"
            else -> null
        }
    }

    /** Files a cue, gdi or m3u names, as written. */
    fun refs(ext: String, text: String): List<String> = when (ext) {
        "cue" -> Regex("""^\s*FILE\s+(?:"([^"]+)"|(\S+))""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
            .findAll(text).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
        "gdi" -> Regex("""^\s*\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))\s+-?\d+""", RegexOption.MULTILINE)
            .findAll(text).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
        "m3u" -> text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        else -> emptyList()
    }

    /**
     * The games among the files [names] of one folder [dir]. [read] gives a sheet's text (cue, gdi,
     * m3u); [zipNames] the file names inside a zip. A sheet naming files outside its folder is left
     * alone with everything it names: moving part of it would break it.
     */
    fun identify(
        dir: String, names: List<String>, read: (String) -> String?, zipNames: (String) -> List<String>?,
        /** A file's first [HEAD] bytes, for extensions only the content tells apart (.md, .bin). */
        head: (String) -> ByteArray? = { null },
    ): List<Found> {
        val byLower = names.associateBy { it.lowercase() }
        val hint = hint(dir)
        val taken = mutableSetOf<String>()
        val sets = linkedMapOf<String, Found>()
        fun ext(n: String) = n.substringAfterLast('.', "").lowercase()
        fun resolve(ref: String) = if ('/' in ref || '\\' in ref) null else byLower[ref.lowercase()]
        fun shared(e: String, main: String, parts: List<String>): Found {
            val c = SHARED.getValue(e)
            return Found("$dir/$main", parts.map { "$dir/$it" }, hint?.takeIf { it in c }, c)
        }

        for (sheet in listOf("cue", "gdi", "m3u")) for (n in names.filter { ext(it) == sheet && it !in taken }) {
            val refs = refs(sheet, read(n).orEmpty()).map(::resolve)
            val files = refs.filterNotNull().distinct()
            // Whatever a sheet names stays with it, moved or left alone together.
            taken += n
            taken += files
            if (refs.isEmpty() || null in refs) continue
            if (sheet != "m3u") {
                sets[n] = if (sheet == "gdi") Found("$dir/$n", files.map { "$dir/$it" }, "dreamcast") else shared("cue", n, files)
                continue
            }
            // An m3u takes its discs and the files their sheets name.
            val discs = files.map { f -> sets.remove(f) ?: if (ext(f) in setOf("cue", "gdi")) null else identifyOne(dir, f, hint, zipNames, head) }
            if (discs.any { it == null }) continue
            val first = discs.first()!!
            sets[n] = first.copy(path = "$dir/$n", parts = discs.flatMap { listOf(it!!.path) + it.parts })
        }
        val singles = names.filter { it !in taken }.mapNotNull { identifyOne(dir, it, hint, zipNames, head) }
        return sets.values.toList() + singles
    }

    private fun identifyOne(dir: String, name: String, hint: String?, zipNames: (String) -> List<String>?, head: (String) -> ByteArray?): Found? {
        if (name.lowercase() in BIOS_NAMES) return null
        val e = name.substringAfterLast('.', "").lowercase()
        val path = "$dir/$name"
        UNIQUE[e]?.let { return Found(path, system = it) }
        // Mega Drive sets are mostly .md or .bin: the cartridge header says so; a Markdown file has none.
        if (e in BY_HEADER) head(name)?.let(::headerSystem)?.let { return Found(path, system = it) }
        SHARED[e]?.let { c -> return Found(path, system = hint?.takeIf { it in c }, candidates = c) }
        if (e !in HINT_ONLY) return null
        if (e == "zip") {
            val inside = zipNames(name).orEmpty().filterNot { it.endsWith("/") }.map { it.substringAfterLast('.', "").lowercase() }
            if ("nca" in inside) return null // Switch firmware, not a game
            // A game zip holds games of one console and maybe a readme or cover; anything else is not one.
            val systems = inside.filterNot { it in ZIP_EXTRAS }.map { UNIQUE[it] ?: ZIPPED[it] }.distinct()
            systems.singleOrNull()?.let { return Found(path, system = it) }
            if (inside.any { it in DOS_PROGRAMS } && systems.all { it == null }) return Found(path, system = "dos")
        }
        return hint?.let { Found(path, system = it) }
    }

    /**
     * Where each found game goes under [romsRoot]: ROMs/<system>/<name>, its parts beside it.
     * Multi-disc games ("(Disc 1)", "(Disc 2)") of the m3u consoles go into a folder "<game>.m3u"
     * with an m3u of the same name inside, so ES-DE and the game list show one entry.
     */
    fun plan(found: List<Found>, romsRoot: String): Plan {
        val steps = mutableListOf<Step>()
        val playlists = linkedMapOf<String, List<String>>()
        fun name(p: String) = p.substringAfterLast('/')
        fun place(f: Found, dest: String) {
            val dir = f.path.substringBeforeLast('/')
            steps += Step(f.path, "$dest/${name(f.path)}")
            f.parts.forEach { steps += Step(it, "$dest/${it.removePrefix("$dir/")}") }
        }
        val games = found.filter { it.system != null }
        val discs = games.filter { it.system in M3U_SYSTEMS && name(it.path).substringAfterLast('.').lowercase() in DISC_EXT }
            .mapNotNull { f -> discTag.find(name(f.path).substringBeforeLast('.'))?.let { m -> Triple(f, "${m.groupValues[1]} ${m.groupValues[3]}".trim().replace(Regex("\\s+"), " "), m.groupValues[2].toInt()) } }
            .groupBy { (f, base) -> f.system to base }
            .filterValues { g -> g.map { it.third }.distinct().size > 1 }
        val inSets = discs.values.flatten().map { it.first }.toSet()
        for ((key, group) in discs) {
            val (system, base) = key
            val dest = "$romsRoot/$system"
            // ES-DE's "directory as file": the folder Game.m3u is one game and holds the discs and the m3u.
            val folder = "$dest/$base.m3u"
            group.sortedBy { it.third }.forEach { (f) -> place(f, folder) }
            playlists["$folder/$base.m3u"] = group.sortedBy { it.third }.map { (f) -> name(f.path) }
        }
        games.filter { it !in inSets }.forEach { place(it, "$romsRoot/${it.system}") }
        return Plan(steps, playlists)
    }
}
