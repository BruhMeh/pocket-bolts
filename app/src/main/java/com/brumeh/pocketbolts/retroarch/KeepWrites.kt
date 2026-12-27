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
            val (out, set) = override(path, text, f.takeIf { it.isFile }?.readText(), record.kept[path].orEmpty(), replace, last?.keys)
            writeOwnFile(f, out, keepEdits = true, written = last)
            remember(path, set)
        }
    }

    /** A core's own override (`<core>/<core>.cfg`), where Bolts writes its tuning; per-system screen files are not. */
    fun coreFile(path: String) = path.split('/').let { it.size == 2 && it[1] == "${it[0]}.cfg" }

    /**
     * The text to write at [path] for Bolts' [text], with the file there [now] (null: none), and the keys Bolts sets in it
     * (what its record keeps). In a core file the person made themselves (no Bolts line), Bolts writes into it: their keys
     * stay, Bolts' keys go where they have none, and a key of theirs in [replace] ("path|key", chosen Use Bolts') takes
     * Bolts' value; Bolts' line goes on top. In one of Bolts' core files with a record of the keys it set [last] time, keys
     * the person added stay. [kept] keys are never written: they keep the value in effect now.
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
        val stay = current.filterKeys { it in kept } +
            if (coreFile(path) && last != null) current - bolts.keys - last - kept else emptyMap()
        if (stay.isEmpty() && kept.isEmpty()) return text to set
        return RetroArchCfg.merge(RetroArchCfg.without(text, kept) ?: (RetroArch.OWN_MARK + "\n"), stay) to set
    }

    /** Core options to merge into an options file: without the person's [kept] ones. */
    fun options(options: Map<String, String>, kept: Set<String>) = options - kept
}
