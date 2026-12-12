package com.brumeh.pocketbolts.emulators

/**
 * A settings file Bolts changed in an emulator: [root] when only root reaches it (/data/data), and
 * [had] whether a file was there before Bolts' first change. Without one, putting it back deletes it.
 */
data class KeptFile(val path: String, val root: Boolean, val had: Boolean)

/** Byte-exact file work, through the shell (uid shell) or as [root]. */
interface KeptFileOps {
    suspend fun exists(path: String, root: Boolean): Boolean

    /** Copies [from] over [to]; [own]: a new [to] gets its folder's owner, so its app can read it. False on failure. */
    suspend fun copy(from: String, to: String, root: Boolean, own: Boolean = false): Boolean

    suspend fun delete(path: String, root: Boolean): Boolean
}

/**
 * The user's settings files as they were before Bolts' first change, one set per emulator, so they
 * can be put back. The copies sit in Bolts' own app storage [dir], never beside the file: some hold a
 * RetroAchievements token, and a shared folder (an ARMSX Custom folder, PPSSPP's memory stick) is
 * readable by other apps. The list of files is in [load]/[save] (paths only) with the emulator's
 * first install time: a reinstalled emulator starts with no copies.
 */
class KeptSettings(
    private val dir: String,
    private val files: KeptFileOps,
    private val load: (String) -> String?,
    private val save: (String, String?) -> Unit,
) {
    /** What is kept for [emulator] installed at [installedAt]; empty when nothing (or only a stale set). */
    fun files(emulator: String, installedAt: Long): List<KeptFile> {
        val lines = load(emulator)?.lines() ?: return emptyList()
        if (lines.first().toLongOrNull() != installedAt) return emptyList()
        return lines.drop(1).mapNotNull(::decode)
    }

    /**
     * Before Bolts changes [path]: keeps the file as it is now, unless this set already has it (the
     * first change kept it). An existing copy is never overwritten. Throws when the copy fails, so
     * nothing is changed without one.
     */
    suspend fun keep(emulator: String, installedAt: Long, path: String, root: Boolean) {
        dropStale(emulator, installedAt)
        val set = files(emulator, installedAt)
        if (set.any { it.path == path }) return
        val had = files.exists(path, root)
        val copy = copyOf(emulator, path)
        if (had && !files.exists(copy, root)) check(files.copy(path, copy, root)) { "could not keep $path" }
        store(emulator, installedAt, set + KeptFile(path, root, had))
    }

    /**
     * Puts every kept file of [emulator] back, or none: all copies are checked before the first
     * write. After a failure every copy stays, the ones already put back too, so another try puts
     * them all back. On success the copies are used up.
     */
    suspend fun restore(emulator: String, installedAt: Long) {
        val set = files(emulator, installedAt)
        for (f in set) if (f.had) check(files.exists(copyOf(emulator, f.path), f.root)) { "kept copy of ${f.path} missing" }
        for (f in set) {
            val ok = if (f.had) files.copy(copyOf(emulator, f.path), f.path, f.root, own = true) else files.delete(f.path, f.root)
            check(ok) { "could not put back ${f.path}" }
        }
        for (f in set) if (f.had) files.delete(copyOf(emulator, f.path), f.root)
        save(emulator, null)
    }

    /** A set from before the emulator was installed again: its copies would put old files on a fresh install. */
    private suspend fun dropStale(emulator: String, installedAt: Long) {
        val lines = load(emulator)?.lines() ?: return
        if (lines.first().toLongOrNull() == installedAt) return
        for (f in lines.drop(1).mapNotNull(::decode)) if (f.had) files.delete(copyOf(emulator, f.path), f.root)
        save(emulator, null)
    }

    private fun store(emulator: String, installedAt: Long, set: List<KeptFile>) =
        save(emulator, (listOf(installedAt.toString()) + set.map(::encode)).joinToString("\n"))

    private fun copyOf(emulator: String, path: String) = "$dir/$emulator/" + java.net.URLEncoder.encode(path, "UTF-8")

    companion object {
        fun encode(f: KeptFile) = "${if (f.root) 'R' else 'S'}${if (f.had) 'K' else 'N'}\t${f.path}"

        fun decode(line: String): KeptFile? {
            if (line.length < 4 || line[2] != '\t') return null
            return KeptFile(line.substring(3), root = line[0] == 'R', had = line[1] == 'K')
        }
    }
}
