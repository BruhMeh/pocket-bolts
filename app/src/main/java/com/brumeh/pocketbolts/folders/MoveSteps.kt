package com.brumeh.pocketbolts.folders

import java.io.File

/**
 * The order of Move my library's steps that write, without Android: the copy and its check, the switch
 * (newer files and the check again first), going back, the new copy's delete and cancel. [closeApps]
 * closes RetroArch and ES-DE; [files] lists the files that name games by path. [access] gets Bolts the
 * access to shared storage: every step asks it first, as without it files read as missing (a delete would
 * finish with nothing deleted, a cancel would drop the journal and leave the copies). It throws when it
 * cannot, before anything is read or written.
 */
class MoveSteps(
    private val m: LibraryMove,
    private val paths: LibraryPaths,
    private val sink: LibraryPaths.Sink,
    private val files: suspend () -> List<File>,
    private val closeApps: suspend () -> Unit,
    private val access: suspend () -> Unit = {},
) {
    sealed interface Outcome {
        data object Stopped : Outcome
        /** Files that still differ after the check: nothing changed. */
        data class Bad(val items: List<MoveItem>) : Outcome
        /** Copied and checked, these not copied: shown before the paths change. */
        data class NotCopied(val items: List<MoveItem>) : Outcome
        data class Moved(val bothKept: List<MoveItem>, val skipped: List<File>) : Outcome
        data class Back(val notBack: List<MoveItem>, val bothKept: List<MoveItem>, val skipped: List<File>) : Outcome
        /** The move is over (cancelled, or the new copy deleted); [stay] are files left where they are. */
        data class Over(val stay: List<MoveItem>) : Outcome
        /** What changed at the old place since is copied over: the delete's confirm can open. */
        data class Ready(val bothKept: List<MoveItem>) : Outcome
        /** Apps still on the old place only: the delete waits for them. */
        data class Blocked(val apps: List<String>) : Outcome
        /** The old copy is deleted, but for [stays] (each with why); nothing is left to go back to. */
        data class Deleted(val files: Int, val bytes: Long, val stays: Map<MoveItem, LibraryMove.Stays>, val bothKept: List<MoveItem>) : Outcome
    }

    enum class Step { COPYING, CHECKING, SWITCHING, GOING_BACK }

    /**
     * The copy (also Continue): finishes a stopped way back or switch first, else copies, checks, and
     * switches when nothing is left out.
     */
    suspend fun copy(fat32: Boolean, stop: () -> Boolean, step: (Step) -> Unit, progress: (Long, Long, String) -> Unit): Outcome {
        access()
        when (paths.stage) {
            LibraryPaths.Stage.UNDOING -> return back(step)
            LibraryPaths.Stage.SWITCHING -> return switch(fat32, stop, step)
            LibraryPaths.Stage.MOVED -> return Outcome.Moved(emptyList(), emptyList())
            LibraryPaths.Stage.NONE -> Unit
        }
        step(Step.COPYING)
        // Nothing saves in the old place while it is copied.
        closeApps()
        val c = m.copy(fat32, stop, progress)
        if (c.stopped) return Outcome.Stopped
        step(Step.CHECKING)
        val bad = m.quickCheck() + c.failed
        if (bad.isNotEmpty()) return Outcome.Bad(bad)
        val left = c.conflicts + c.big
        if (left.isNotEmpty()) return Outcome.NotCopied(left)
        return switch(fat32, stop, step)
    }

    /**
     * Points everything at the new place. First what changed at the old place since the copy (RetroArch
     * opened during a long copy, files not copied that waited for days) and the check again.
     */
    suspend fun switch(fat32: Boolean, stop: () -> Boolean, step: (Step) -> Unit): Outcome {
        access()
        step(Step.SWITCHING)
        closeApps()
        val newer = m.newerFiles(fat32, stop)
        if (newer.stopped) return Outcome.Stopped
        val bad = m.quickCheck() + newer.failed
        if (bad.isNotEmpty()) return Outcome.Bad(bad)
        val skipped = paths.switch(m.pairs.associate { it.from to it.to }, files(), sink)
        return Outcome.Moved(newer.bothKept, skipped)
    }

    /** Saves and states made at the new place come back first, then the paths; the new copy stays. */
    suspend fun back(step: (Step) -> Unit): Outcome {
        access()
        step(Step.GOING_BACK)
        closeApps()
        val b = m.copyBack()
        val skipped = paths.back(files(), sink)
        return Outcome.Back(b.notBack + b.failed, b.beside, skipped)
    }

    /** Before the delete's confirm: the apps closed, and what changed at the old place since copied over. */
    suspend fun prepareDelete(fat32: Boolean, stop: () -> Boolean): Outcome {
        access()
        closeApps()
        val newer = m.newerFiles(fat32, stop)
        if (newer.stopped) return Outcome.Stopped
        return Outcome.Ready(newer.bothKept)
    }

    /**
     * Deletes the old copy: newer files once more (time passed since the confirm opened), then every file
     * compared by content with its copy, ROMs too, before any is deleted. Stopped, or a card taken out, a
     * kill or a copy that still differs: nothing more is deleted, and Go back brings back what was. Done,
     * the paths record goes, as there is nothing to go back to. [blocked] is asked right before the
     * compare: the confirm can stay open for hours, and an app set back to the old place meanwhile waits.
     */
    suspend fun deleteOld(fat32: Boolean, stop: () -> Boolean, blocked: suspend () -> List<String> = { emptyList() }, progress: (Int, Int) -> Unit): Outcome {
        access()
        closeApps()
        val newer = m.newerFiles(fat32, stop)
        if (newer.stopped) return Outcome.Stopped
        blocked().takeIf { it.isNotEmpty() }?.let { return Outcome.Blocked(it) }
        val d = m.deleteOld(stop, progress) ?: return Outcome.Stopped
        paths.forget()
        return Outcome.Deleted(d.files, d.bytes, d.stays, newer.bothKept)
    }

    /** After going back: only Bolts' files, still as written and held at the old place too. */
    suspend fun deleteNew(): Outcome {
        access()
        return Outcome.Over(m.deleteNew())
    }

    /**
     * Before the old copy is deleted. Once paths have moved (a half switch, where RetroArch may already have
     * saved at the new place, or a whole one) it is going back and then the new copy's delete: what was made
     * or changed at the new place comes back first, then the paths, and only Bolts' files the old place now
     * holds too are deleted, so one that could not come back stays (and is listed).
     */
    suspend fun cancel(): Outcome {
        access()
        if (paths.stage == LibraryPaths.Stage.NONE) return Outcome.Over(m.cancel())
        closeApps()
        val b = m.copyBack()
        paths.back(files(), sink)
        return Outcome.Over((m.deleteNew() + b.notBack + b.failed).distinct())
    }

    /** An app Bolts can check: its label, package and the systems whose games folder it is given. */
    data class App(val label: String, val pkg: String, val systems: List<String>)

    companion object {
        /**
         * The old folders the delete touches ([roots]: the move's own old folders, in order), grouped by their place (the
         * parent folder), each by its own name: the delete question names exactly these.
         */
        fun oldByPlace(roots: Collection<String>): List<Pair<String, List<String>>> =
            roots.groupBy({ it.trimEnd('/').substringBeforeLast('/') }, { it.trimEnd('/').substringAfterLast('/') }).toList()

        /**
         * PPSSPP's memory stick [stick] against [roots] (old to new): its new place when it is under a folder that moves, ""
         * when it is elsewhere (it stays), null when its place is unknown.
         */
        fun ppssppMoves(stick: String?, roots: Map<String, String>): String? = stick?.let { LibraryPaths.moved(it, roots) ?: "" }

        /**
         * The apps that still use only the old place, which block the delete: RetroArch while one of its
         * four folder keys names an old folder; an app of [apps] that holds a folder grant on an old games
         * folder and none on the new one (from `dumpsys activity permissions`, [dumpsys]; null without a
         * shell, then the standalones are not checked here and the page says so).
         */
        fun stillOnOld(
            cfg: Map<String, String>, roots: Map<String, String>, oldRoms: String, newRoms: String, dumpsys: String?, apps: List<App>,
            // An empty old folder was not copied, so the guide cannot add its new one: it does not count.
            hasFiles: (String) -> Boolean = { File(it).walkTopDown().any { f -> f.isFile } },
        ): List<String> {
            val out = mutableListOf<String>()
            if (LibraryPaths.KEYS.any { k -> cfg[k]?.let { LibraryPaths.moved(it, roots) } != null }) out += "RetroArch"
            if (dumpsys == null) return out
            for (a in apps) {
                val trees = com.brumeh.pocketbolts.emulators.UriGrants.persistedTrees(dumpsys, a.pkg)
                fun reaches(folder: String) = com.brumeh.pocketbolts.emulators.ArmsxFolders.treeId(folder)?.let { com.brumeh.pocketbolts.emulators.UriGrants.covers(trees, it) } == true
                if (a.systems.any { s -> reaches("$oldRoms/$s") && !reaches("$newRoms/$s") && hasFiles("$oldRoms/$s") }) out += a.label
            }
            return out
        }
    }
}
