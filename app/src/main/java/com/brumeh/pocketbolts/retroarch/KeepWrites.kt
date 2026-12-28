package com.brumeh.pocketbolts.retroarch

/** What Bolts writes into a file the person has a say in: their kept keys, and their own core files. */
object KeepWrites {
    /**
     * Writes each override [files] under [dir] against [record] and has [remember] record what Bolts set in it, once
     * written: a write that fails stops there, so neither it nor the files after it are recorded.
     */
    fun writeFiles(dir: java.io.File, files: Map<String, String>, record: WrittenRecord, replace: Set<String>, remember: (String, Map<String, String>) -> Unit) {
        files.forEach { (path, text) ->
            val f = java.io.File(dir, path)
            val last = record.files[path]
            // Looks' line alone in the record of an older setup's file: the tuning beside it is Bolts' (a person's own file,
            // where Looks put that line too, has a copy beside it).
            val looksOnly = last?.keys == setOf(com.brumeh.pocketbolts.looks.ScreenFit.KEY) && Marks.copies(f).isEmpty()
            val (out, set) = override(path, text, f.takeIf { it.isFile }?.readText(), record.kept[path].orEmpty(), replace, last?.keys.takeUnless { looksOnly })
            writeOwnFile(f, out, keepEdits = true, written = last)
            remember(path, set)
        }
    }

    /**
     * Removes our files at [paths] under [dir] ([removeOwnFile]). Those the person edited ([edited], by what is [recorded] of
     * each) are copied first, all of them before anything is removed: one that cannot be kept throws [CantKeep] and every
     * file stays.
     */
    fun removeFiles(
        dir: java.io.File, paths: Collection<String>, recorded: Map<String, Map<String, String>>,
        keep: (java.io.File, java.io.File) -> Boolean = { a, b -> moveOrCopy(a, b) { _, _ -> false } },
    ) {
        paths.forEach { p -> java.io.File(dir, p).takeIf { it.isFile && edited(p, it.readText(), recorded[p]) }?.let { setAside(it, keep) } }
        paths.forEach { removeOwnFile(java.io.File(dir, it)) }
    }

    /**
     * Whether our file at [path], as it is [now], holds a line of the person's: a value other than the [recorded] one, or a
     * key Bolts did not write. The lines of a frame Bolts drew are its own (they are not recorded). With no record of what
     * Bolts wrote (an older setup, or only Looks' line of a core file), only a key Bolts never writes there tells.
     */
    private fun edited(path: String, now: String, recorded: Map<String, String>?): Boolean {
        if (!Marks.ours(now)) return false
        val values = RetroArchCfg.parse(now)
        val screen = com.brumeh.pocketbolts.looks.ScreenFit.KEY
        val frame = values["input_overlay"]?.takeIf { java.io.File(it).parent.orEmpty().replace('\\', '/').endsWith("/overlays/pocketbolts") }?.let(com.brumeh.pocketbolts.looks.Frames::keys).orEmpty()
        val known = when {
            !coreFile(path) -> setOf(screen)
            recorded == null || recorded.keys == setOf(screen) -> BOLTS_KEYS
            else -> emptySet()
        }
        return values.any { (k, v) -> frame[k] != v && (recorded?.get(k)?.let { it.trim() != v.trim() } ?: (k !in known)) }
    }

    /** A core's own override (`<core>/<core>.cfg`), where Bolts writes its tuning; per-system screen files are not. */
    fun coreFile(path: String) = path.split('/').let { it.size == 2 && it[1] == "${it[0]}.cfg" }

    /**
     * The text to write at [path] for Bolts' [text], with the file there [now] (null: none), and the keys Bolts sets in it
     * (what its record keeps). In a core file the person made themselves (no Bolts line), Bolts writes into it: their keys
     * stay, Bolts' keys go where they have none, and a key of theirs in [replace] ("path|key", chosen Use Bolts') takes
     * Bolts' value; Bolts' line goes on top. In one of Bolts' core files with a record of the keys it set [last] time, every
     * other key there is the person's and stays, unless it is in [replace]; with no record (an older setup), the keys Bolts
     * never writes stay. [kept] keys are never written: they keep the value in effect now. The keys returned are only
     * those Bolts set.
     */
    fun override(path: String, text: String, now: String?, kept: Set<String>, replace: Set<String>, last: Set<String>? = null): Pair<String, Map<String, String>> {
        val bolts = RetroArchCfg.parse(text)
        if (now != null && !Marks.ours(now) && coreFile(path)) {
            val theirs = RetroArchCfg.parse(now)
            val add = bolts.filter { (k, _) -> k !in kept && (k !in theirs || "$path|$k" in replace) }
            return RetroArch.OWN_MARK + "\n" + RetroArchCfg.merge(now, add) to add
        }
        val set = bolts - kept
        if (now == null) return (if (kept.isEmpty()) text else RetroArchCfg.without(text, kept) ?: (RetroArch.OWN_MARK + "\n")) to set
        val current = RetroArchCfg.parse(now)
        val theirs = when {
            !coreFile(path) -> emptyMap()
            last != null -> current.filterKeys { k -> k !in last && k !in kept && "$path|$k" !in replace }
            else -> current.filterKeys { k -> k !in bolts && k !in BOLTS_KEYS && k !in kept }
        }
        val stay = current.filterKeys { it in kept } + theirs
        if (stay.isEmpty() && kept.isEmpty()) return text to set
        return RetroArchCfg.merge(RetroArchCfg.without(text, kept) ?: (RetroArch.OWN_MARK + "\n"), stay) to set - theirs.keys
    }

    /** Keys Bolts writes into a core file: what an older setup's marked file holds beyond them is the person's. */
    private val BOLTS_KEYS get() = SettingNames.NAMES.keys + com.brumeh.pocketbolts.looks.ScreenFit.KEY

    /** Use Bolts' values: per file, Bolts' [planned] values for the keys the person [kept] there, and nothing else. */
    fun boltsValues(planned: Map<String, Map<String, String>>, kept: Map<String, Set<String>>): Map<String, Map<String, String>> =
        kept.mapValues { (file, keys) -> planned[file].orEmpty().filterKeys { it in keys } }.filterValues { it.isNotEmpty() }

    /**
     * Merges each options [files] entry (target under [dir] → options) into its file, the rest of the file as it is, and has
     * [remember] record what was written. A kept option is written only by the page's own press ([page]); inside a setup
     * it stays. Returns the targets written.
     */
    fun writeOptions(dir: java.io.File, files: Map<String, Map<String, String>>, kept: Map<String, Set<String>>, page: Boolean, remember: (String, Map<String, String>) -> Unit): Set<String> {
        for ((target, options) in files) {
            val write = if (page) options else options(options, kept[target].orEmpty())
            val f = java.io.File(dir, target)
            f.parentFile?.mkdirs()
            f.writeText(RetroArchCfg.merge(if (f.exists()) f.readText() else "", write))
            remember(target, write)
        }
        return files.keys
    }

    /**
     * Bolts' [keys] taken back out of an options file's text [now]: only those it [recorded] whose value is still the one it
     * wrote, and not [kept]. A value changed since, or kept, is the person's and stays. Returns the text left and the keys
     * taken out.
     */
    fun takeOut(now: String, recorded: Map<String, String>, keys: Set<String>, kept: Set<String>): Pair<String, Set<String>> {
        val cfg = RetroArchCfg.parse(now)
        val out = keys.filter { k -> k !in kept && recorded[k] != null && cfg[k]?.trim() == recorded[k]?.trim() }.toSet()
        return (if (out.isEmpty()) now else RetroArchCfg.without(now, out).orEmpty()) to out
    }

    /** Core options to merge into an options file: without the person's [kept] ones. */
    fun options(options: Map<String, String>, kept: Set<String>) = options - kept
}
